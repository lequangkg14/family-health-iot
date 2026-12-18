/*
  Sức khỏe Gia đình - Firmware ESP32 Phần cứng Thật (MAX30102 + Siêu âm HC-SR04/HY-SRF05 + Wi-Fi HTTP)

  Cảm biến phần cứng tích hợp:
    1. MAX30102 (I2C: SDA = GPIO 21, SCL = GPIO 22):
       - Đo Nhịp tim (BPM) bằng thuật toán phát hiện đỉnh nhịp (checkForBeat) + trung bình trượt 4 nhịp.
       - Ước lượng SpO2 (%) theo tỷ lệ AC/DC của tia Đỏ (Red) và Hồng ngoại (IR).
       - Thư viện yêu cầu: "SparkFun MAX3010x Pulse and Proximity Sensor Library" (MAX30105.h, heartRate.h).
    2. Siêu âm HC-SR04 / HY-SRF05 (TRIG = GPIO 18, ECHO = GPIO 19):
       - Gắn cảm biến hướng thẳng xuống từ trần/giá đỡ ở độ cao cố định `mountHeightCm` (mặc định 200.0 cm).
       - Lưu ý phần cứng: ECHO xuất mức 5V -> dùng cầu chia áp (ví dụ 1kΩ / 2kΩ) xuống 3.3V trước khi vào GPIO 19.
       - Thu 7 mẫu hợp lệ liên tiếp (mỗi 120 ms), kiểm tra độ ổn định (bỏ qua 2 giá trị biên <= 5 cm) và lấy trung vị.
       - Chỉnh độ cao lắp đặt qua Serial: `mount <cm>` (ví dụ: `mount 210.5`), tự động lưu vào NVS.
    3. Cân nặng (HX711) & Huyết áp: có thể nhập bổ sung qua Serial (`set weight <kg>`, `set bp <tam_thu> <tam_truong>`).

  Giao tiếp App Android (HTTP REST trên cổng 80):
    - GET  /latest                : Trả JSON số đo + trạng thái active/seq từng cảm biến
    - POST /start?metrics=...     : Kích hoạt đo (bật LED Xanh cho cảm biến tương ứng)
    - POST /stop                  : Dừng đo (đưa toàn bộ LED về Đỏ)
    - Captive Web Portal (/)      : Cấu hình Wi-Fi nhà (STA) lưu NVS Preferences
*/

#include <WiFi.h>
#include <WebServer.h>
#include <Preferences.h>
#include <Wire.h>
#include "MAX30105.h"
#include "heartRate.h"
#include "portal_html.h"

// ======== CẤU HÌNH AP & CHÂN PHẦN CỨNG ========
const char* AP_SSID = "FamilyHealth-ESP32";
const char* AP_PASS = "12345678";
const int PIN_BOOT = 0; // Giữ nút BOOT khi bật nguồn để xóa cấu hình Wi-Fi/mount đã lưu

// I2C cho MAX30102
const int I2C_SDA = 21;
const int I2C_SCL = 22;

// Cảm biến siêu âm HC-SR04 / HY-SRF05
const int US_TRIG_PIN = 18;
const int US_ECHO_PIN = 19;

// 4 cặp LED trạng thái cảm biến (XANH = ĐANG ĐO, ĐỎ = CHỜ/XONG)
// Lưu ý ESP32 DevKit V1: GPIO 12 là strapping pin (chọn điện áp Flash khi boot), dùng LED + trở kéo xuống GND là an toàn.
const int LED_WEIGHT_GREEN = 13;
const int LED_WEIGHT_RED   = 12;
const int LED_HEIGHT_GREEN = 14;
const int LED_HEIGHT_RED   = 27;
const int LED_PULSE_GREEN  = 26;
const int LED_PULSE_RED    = 25;
const int LED_BP_GREEN     = 33;
const int LED_BP_RED       = 32;
// ================================================

Preferences prefs;
WebServer server(80);
MAX30105 particleSensor;

String cfgSsid = "";
String cfgPass = "";
String cfgId = "esp32-hw-01";
String cfgKey = "fhk_hw_local";
String cfgUrl = "https://local.demo/api/ingest";
bool hasConfig = false;
bool httpServerStarted = false;
bool printedWifiIp = false;

// --- Dữ liệu số đo & cờ trạng thái độc lập từng cảm biến ---
float curWeight = 65.5f;
float curHeight = 170.0f;
int curPulse = 78;
int curSpo2 = 98;
int curSystolic = 120;
int curDiastolic = 80;
unsigned long readingSeq = 1;

