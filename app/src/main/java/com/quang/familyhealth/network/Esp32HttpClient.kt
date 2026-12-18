package com.quang.familyhealth.network

import com.quang.familyhealth.model.Esp32ConnState
import com.quang.familyhealth.model.Esp32DirectStatus
import com.quang.familyhealth.model.IotMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bộ giao tiếp HTTP thuần Android (`HttpURLConnection`) để đọc trực tiếp dữ liệu và điều khiển đo trên ESP32.
 * Chạy trên Thread nền và không cần thư viện mạng bên ngoài.
 */
object Esp32HttpClient {

    /** Chuẩn hóa chuỗi IP/URL người dùng nhập thành base URL `http://<host>`. */
    private fun normalizeBase(rawHost: String): String {
        val clean = rawHost.trim().trimEnd('/')
            .replace(Regex("/(latest|start|stop)$", RegexOption.IGNORE_CASE), "")
        if (clean.isEmpty()) return ""
        return if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) {
            clean
        } else {
            "http://$clean"
        }
    }

    /** Chuẩn hóa chuỗi IP/URL người dùng nhập thành địa chỉ đầy đủ `http://<host>/latest`. */
    fun normalizeEndpoint(rawHost: String): String {
        val base = normalizeBase(rawHost)
        return if (base.isEmpty()) "" else "$base/latest"
    }

    /** Gửi HTTP GET tới ESP32 (timeout 2.2 giây) và phân tích JSON trả về. */
    fun fetchLatest(rawHost: String): Result<Esp32DirectStatus> {
        val endpoint = normalizeEndpoint(rawHost)
        if (endpoint.isEmpty()) {
            return Result.failure(IllegalArgumentException("Địa chỉ IP trống."))
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2200
                readTimeout = 2200
                useCaches = false
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(RuntimeException("ESP32 trả về mã HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            check(json.optBoolean("ok", true)) { "ESP32 chưa sẵn sàng." }
            val payload = Esp32DirectStatus(
                state = Esp32ConnState.CONNECTED,
                host = rawHost,
                deviceId = json.optString("id", "esp32"),
                deviceName = json.optString("name", "ESP32"),
                height = if (json.has("height") && !json.isNull("height")) json.optDouble("height") else null,
                pulse = if (json.has("pulse") && !json.isNull("pulse")) json.optInt("pulse") else null,
                spo2 = if (json.has("spo2") && !json.isNull("spo2")) json.optInt("spo2") else null,
                systolic = if (json.has("systolic") && !json.isNull("systolic")) json.optInt("systolic") else null,
                diastolic = if (json.has("diastolic") && !json.isNull("diastolic")) json.optInt("diastolic") else null,
                seq = json.optLong("seq", 0L),
                activeHeight = json.optBoolean("activeHeight", false),
                activePulse = json.optBoolean("activePulse", false),
                activeBp = json.optBoolean("activeBp", false),
                heightSeq = json.optLong("heightSeq", 0L),
                pulseSeq = json.optLong("pulseSeq", 0L),
                bpSeq = json.optLong("bpSeq", 0L)
            )
            Result.success(payload)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun sendControlPost(rawHost: String, pathAndQuery: String): Result<Unit> {
        val base = normalizeBase(rawHost)
        if (base.isEmpty()) {
            return Result.failure(IllegalArgumentException("Chưa nhập địa chỉ IP ESP32."))
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$base$pathAndQuery").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2200
                readTimeout = 2200
                useCaches = false
                doOutput = true
                setFixedLengthStreamingMode(0)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(RuntimeException("ESP32 trả về mã HTTP $code"))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /** Gửi lệnh bật LED xanh và mở khóa đo chỉ các chỉ số được chọn xuống ESP32. */
    fun startMeasurement(rawHost: String, metrics: Set<IotMetric>): Result<Unit> {
        if (metrics.isEmpty()) {
            return Result.failure(IllegalArgumentException("Hãy chọn ít nhất 1 chỉ số để đo."))
        }
        val joined = metrics.joinToString(",") { it.key }
        return sendControlPost(rawHost, "/start?metrics=$joined")
    }

    /** Hủy phiên đo hiện tại và chuyển toàn bộ LED về đỏ (khóa gửi). */
    fun stopMeasurement(rawHost: String): Result<Unit> = sendControlPost(rawHost, "/stop")
}
