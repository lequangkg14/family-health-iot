# Hệ Thống Theo Dõi Sức Khỏe Gia Đình — Android Kotlin & IoT ESP32

[![Android](https://img.shields.io/badge/Android-Kotlin%20Native-3DDC84?logo=android&logoColor=white)](https://developer.android.com/kotlin)
[![MCU](https://img.shields.io/badge/MCU-ESP32%20DevKit%20V1-blue.svg)](https://www.espressif.com/en/products/socs/esp32)
[![Sensors](https://img.shields.io/badge/Sensors-MAX30102%20%2B%20HC--SR04-orange.svg)](#phần-cứng-iot--sơ-đồ-đấu-nối)
[![Backend](https://img.shields.io/badge/Backend-Python%20%2B%20SQLite%20WAL-3776AB.svg)](https://www.sqlite.org/)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

Hệ thống theo dõi sức khỏe gia đình đa nền tảng kết hợp **ứng dụng Android Native (100% Kotlin)**, **thiết bị đo phần cứng thật trên ESP32** (`MAX30102` + cảm biến siêu âm `HC-SR04/HY-SRF05`), **máy chủ đồng bộ Python/SQLite LAN** (tùy chọn Cloud/Firebase) và **trạm cảnh báo Gmail/OTP** qua Google Apps Script.

> **Lưu ý y tế:** Các chỉ số đo được, phân loại BMI và cảnh báo chỉ mang tính tham khảo theo dõi sức khỏe hằng ngày, không thay thế chẩn đoán y khoa chuyên môn.

---

## Tính năng nổi bật

- **Ứng dụng Android Native (100% Kotlin, 21 màn hình, Light/Dark Mode):**
  - Theo dõi các chỉ số **Chiều cao, Cân nặng, BMI, Nhịp tim, SpO2 và Huyết áp** theo từng thành viên gia đình.
  - Vẽ biểu đồ xu hướng `7 / 14 / 30 ngày` trực tiếp bằng **Android Canvas** (`HealthChartView`), tự động dọn dữ liệu quá 30 ngày theo cơ chế cuốn chiếu.
  - Phân quyền **Admin / User CRUD**: tạo/khóa tài khoản, quản lý yêu cầu gia nhập gia đình (`FAM-XXXX`), tùy chỉnh 6 ngưỡng cảnh báo an toàn.
- **Bảo mật & độ tin cậy:**
  - Mật khẩu tài khoản băm bằng **Argon2id** (`AccountPassword.kt`).
  - Danh sách tài khoản đăng nhập nhanh mã hóa bằng **Android Keystore AES-GCM** (`RememberedLogins.kt`).
  - Khôi phục mật khẩu bằng **OTP 6 số** gửi về Gmail (băm SHA-256, hiệu lực 10 phút, tối đa 5 lần nhập sai) và hàng đợi **WorkManager** tự động thử lại tối đa 24 giờ khi mất mạng.
- **Thiết bị IoT ESP32 phần cứng thật (`MAX30102` + `HC-SR04/HY-SRF05`):**
  - **Nhịp tim (BPM) & SpO2:** Đọc cảm biến quang học `MAX30102` qua I2C (`checkForBeat` + trung bình 4 nhịp, thu 6 nhịp hợp lệ, ước lượng SpO2 từ tỷ lệ AC/DC Red/IR).
  - **Chiều cao (cm):** Đo bằng cảm biến siêu âm `HC-SR04 / HY-SRF05` gắn trần/giá đỡ (`mountHeightCm` lưu NVS, mặc định `200.0 cm`), thu 7 mẫu cách nhau `120 ms`, lọc ổn định và lấy trung vị.
  - **Wi-Fi AP/STA & Captive Portal:** Tự phát điểm truy cập `FamilyHealth-ESP32` (`192.168.4.1`) kèm giao diện web cấu hình Wi-Fi nhà lưu vào NVS `Preferences`, giao tiếp REST API (`/latest`, `/start`, `/stop`) với 4 cặp LED trạng thái Xanh/Đỏ.
- **Đồng bộ đa thiết bị & Cảnh báo Gmail:** Hỗ trợ đồng bộ LAN qua **Python `ThreadingHTTPServer` + SQLite WAL** (`server_python/family_server.py`) hoặc Cloud JSON/Firebase, cùng trạm gửi email phân loại **7 tình huống cảnh báo sức khỏe** (`bp_high`, `bp_low`, `pulse_high`, `pulse_low`, `bmi_low`, `bmi_over`, `bmi_obese`).

---

## Kiến trúc hệ thống

```mermaid
flowchart LR
    subgraph HARDWARE["Thiết bị đo IoT (ESP32 DevKit V1)"]
        MAX["MAX30102 (I2C: Nhịp tim + SpO2)"]
        US["HC-SR04 / HY-SRF05 (Siêu âm: Chiều cao)"]
        LEDS["4x LED Xanh/Đỏ (Trạng thái đo)"]
        FW["Firmware HTTP REST + Captive Portal (Port 80)"]
    end

    subgraph ANDROID["Ứng dụng Android (Kotlin Native)"]
        UI["21 Screens + Canvas Charts (Light/Dark Mode)"]
        SEC["Argon2id + Keystore AES-GCM + WorkManager"]
        POLL["Esp32HttpClient (/latest, /start, /stop)"]
        SYNC["ServerSyncClient + GmailClient"]
    end

    subgraph BACKEND["Đồng bộ & Cảnh báo"]
        PY["Python Server + SQLite WAL (Port 8000)"]
        CLOUD["Cloud JSON / Firebase (Tùy chọn)"]
        GAS["Google Apps Script (Gmail Cảnh báo & OTP)"]
    end

    MAX --> FW
    US --> FW
    FW --> LEDS
    FW <-- "Wi-Fi HTTP (AP 192.168.4.1 / LAN)" --> POLL
    POLL --> UI --> SEC
    UI --> SYNC
    SYNC <-- "LAN HTTP" --> PY
    SYNC <-- "HTTPS" --> CLOUD
    SEC -- "HTTPS POST (WorkManager)" --> GAS
```

---

## Phần cứng IoT & Sơ đồ đấu nối

### Danh sách linh kiện (BOM)

| STT | Linh kiện | Vai trò |
| :-: | :--- | :--- |
| 1 | **ESP32 DevKit V1 (30/38 chân)** | Vi điều khiển trung tâm: đọc cảm biến, phát Wi-Fi AP/STA và chạy HTTP Server |
| 2 | **Module MAX30102** | Đo nhịp tim (BPM) và độ bão hòa oxy trong máu (SpO2) qua I2C |
| 3 | **Cảm biến siêu âm HC-SR04 / HY-SRF05** | Đo khoảng cách từ giá đỡ trên cao tới đỉnh đầu để tính chiều cao (`cm`) |
| 4 | **4 cặp LED Xanh/Đỏ + điện trở 220 Ω** | Hiển thị trạng thái Sẵn sàng (Đỏ) / Đang đo (Xanh) cho 4 kênh chỉ số |
| 5 | **Điện trở chia áp (1 kΩ & 2 kΩ)** | Hạ mức logic chân `ECHO` (`5 V → 3.3 V`) bảo vệ GPIO ESP32 |

### Ánh xạ chân kết nối (ESP32 Pinout)

| Chức năng | Chân ESP32 | Ghi chú kỹ thuật |
| :--- | :--- | :--- |
| **MAX30102 (I2C)** | `SDA = GPIO 21`, `SCL = GPIO 22` | Nguồn `3.3 V`, tốc độ `I2C_SPEED_FAST` (`400 kHz`) |
| **Siêu âm HC-SR04 / HY-SRF05** | `TRIG = GPIO 18`, `ECHO = GPIO 19` | **Bắt buộc dùng cầu chia áp `5V → 3.3V` trên chân `ECHO`**; chỉnh độ cao gắn cảm biến qua lệnh Serial `mount <cm>` |
| **LED Cân nặng (Xanh / Đỏ)** | `GPIO 13` (Xanh), `GPIO 12` (Đỏ) | `GPIO 12` là strapping pin (chỉ nối LED qua trở xuống GND để không cản quá trình boot) |
| **LED Chiều cao (Xanh / Đỏ)** | `GPIO 14` (Xanh), `GPIO 27` (Đỏ) | Sáng Xanh khi App gọi `/start?metrics=height` |
| **LED Nhịp tim (Xanh / Đỏ)** | `GPIO 26` (Xanh), `GPIO 25` (Đỏ) | Sáng Xanh khi App gọi `/start?metrics=pulse` |
| **LED Huyết áp (Xanh / Đỏ)** | `GPIO 33` (Xanh), `GPIO 32` (Đỏ) | Sáng Xanh khi App gọi `/start?metrics=bp` |
| **Nút xóa cấu hình (BOOT)** | `GPIO 0` | Giữ khi cấp nguồn để xóa Wi-Fi và thông số `mount` đã lưu |

---

## Cấu trúc thư mục

```text
family-health-iot/
├── app/
│   ├── build.gradle
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/GmailAlerts.gs                         # Script trạm gửi Gmail cảnh báo & OTP 6 số
│       │   ├── java/com/quang/familyhealth/
│       │   │   ├── MainActivity.kt                           # Điều phối 21 màn hình, polling ESP32 & sync
│       │   │   ├── data/                                     # LocalRepository, Argon2id, Keystore AES-GCM, GmailAlerts, SeedData
│       │   │   ├── model/                                    # DataModels, Esp32Connection, IotMeasurement
│       │   │   ├── network/                                  # Esp32HttpClient, ServerSyncClient, GmailClient, SetupCode
│       │   │   └── ui/                                       # components/ (Canvas charts, theme) & screens/ (21 màn hình)
│       │   └── res/
│       ├── test/                                             # Unit tests (JVM Kotlin & NodeJS GmailAlerts.test.cjs)
│       └── androidTest/                                      # Android instrumented UI tests
├── esp32/
│   └── family_health_device/
│       ├── family_health_device.ino                          # Firmware ESP32 phần cứng thật (MAX30102 + HC-SR04 + HTTP)
│       └── portal_html.h                                     # Giao diện web Captive Portal cấu hình Wi-Fi
├── server_python/
│   └── family_server.py                                      # Máy chủ LAN Python + SQLite WAL & Web Dashboard (Port 8000)
├── gradle/                                                   # Gradle wrapper
├── .gitignore
├── LICENSE
└── README.md
```

---

## Hướng dẫn cài đặt và sử dụng

### 1. Nạp Firmware phần cứng ESP32
1. Mở [family_health_device.ino](esp32/family_health_device/family_health_device.ino) bằng **Arduino IDE** (chọn board `ESP32 Dev Module`).
2. Cài đặt thư viện **`SparkFun MAX3010x Pulse and Proximity Sensor Library`** qua *Library Manager*.
3. Nạp code lên ESP32, mở **Serial Monitor** ở tốc độ `115200 baud`:
   - Cấu hình độ cao gắn cảm biến siêu âm từ mặt sàn (mặc định `200.0 cm`):
     ```text
     mount 210.5
     ```
   - *(Tùy chọn)* Kết nối vào Wi-Fi nhà để dùng chung mạng với điện thoại, hoặc truy cập Captive Portal `http://192.168.4.1` khi kết nối Wi-Fi `FamilyHealth-ESP32` (mật khẩu `12345678`):
     ```text
     wifi TenWiFi MatKhau
     ```
   - Với các chỉ số chưa gắn mạch (Huyết áp / Cân nặng), có thể nhập bổ sung qua Serial khi App bấm **Bắt đầu đo**: `set bp 120 80` hoặc `set weight 65.5`.

### 2. Build ứng dụng Android
1. Mở thư mục `family-health-iot/` bằng **Android Studio** (hoặc chạy Gradle wrapper từ terminal):
   ```bash
   ./gradlew assembleDebug
   ```
2. Cài APK lên điện thoại (`minSdk 24`, `targetSdk 36`).
3. **Tài khoản Demo khởi tạo sẵn** (20 ngày dữ liệu mẫu cho 4 thành viên gia đình `FAM-2026`):
   - **Admin:** `admin@gmail.com` / `Admin123`
   - **User:** `ba@gmail.com`, `me@gmail.com`, `emgai@gmail.com` / `User123`

### 3. Chạy Server đồng bộ LAN *(tùy chọn)*
Để đồng bộ đa điện thoại qua mạng Wi-Fi nội bộ không cần Internet:
```bash
python server_python/family_server.py
```
Server chạy trên cổng `8000`, tự động tạo file SQLite `server_python/family_health.db` (đã cấu hình bỏ qua trong `.gitignore`) và hiển thị IP LAN để nhập vào mục **Cấu hình đồng bộ** trên App.

### 4. Cấu hình gửi cảnh báo & OTP qua Gmail *(tùy chọn)*
> **Lưu ý bảo mật:** Dự án để trống `DEFAULT_RELAY_CODE` trong [GmailClient.kt](app/src/main/java/com/quang/familyhealth/network/GmailClient.kt) nhằm tránh lộ thông tin cá nhân/API trên mã nguồn công khai.

1. Tạo dự án trên [Google Apps Script](https://script.google.com/), dán nội dung từ [GmailAlerts.gs](app/src/main/assets/GmailAlerts.gs).
2. Chọn **Deploy → New deployment → Web app** (`Execute as: Me`, `Who has access: Anyone`) và chạy hàm `taoMaKetNoi`.
3. Lấy giá trị `MA_KET_NOI` trong **Project Settings → Script properties** rồi dán trực tiếp vào màn hình **Cá nhân → Cảnh báo qua Gmail** trong ứng dụng.

---

## Kiểm thử (Testing)

Chạy Unit Tests Kotlin và kiểm thử logic phân loại cảnh báo JavaScript:
```bash
./gradlew test
node app/src/test/js/GmailAlerts.test.cjs
```

---

## Giấy phép (License)

Dự án được phát hành theo giấy phép [MIT License](LICENSE).