bool activeWeight = false;
bool activeHeight = false;
bool activePulse = false;
bool activeBp = false;
unsigned long weightSeq = 0;
unsigned long heightSeq = 0;
unsigned long pulseSeq = 0;
unsigned long bpSeq = 0;

// --- Trạng thái MAX30102 (Nhịp tim + SpO2) ---
bool max30102Ok = false;
const byte RATE_SIZE = 4;
byte rates[RATE_SIZE] = {0};
byte rateSpot = 0;
long lastBeatMs = 0;
int beatAvg = 0;
int validBeatCount = 0;
const int PULSE_BEATS_REQUIRED = 6;
const long FINGER_IR_THRESHOLD = 50000L;

long redMin = 0x7FFFFFFFL, redMax = 0;
long irMin = 0x7FFFFFFFL, irMax = 0;
int spo2Sum = 0;
int spo2Cnt = 0;
unsigned long lastNoFingerMsgMs = 0;

// --- Trạng thái Siêu âm HC-SR04 (Chiều cao) ---
float mountHeightCm = 200.0f;   // Độ cao gắn cảm biến tính từ mặt sàn (cm)
const int HEIGHT_SAMPLE_TARGET = 7;
const unsigned long HEIGHT_SAMPLE_INTERVAL_MS = 120;
float heightSamples[HEIGHT_SAMPLE_TARGET];
int heightSampleCount = 0;
unsigned long lastHeightSampleMs = 0;

String serialBuf = "";
unsigned long lastConnectAttempt = 0;

void resetPulseSession() {
  for (byte i = 0; i < RATE_SIZE; i++) rates[i] = 0;
  rateSpot = 0;
  lastBeatMs = 0;
  beatAvg = 0;
  validBeatCount = 0;
  redMin = 0x7FFFFFFFL;
  redMax = 0;
  irMin = 0x7FFFFFFFL;
  irMax = 0;
  spo2Sum = 0;
  spo2Cnt = 0;
}

void resetHeightSession() {
  heightSampleCount = 0;
  lastHeightSampleMs = 0;
}

void updateSensorLeds() {
  digitalWrite(LED_WEIGHT_GREEN, activeWeight ? HIGH : LOW);
  digitalWrite(LED_WEIGHT_RED,   activeWeight ? LOW : HIGH);
  digitalWrite(LED_HEIGHT_GREEN, activeHeight ? HIGH : LOW);
  digitalWrite(LED_HEIGHT_RED,   activeHeight ? LOW : HIGH);
  digitalWrite(LED_PULSE_GREEN,  activePulse  ? HIGH : LOW);
  digitalWrite(LED_PULSE_RED,    activePulse  ? LOW : HIGH);
  digitalWrite(LED_BP_GREEN,     activeBp     ? HIGH : LOW);
  digitalWrite(LED_BP_RED,       activeBp     ? LOW : HIGH);
}

void emitMeasureState() {
  Serial.printf("[STATE] weight=%d height=%d pulse=%d bp=%d\n",
                activeWeight ? 1 : 0,
                activeHeight ? 1 : 0,
                activePulse  ? 1 : 0,
                activeBp     ? 1 : 0);
}

String jsonEscape(const String& in) {
  String out;
  for (size_t i = 0; i < in.length(); i++) {
    char c = in[i];
    if (c == '"' || c == '\\') { out += '\\'; out += c; }
    else if ((unsigned char)c < 0x20) { out += ' '; }
    else out += c;
  }
  return out;
}

void saveConfig(const String& ssid, const String& pass, const String& id,
                const String& key, const String& url) {
  prefs.begin("fh", false);
  prefs.putString("ssid", ssid);
  prefs.putString("pass", pass);
  prefs.putString("id", id);
  prefs.putString("key", key);
  prefs.putString("url", url);
  prefs.putFloat("mount_cm", mountHeightCm);
  prefs.end();
}

void saveMountHeight(float cm) {
  mountHeightCm = cm;
  prefs.begin("fh", false);
  prefs.putFloat("mount_cm", mountHeightCm);
  prefs.end();
}

