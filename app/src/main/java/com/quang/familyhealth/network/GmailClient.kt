package com.quang.familyhealth.network

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal data class GmailAlertPayload(
    val cases: List<String>,
    val memberName: String = "",
    val bp: String = "",
    val pulse: Int? = null,
    val bmi: String = "",
    val time: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("cases", JSONArray(cases))
        if (memberName.isNotBlank()) put("member", memberName)
        if (bp.isNotBlank()) put("bp", bp)
        if (pulse != null) put("pulse", pulse)
        if (bmi.isNotBlank()) put("bmi", bmi)
        if (time.isNotBlank()) put("time", time)
    }

    companion object {
        fun fromJson(raw: String?): GmailAlertPayload? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                val arr = o.optJSONArray("cases")
                val cases = mutableListOf<String>()
                if (arr != null) for (i in 0 until arr.length()) cases.add(arr.optString(i))
                GmailAlertPayload(
                    cases = cases.filter { it.isNotBlank() },
                    memberName = o.optString("member", ""),
                    bp = o.optString("bp", ""),
                    pulse = if (o.has("pulse") && !o.isNull("pulse")) o.optInt("pulse") else null,
                    bmi = o.optString("bmi", ""),
                    time = o.optString("time", "")
                )
            }.getOrNull()
        }
    }
}

internal object GmailClient {
    /** (Tùy chọn) Dán sẵn MA_KET_NOI từ Google Apps Script vào đây (hoặc cấu hình trong app) để gửi Gmail cảnh báo và OTP. */
    const val DEFAULT_RELAY_CODE = ""

    private val pairing = Regex("https://script[.]google[.]com/macros/s/[A-Za-z0-9_-]+/exec#[a-fA-F0-9]{64}")
    private val emailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")
    private val otpPattern = Regex("^\\d{6}$")

    fun valid(code: String) = pairing.matches(code)

    fun validEmail(email: String): Boolean = email.trim().let { it.length <= 120 && emailPattern.matches(it) }

    fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(Locale.US, it) }

    fun send(code: String, recipientEmail: String, event: String, payload: GmailAlertPayload? = null): String {
        if (!valid(code)) return "invalid"
        if (!validEmail(recipientEmail)) return "address"
        val body = JSONObject().put("key", code.substringAfter('#'))
            .put("to", recipientEmail.trim().lowercase(Locale.US))
            .put("event", event)
        if (payload != null && event != "test") {
            body.put("cases", JSONArray(payload.cases))
            if (payload.memberName.isNotBlank()) body.put("member", payload.memberName)
            if (payload.bp.isNotBlank()) body.put("bp", payload.bp)
            if (payload.pulse != null) body.put("pulse", payload.pulse)
            if (payload.bmi.isNotBlank()) body.put("bmi", payload.bmi)
            if (payload.time.isNotBlank()) body.put("time", payload.time)
        }
        return postJson(code, body)
    }

    fun sendResetOtp(code: String, recipientEmail: String, otp: String): String {
        if (!valid(code)) return "invalid"
        if (!validEmail(recipientEmail)) return "address"
        val cleanOtp = otp.trim()
        if (!otpPattern.matches(cleanOtp)) return "invalid"
        val body = JSONObject().put("key", code.substringAfter('#'))
            .put("to", recipientEmail.trim().lowercase(Locale.US))
            .put("event", "reset_otp")
            .put("otp", cleanOtp)
        return postJson(code, body)
    }

    private fun postJson(code: String, body: JSONObject): String {
        return try {
            val post = connect(URL(code.substringBefore('#')))
            val target = try {
                post.requestMethod = "POST"
                post.doOutput = true
                post.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                post.outputStream.use { it.write(body.toString().toByteArray()) }
                when (post.responseCode) {
                    200 -> return readStatus(post)
                    302, 303 -> URL(post.getHeaderField("Location") ?: return "invalid")
                    401, 403, 404 -> return "invalid"
                    else -> return "retry"
                }
            } finally {
                post.disconnect()
            }
            // ContentService chuyển hướng tới kết quả. Chỉ GET, không chuyển tiếp mã kết nối.
            if (target.protocol != "https" || target.host != "script.googleusercontent.com") return "invalid"
            val result = connect(target)
            try { readStatus(result) } finally { result.disconnect() }
        } catch (_: Exception) {
            "retry"
        }
    }

    private fun connect(url: URL) = (url.openConnection() as HttpsURLConnection).apply {
        connectTimeout = 6000
        readTimeout = 15000
        instanceFollowRedirects = false
        useCaches = false
    }

    private fun readStatus(connection: HttpsURLConnection): String {
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        return runCatching { JSONObject(text).getString("status") }.getOrDefault("invalid")
    }
}
