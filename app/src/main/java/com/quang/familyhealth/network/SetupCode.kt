package com.quang.familyhealth.network

import android.util.Base64
import org.json.JSONObject

/**
 * Tạo và giải mã "Mã cấu hình nhanh" (định dạng `FH1.<base64>`).
 * Dùng để dán vào trang web cấu hình WiFi của ESP32 (`http://192.168.4.1`).
 */
object SetupCode {

    fun build(deviceId: String, apiKey: String, serverUrl: String = "https://local.demo/api/ingest"): String {
        val json = JSONObject().apply {
            put("id", deviceId)
            put("key", apiKey)
            put("url", serverUrl)
        }.toString()
        val b64 = Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "FH1.$b64"
    }
}