void loadConfig() {
  prefs.begin("fh", true);
  cfgSsid = prefs.getString("ssid", "");
  cfgPass = prefs.getString("pass", "");
  cfgId = prefs.getString("id", "esp32-hw-01");
  cfgKey = prefs.getString("key", "fhk_hw_local");
  cfgUrl = prefs.getString("url", "https://local.demo/api/ingest");
  mountHeightCm = prefs.getFloat("mount_cm", 200.0f);
  prefs.end();
  if (mountHeightCm < 100.0f || mountHeightCm > 300.0f) mountHeightCm = 200.0f;
  hasConfig = (cfgSsid.length() > 0);
}

void clearConfig() {
  prefs.begin("fh", false);
  prefs.clear();
  prefs.end();
  cfgSsid = "";
  cfgPass = "";
  mountHeightCm = 200.0f;
  hasConfig = false;
}

// ---------------- Phần cứng cảm biến thật ----------------
void initMax30102() {
  Wire.begin(I2C_SDA, I2C_SCL);
  if (!particleSensor.begin(Wire, I2C_SPEED_FAST)) {
    max30102Ok = false;
    Serial.println("[CANH BAO] Khong tim thay MAX30102 tren I2C (SDA=21, SCL=22). Kiem tra day noi!");
    return;
  }
  // powerLevel=0x1F (~6.4 mA), sampleAverage=4, ledMode=2 (Red + IR), sampleRate=100, pulseWidth=411, adcRange=4096
  particleSensor.setup(0x1F, 4, 2, 100, 411, 4096);
  max30102Ok = true;
  Serial.println("[MAX30102] Khoi tao thanh cong (100 Hz, Red+IR).");
}

void updateMax30102() {
  if (!activePulse || !max30102Ok) return;

  long irValue = particleSensor.getIR();
  long redValue = particleSensor.getRed();

  if (irValue < FINGER_IR_THRESHOLD) {
    if (validBeatCount > 0 || lastBeatMs != 0) {
      resetPulseSession();
    }
    if (millis() - lastNoFingerMsgMs > 2500) {
      lastNoFingerMsgMs = millis();
      Serial.println("[MAX30102] Chua phat hien ngon tay (dat ngon tay nhe len cam bien)...");
    }
    return;
  }

  // Theo dõi biên độ AC/DC trong từng chu kỳ nhịp để ước lượng SpO2
  if (redValue < redMin) redMin = redValue;
  if (redValue > redMax) redMax = redValue;
  if (irValue < irMin) irMin = irValue;
  if (irValue > irMax) irMax = irValue;

  if (checkForBeat(irValue)) {
    unsigned long nowMs = millis();
    if (lastBeatMs == 0) {
      lastBeatMs = nowMs;
      redMin = redMax = redValue;
      irMin = irMax = irValue;
      return;
    }

    unsigned long delta = nowMs - lastBeatMs;
    lastBeatMs = nowMs;

    float bpm = (delta > 0) ? (60.0f / (delta / 1000.0f)) : 0.0f;
    if (bpm >= 40.0f && bpm <= 200.0f) {
      rates[rateSpot++] = (byte)roundf(bpm);
      rateSpot %= RATE_SIZE;

      int sum = 0, cnt = 0;
      for (byte i = 0; i < RATE_SIZE; i++) {
        if (rates[i] > 0) { sum += rates[i]; cnt++; }
      }
      if (cnt > 0) beatAvg = sum / cnt;

      // Tính tỷ lệ R = (AC_red/DC_red) / (AC_ir/DC_ir)
      float dcRed = (redMax + redMin) * 0.5f;
      float acRed = (float)(redMax - redMin);
      float dcIr  = (irMax + irMin) * 0.5f;
      float acIr  = (float)(irMax - irMin);
      if (dcRed > 1.0f && dcIr > 1.0f && acIr > 1.0f && acRed > 0.0f) {
        float ratioR = (acRed / dcRed) / (acIr / dcIr);
        int spo2Beat = constrain((int)roundf(110.0f - 25.0f * ratioR), 85, 100);
        spo2Sum += spo2Beat;
        spo2Cnt++;
      }

      redMin = redMax = redValue;
      irMin = irMax = irValue;
      validBeatCount++;

      Serial.printf("[MAX30102] Nhip %d/%d: %.1f bpm (TB=%d bpm)\n",
                    validBeatCount, PULSE_BEATS_REQUIRED, bpm, beatAvg);

      if (validBeatCount >= PULSE_BEATS_REQUIRED && beatAvg > 0) {
        curPulse = beatAvg;
        if (spo2Cnt > 0) curSpo2 = spo2Sum / spo2Cnt;
        pulseSeq++;
        readingSeq++;
        activePulse = false;
        resetPulseSession();
        updateSensorLeds();
        emitMeasureState();
        Serial.printf("[OK] MAX30102 chot ket qua: %d bpm | SpO2 = %d%% -> LED DO\n",
                      curPulse, curSpo2);
      }
    }
  }
}

void sortFloatArray(float* arr, int n) {
  for (int i = 0; i < n - 1; i++) {
    for (int j = i + 1; j < n; j++) {
      if (arr[j] < arr[i]) {
        float t = arr[i];
        arr[i] = arr[j];
        arr[j] = t;
      }
    }
  }
}

void updateUltrasonicHeight() {
  if (!activeHeight) return;

  unsigned long nowMs = millis();
  if (nowMs - lastHeightSampleMs < HEIGHT_SAMPLE_INTERVAL_MS) return;
  lastHeightSampleMs = nowMs;

  digitalWrite(US_TRIG_PIN, LOW);
  delayMicroseconds(2);
  digitalWrite(US_TRIG_PIN, HIGH);
  delayMicroseconds(10);
  digitalWrite(US_TRIG_PIN, LOW);

  // Timeout 25 ms (~4.2 m) tránh block Wi-Fi/HTTP
  unsigned long duration = pulseIn(US_ECHO_PIN, HIGH, 25000UL);
  if (duration == 0) return;

  float distCm = (duration * 0.0343f) * 0.5f;
  float h = mountHeightCm - distCm;
  if (h < 50.0f || h > 230.0f) return;

  heightSamples[heightSampleCount++] = h;
  if (heightSampleCount >= HEIGHT_SAMPLE_TARGET) {
    sortFloatArray(heightSamples, HEIGHT_SAMPLE_TARGET);
    // Loại bỏ 2 mẫu biên (min/max), kiểm tra 5 mẫu giữa lệch <= 5.0 cm
    if ((heightSamples[5] - heightSamples[1]) <= 5.0f) {
      curHeight = roundf(heightSamples[3] * 10.0f) / 10.0f;
      heightSeq++;
      readingSeq++;
      activeHeight = false;
      resetHeightSession();
      updateSensorLeds();
      emitMeasureState();
      Serial.printf("[OK] Sieu am chot Chieu cao = %.1f cm (cach cam bien %.1f cm) -> LED DO\n",
                    curHeight, mountHeightCm - curHeight);
    } else {
      Serial.println("[SIEU AM] Gia tri chua on dinh (> 5 cm), dang do lai...");
      resetHeightSession();
    }
  }
}

// ---------------- HTTP Endpoints ----------------
void addCorsHeaders() {
  server.sendHeader("Access-Control-Allow-Origin", "*");
  server.sendHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  server.sendHeader("Access-Control-Allow-Headers", "Content-Type");
  server.sendHeader("Cache-Control", "no-store");
}

void handleLatestOptions() {
  addCorsHeaders();
  server.send(204, "text/plain", "");
}

// API chính mà App Android gọi định kỳ để lấy số đo và trạng thái cờ từng cảm biến
void handleLatest() {
  addCorsHeaders();
  String devId = cfgId.length() > 0 ? cfgId : "esp32-hw-01";
  String json = "{";
  json += "\"ok\":true";
  json += ",\"id\":\"" + jsonEscape(devId) + "\"";
  json += ",\"name\":\"" + jsonEscape(String(AP_SSID)) + "\"";
  json += ",\"weight\":" + String(curWeight, 1);
  json += ",\"height\":" + String(curHeight, 1);
  json += ",\"pulse\":" + String(curPulse);
  json += ",\"spo2\":" + String(curSpo2);
  json += ",\"systolic\":" + String(curSystolic);
  json += ",\"diastolic\":" + String(curDiastolic);
  json += ",\"seq\":" + String(readingSeq);
  json += ",\"activeWeight\":" + String(activeWeight ? "true" : "false");
  json += ",\"activeHeight\":" + String(activeHeight ? "true" : "false");
  json += ",\"activePulse\":" + String(activePulse ? "true" : "false");
  json += ",\"activeBp\":" + String(activeBp ? "true" : "false");
  json += ",\"weightSeq\":" + String(weightSeq);
  json += ",\"heightSeq\":" + String(heightSeq);
  json += ",\"pulseSeq\":" + String(pulseSeq);
  json += ",\"bpSeq\":" + String(bpSeq);
  json += ",\"max30102Ok\":" + String(max30102Ok ? "true" : "false");
  json += ",\"mountHeightCm\":" + String(mountHeightCm, 1);
  json += ",\"uptime\":" + String(millis() / 1000UL);
  json += "}";
  server.send(200, "application/json", json);
}

String buildFlagsJson() {
  String json = "{\"ok\":true";
  json += ",\"activeWeight\":" + String(activeWeight ? "true" : "false");
  json += ",\"activeHeight\":" + String(activeHeight ? "true" : "false");
  json += ",\"activePulse\":" + String(activePulse ? "true" : "false");
  json += ",\"activeBp\":" + String(activeBp ? "true" : "false");
  json += "}";
  return json;
}

void handleStart() {
  addCorsHeaders();
  String metricsArg = server.arg("metrics");
  metricsArg.trim();
  metricsArg.toLowerCase();

  if (metricsArg.length() == 0 || metricsArg == "all") {
    activeWeight = true;
    activeHeight = true;
    activePulse = true;
    activeBp = true;
  } else {
    String padded = "," + metricsArg + ",";
    activeWeight = (padded.indexOf(",weight,") >= 0);
    activeHeight = (padded.indexOf(",height,") >= 0);
    activePulse = (padded.indexOf(",pulse,") >= 0 || padded.indexOf(",spo2,") >= 0);
    activeBp = (padded.indexOf(",bp,") >= 0);
  }

  if (activePulse) resetPulseSession();
  if (activeHeight) resetHeightSession();

  updateSensorLeds();
  emitMeasureState();
  server.send(200, "application/json", buildFlagsJson());
}

void handleStop() {
  addCorsHeaders();
  activeWeight = false;
  activeHeight = false;
  activePulse = false;
  activeBp = false;
  resetPulseSession();
  resetHeightSession();
  updateSensorLeds();
  emitMeasureState();
  server.send(200, "application/json", buildFlagsJson());
}

void handleRoot() {
  server.sendHeader("Cache-Control", "no-store");
  server.send_P(200, "text/html; charset=utf-8", PORTAL_HTML);
}

void handleInfo() {
  addCorsHeaders();
  String json = "{\"name\":\"" + String(AP_SSID) + "\",\"configured\":" +
                String(hasConfig ? "true" : "false") + "}";
  server.send(200, "application/json", json);
}

void handleScan() {
  addCorsHeaders();
  int n = WiFi.scanNetworks(false, false);
  String json = "[";
  int added = 0;
  for (int i = 0; i < n && added < 20; i++) {
    String ssid = WiFi.SSID(i);
    if (ssid.length() == 0) continue;
    bool dup = false;
    for (int j = 0; j < i; j++) if (WiFi.SSID(j) == ssid) { dup = true; break; }
    if (dup) continue;
    if (added) json += ",";
    json += "{\"ssid\":\"" + jsonEscape(ssid) + "\",\"rssi\":" + String(WiFi.RSSI(i)) + "}";
    added++;
  }
  json += "]";
  WiFi.scanDelete();
  server.send(200, "application/json", json);
}

void handleSave() {
  addCorsHeaders();
  String ssid = server.arg("ssid");
  String pass = server.arg("pass");
  String id = server.arg("id");
  String key = server.arg("key");
  String url = server.arg("url");
  ssid.trim();
  pass.trim();

  if (ssid.length() == 0) {
    server.send(400, "application/json", "{\"error\":\"Ten WiFi khong duoc de trong\"}");
    return;
  }

  cfgSsid = ssid;
  cfgPass = pass;
  if (id.length() > 0) cfgId = id;
  if (key.length() > 0) cfgKey = key;
  if (url.length() > 0) cfgUrl = url;

  saveConfig(cfgSsid, cfgPass, cfgId, cfgKey, cfgUrl);
  hasConfig = true;

  server.send(200, "application/json", "{\"ok\":true}");

  Serial.printf("\n[WEB CONFIG] Da nhan WiFi moi: %s\n", cfgSsid.c_str());
  WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
}

void handleStatus() {
  addCorsHeaders();
  String s = (WiFi.status() == WL_CONNECTED) ? "wifi_ok" : "idle";
  server.send(200, "application/json", "{\"state\":\"" + s + "\"}");
}

void startHttpServer() {
  if (httpServerStarted) return;
  server.on("/", HTTP_GET, handleRoot);
  server.on("/info", HTTP_GET, handleInfo);
  server.on("/scan", HTTP_GET, handleScan);
  server.on("/save", HTTP_POST, handleSave);
  server.on("/status", HTTP_GET, handleStatus);
  server.on("/latest", HTTP_GET, handleLatest);
  server.on("/latest", HTTP_OPTIONS, handleLatestOptions);
  server.on("/start", HTTP_POST, handleStart);
  server.on("/start", HTTP_GET, handleStart);
  server.on("/start", HTTP_OPTIONS, handleLatestOptions);
  server.on("/stop", HTTP_POST, handleStop);
  server.on("/stop", HTTP_GET, handleStop);
  server.on("/stop", HTTP_OPTIONS, handleLatestOptions);
  server.onNotFound([]() {
    server.send(404, "application/json", "{\"error\":\"not_found\"}");
  });
  server.begin();
  httpServerStarted = true;
}

// ---------------- Hỗ trợ Serial Monitor ----------------
void printHelp() {
  Serial.println();
  Serial.println("================================================================");
  Serial.println("      ESP32 SUC KHOE GIA DINH (MAX30102 + SIEU AM HC-SR04)      ");
  Serial.println("================================================================");
  Serial.printf("1. WIFI RIENG (AP): SSID=%s | MK=%s | IP=192.168.4.1\n", AP_SSID, AP_PASS);
  if (WiFi.status() == WL_CONNECTED) {
    Serial.printf("   WIFI NHA (STA): %s (IP: %s)\n", cfgSsid.c_str(), WiFi.localIP().toString().c_str());
  }
  Serial.printf("2. CAM BIEN PHAN CUNG:\n");
  Serial.printf("   - MAX30102 (SDA=%d, SCL=%d): %s\n", I2C_SDA, I2C_SCL, max30102Ok ? "SAN SANG" : "KHONG TIM THAY");
  Serial.printf("   - Sieu am HC-SR04 (TRIG=%d, ECHO=%d): do cao gan = %.1f cm\n",
                US_TRIG_PIN, US_ECHO_PIN, mountHeightCm);
  Serial.println("3. LENH SERIAL:");
  Serial.println("   - wifi <Ten_WiFi> <Mat_khau>        : Ket noi Wi-Fi nha");
  Serial.println("   - mount <cm>                        : Dat chieu cao gan cam bien (100 - 300 cm)");
  Serial.println("   - set bp <tam_thu> <tam_truong>     : Nhap huyet ap thu cong (khi dang do)");
  Serial.println("   - set weight <kg>                   : Nhap can nang thu cong (khi dang do)");
  Serial.println("   - ip | state | clear | help");
  Serial.printf("   So do hien tai: %.1f kg | %.1f cm | %d bpm (SpO2 %d%%) | %d/%d mmHg (#%lu)\n",
                curWeight, curHeight, curPulse, curSpo2, curSystolic, curDiastolic, readingSeq);
  Serial.println("================================================================\n");
}

void handleSerialLine(String line) {
  line.trim();
  if (line.length() == 0) return;

  String lower = line;
  lower.toLowerCase();

  if (lower == "help" || lower == "?") {
    printHelp();
    return;
  }

  if (lower == "state") {
    emitMeasureState();
    return;
  }

  if (lower.startsWith("mount ")) {
    float cm = line.substring(6).toFloat();
    if (cm < 100.0f || cm > 300.0f) {
      Serial.println("Do cao lap dat khong hop le (100 - 300 cm).");
      return;
    }
    saveMountHeight(cm);
    Serial.printf("[OK] Da luu chieu cao gan cam bien sieu am = %.1f cm\n", mountHeightCm);
    return;
  }

  if (lower.startsWith("set ")) {
    String rest = line.substring(4);
    rest.trim();
    int sp = rest.indexOf(' ');
    if (sp < 0) {
      Serial.println("Cu phap: set <weight|height|pulse|bp> <gia_tri>");
      return;
    }
    String metric = rest.substring(0, sp);
    metric.trim();
    metric.toLowerCase();
    String valStr = rest.substring(sp + 1);
    valStr.trim();
    valStr.replace(',', ' ');

    if (metric == "weight") {
      if (!activeWeight) {
        Serial.println("[LOCKED] Can nang chua duoc App bam Bat dau do (LED DO).");
        return;
      }
      float w = valStr.toFloat();
      if (w < 1.0f || w > 400.0f) {
        Serial.println("Can nang khong hop le (1 - 400 kg).");
        return;
      }
      curWeight = w;
      weightSeq++;
      readingSeq++;
      activeWeight = false;
      updateSensorLeds();
      emitMeasureState();
      Serial.printf("[OK] Da chot Can nang = %.1f kg -> LED DO\n", curWeight);
      return;
    }

    if (metric == "height") {
      if (!activeHeight) {
        Serial.println("[LOCKED] Chieu cao chua duoc App bam Bat dau do (LED DO).");
        return;
      }
      float h = valStr.toFloat();
      if (h < 50.0f || h > 250.0f) {
        Serial.println("Chieu cao khong hop le (50 - 250 cm).");
        return;
      }
      curHeight = h;
      heightSeq++;
      readingSeq++;
      activeHeight = false;
      resetHeightSession();
      updateSensorLeds();
      emitMeasureState();
      Serial.printf("[OK] Da chot Chieu cao = %.1f cm -> LED DO\n", curHeight);
      return;
    }

    if (metric == "pulse" || metric == "spo2") {
      if (!activePulse) {
        Serial.println("[LOCKED] Nhip tim chua duoc App bam Bat dau do (LED DO).");
        return;
      }
      int sp2 = valStr.indexOf(' ');
      int p = (sp2 > 0 ? valStr.substring(0, sp2) : valStr).toInt();
      if (p < 20 || p > 250) {
        Serial.println("Nhip tim khong hop le (20 - 250 bpm).");
        return;
      }
      if (sp2 > 0) {
        int s = valStr.substring(sp2 + 1).toInt();
        if (s >= 70 && s <= 100) curSpo2 = s;
      }
      curPulse = p;
      pulseSeq++;
      readingSeq++;
      activePulse = false;
      resetPulseSession();
      updateSensorLeds();
      emitMeasureState();
      Serial.printf("[OK] Da chot Nhip tim = %d bpm (SpO2 %d%%) -> LED DO\n", curPulse, curSpo2);
      return;
    }

    if (metric == "bp") {
      if (!activeBp) {
        Serial.println("[LOCKED] Huyet ap chua duoc App bam Bat dau do (LED DO).");
        return;
      }
      int sp2 = valStr.indexOf(' ');
      if (sp2 < 0) {
        Serial.println("Cu phap: set bp <tam_thu> <tam_truong>");
        return;
      }
      int sys = valStr.substring(0, sp2).toInt();
      int dia = valStr.substring(sp2 + 1).toInt();
      if (sys < 60 || sys > 250 || dia < 30 || dia > 150 || sys <= dia) {
        Serial.println("Huyet ap khong hop le (tam thu > tam truong).");
        return;
      }
      curSystolic = sys;
      curDiastolic = dia;
      bpSeq++;
      readingSeq++;
      activeBp = false;
      updateSensorLeds();
      emitMeasureState();
      Serial.printf("[OK] Da chot Huyet ap = %d/%d mmHg -> LED DO\n", curSystolic, curDiastolic);
      return;
    }

    Serial.println("Chi so khong hop le. Dung: weight | height | pulse | bp");
    return;
  }

  if (lower == "ip") {
    Serial.println("\n[THONG TIN IP]");
    Serial.printf(" - WiFi phat rieng (AP) : http://%s/latest (SSID: %s, MK: %s)\n",
                  WiFi.softAPIP().toString().c_str(), AP_SSID, AP_PASS);
    if (WiFi.status() == WL_CONNECTED) {
      Serial.printf(" - WiFi nha (STA)       : http://%s/latest (SSID: %s)\n",
                    WiFi.localIP().toString().c_str(), cfgSsid.c_str());
    } else {
      Serial.println(" - WiFi nha (STA)       : Chua ket noi.");
    }
    Serial.println();
    return;
  }

  if (lower == "clear") {
    clearConfig();
    Serial.println("[OK] Da xoa cau hinh cu. Dang khoi dong lai ESP32...");
    delay(400);
    ESP.restart();
    return;
  }

  if (lower.startsWith("wifi ")) {
    String rest = line.substring(5);
    rest.trim();
    String ssid = "", pass = "";
    int pipeIdx = rest.indexOf('|');
    if (pipeIdx >= 0) {
      ssid = rest.substring(0, pipeIdx);
      pass = rest.substring(pipeIdx + 1);
    } else {
      int spIdx = rest.indexOf(' ');
      if (spIdx > 0) {
        ssid = rest.substring(0, spIdx);
        pass = rest.substring(spIdx + 1);
      } else {
        ssid = rest;
      }
    }
    ssid.trim();
    pass.trim();

    if (ssid.length() == 0) {
      Serial.println("Loi: Ten WiFi khong duoc de trong.");
      return;
    }

    cfgSsid = ssid;
    cfgPass = pass;
    saveConfig(cfgSsid, cfgPass, cfgId, cfgKey, cfgUrl);
    hasConfig = true;
    printedWifiIp = false;

    Serial.printf("[WIFI STA] Dang thu ket noi WiFi \"%s\"...\n", cfgSsid.c_str());
    WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
    return;
  }

  Serial.println("Lenh khong hop le. Go 'help' de xem danh sach lenh.");
}

void readSerialInput() {
  while (Serial.available() > 0) {
    char c = (char)Serial.read();
    if (c == '\r') continue;
    if (c == '\n') {
      handleSerialLine(serialBuf);
      serialBuf = "";
    } else if (serialBuf.length() < 160) {
      serialBuf += c;
    }
  }
}

// ---------------- setup & loop ----------------
void setup() {
  Serial.begin(115200);
  delay(800);

  Serial.println();
  Serial.println("****************************************************************");
  Serial.println("   KHOI DONG THIET BI SUC KHOE GIA DINH (ESP32 + CAM BIEN THAT) ");
  Serial.println("****************************************************************");

  pinMode(PIN_BOOT, INPUT_PULLUP);
  pinMode(US_TRIG_PIN, OUTPUT);
  digitalWrite(US_TRIG_PIN, LOW);
  pinMode(US_ECHO_PIN, INPUT);

  pinMode(LED_WEIGHT_GREEN, OUTPUT);
  pinMode(LED_WEIGHT_RED, OUTPUT);
  pinMode(LED_HEIGHT_GREEN, OUTPUT);
  pinMode(LED_HEIGHT_RED, OUTPUT);
  pinMode(LED_PULSE_GREEN, OUTPUT);
  pinMode(LED_PULSE_RED, OUTPUT);
  pinMode(LED_BP_GREEN, OUTPUT);
  pinMode(LED_BP_RED, OUTPUT);
  updateSensorLeds();

  if (digitalRead(PIN_BOOT) == LOW) {
    Serial.println("[BOOT] Phat hien nhan nut BOOT -> Xoa cau hinh cu.");
    clearConfig();
  } else {
    loadConfig();
  }

  initMax30102();

  WiFi.mode(WIFI_AP_STA);
  delay(100);

  bool apOk = WiFi.softAP(AP_SSID, AP_PASS);
  delay(400);
  if (apOk) {
    Serial.printf("[WIFI AP] Da bat WiFi: \"%s\" (MK: %s) | http://%s/latest\n",
                  AP_SSID, AP_PASS, WiFi.softAPIP().toString().c_str());
  } else {
    Serial.println("[WIFI AP] Khong the bat SoftAP, thu lai khong mat khau...");
    WiFi.softAP(AP_SSID);
  }

  if (hasConfig && cfgSsid.length() > 0) {
    Serial.printf("[WIFI STA] Dang ket noi toi WiFi nha: \"%s\"...\n", cfgSsid.c_str());
    WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
  }

  startHttpServer();
  Serial.println("[HTTP SERVER] Web Server da khoi dong tren cong 80.");

  printHelp();
  emitMeasureState();
}

void loop() {
  readSerialInput();
  server.handleClient();

  // Đọc cảm biến phần cứng thật khi có yêu cầu đo từ App Android
  updateMax30102();
  updateUltrasonicHeight();

  if (hasConfig && cfgSsid.length() > 0) {
    if (WiFi.status() == WL_CONNECTED) {
      if (!printedWifiIp) {
        printedWifiIp = true;
        Serial.printf("\n[WIFI STA OK] \"%s\" -> IP: http://%s/latest\n\n",
                      cfgSsid.c_str(), WiFi.localIP().toString().c_str());
      }
    } else {
      printedWifiIp = false;
      if (millis() - lastConnectAttempt > 15000) {
        lastConnectAttempt = millis();
        WiFi.reconnect();
      }
    }
  }

  delay(2);
}
