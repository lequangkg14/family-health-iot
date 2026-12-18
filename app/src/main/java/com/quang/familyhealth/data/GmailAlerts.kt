package com.quang.familyhealth.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.network.GmailAlertPayload
import com.quang.familyhealth.network.GmailClient
import java.util.Locale
import java.util.concurrent.TimeUnit

internal class GmailAlerts(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("family_health_prefs", Context.MODE_PRIVATE)
    private fun recipient(account: Account) = account.email.trim().lowercase(Locale.US)

    private fun storedRelay(): String {
        if (prefs.getBoolean("gmail_relay_disabled", false)) return ""
        val saved = runCatching {
            RememberedLogins.decrypt(prefs.getString("gmail_shared_code", null).orEmpty())
        }.getOrDefault("").trim()
        return saved.ifEmpty { GmailClient.DEFAULT_RELAY_CODE.trim() }
    }

    private fun relaySince(): Long {
        if (prefs.getBoolean("gmail_relay_disabled", false)) return 0L
        val saved = prefs.getLong("gmail_shared_since", 0L)
        if (saved > 0L) return saved
        val fallback = GmailClient.DEFAULT_RELAY_CODE.trim()
        if (!GmailClient.valid(fallback)) return 0L
        val now = System.currentTimeMillis()
        prefs.edit().putLong("gmail_shared_since", now).apply()
        return now
    }

    fun hasRelay(): Boolean = GmailClient.valid(storedRelay()) && relaySince() > 0L

    fun isOptedOut(id: String): Boolean = prefs.getBoolean("gmail_optout_$id", false)

    fun enabled(account: Account): Boolean =
        hasRelay() && GmailClient.validEmail(account.email) && !isOptedOut(account.id)

    fun status(account: Account): String = when {
        !hasRelay() -> "Chưa cấu hình trạm gửi Gmail"
        isOptedOut(account.id) -> "Đã tắt cho tài khoản này"
        !prefs.getBoolean("notifications_enabled", true) -> "Đang tạm dừng"
        else -> prefs.getString("gmail_status_${account.id}", null) ?: "Đã bật"
    }

    private fun removePayloads(prefix: String) {
        val keys = prefs.all.keys.filter { it.startsWith(prefix) }
        if (keys.isEmpty()) return
        prefs.edit().apply { keys.forEach { remove(it) } }.apply()
    }

    /** Tắt nhận cảnh báo cho riêng tài khoản [id], giữ nguyên trạm gửi chung. */
    fun disconnect(id: String) {
        prefs.edit().putBoolean("gmail_optout_$id", true)
            .remove("gmail_status_$id").apply()
        removePayloads("gmail_payload_${id}_")
        WorkManager.getInstance(app).cancelAllWorkByTag("gmail_$id")
    }

    /** Hủy các tác vụ chờ của tài khoản [id] nhưng giữ nguyên tùy chọn bật/tắt nhận thư. */
    fun clearAccountJobs(id: String) {
        prefs.edit().remove("gmail_status_$id").remove("gmail_to_$id").apply()
        removePayloads("gmail_payload_${id}_")
        WorkManager.getInstance(app).cancelAllWorkByTag("gmail_$id")
    }

    /** Xóa mã trạm gửi Gmail chung trên thiết bị này. */
    fun disconnectRelay() {
        prefs.edit().remove("gmail_shared_code")
            .remove("gmail_shared_since")
            .putBoolean("gmail_relay_disabled", true)
            .apply()
        removePayloads("gmail_payload_")
        WorkManager.getInstance(app).cancelAllWorkByTag("gmail_shared")
    }

    /** Gửi mã OTP 6 số đặt lại mật khẩu tới [email] qua trạm Gmail chung. */
    fun sendResetOtp(
        email: String,
        otp: String,
        send: (String, String, String) -> String = GmailClient::sendResetOtp
    ) {
        val code = storedRelay()
        require(GmailClient.valid(code)) {
            "Trạm gửi Gmail chưa được cấu hình. Hãy thiết lập trong Cá nhân → Cảnh báo qua Gmail."
        }
        val to = email.trim().lowercase(Locale.US)
        require(GmailClient.validEmail(to)) { "Email không hợp lệ." }
        when (send(code, to, otp)) {
            "sent" -> Unit
            "duplicate" -> error("Vừa gửi mã xong. Vui lòng kiểm tra Gmail hoặc thử lại sau 30 giây.")
            "address" -> error("Địa chỉ Gmail không hợp lệ.")
            "invalid" -> error("Mã trạm gửi Gmail không hợp lệ hoặc Apps Script chưa cập nhật phiên bản mới.")
            "quota" -> error("Đã hết hạn mức gửi Gmail hôm nay. Vui lòng thử lại sau.")
            else -> error("Không gửi được mã về Gmail. Hãy kiểm tra kết nối mạng.")
        }
    }

    fun verify(account: Account, input: String, send: (String, String, String) -> String = { c, t, e -> GmailClient.send(c, t, e) }) {
        val code = input.trim().ifEmpty { storedRelay() }
        require(GmailClient.valid(code)) { "Hãy dán toàn bộ mã kết nối từ Google Apps Script." }
        val to = recipient(account)
        require(GmailClient.validEmail(to)) { "Email đăng nhập không hợp lệ." }
        when (send(code, to, "test")) {
            "sent", "duplicate" -> Unit
            "address" -> error("Địa chỉ email nhận không hợp lệ.")
            "invalid" -> error("Mã không hợp lệ. Kiểm tra mã và quyền truy cập ứng dụng web.")
            "quota" -> error("Đã hết hạn mức gửi thư. Vui lòng thử lại sau.")
            else -> error("Chưa gửi được thư thử. Hãy kiểm tra mạng và cấu hình Apps Script.")
        }
        check(prefs.getString("session_account_id", null) == account.id) { "Hãy đăng nhập lại." }
        val id = account.id
        val encrypted = RememberedLogins.encrypt(code)
        val existingRelay = storedRelay()
        val existingSince = relaySince()
        val start = if (code == existingRelay && existingSince > 0L) existingSince else System.currentTimeMillis()
        prefs.edit()
            .putString("gmail_shared_code", encrypted)
            .putLong("gmail_shared_since", start)
            .remove("gmail_relay_disabled")
            .putBoolean("gmail_optout_$id", false)
            .putString("gmail_to_$id", to)
            .putString("gmail_status_$id", "Đã bật")
            .apply()
    }

    /** Phân loại các trường hợp cảnh báo cụ thể (huyết áp, nhịp tim, BMI kèm theo nếu có). */
    fun classifyCases(record: Measurement, member: Member?, thresholds: AlertThresholds): List<String> {
        val list = mutableListOf<String>()
        if (record.systolic >= thresholds.maxSystolic || record.diastolic >= thresholds.maxDiastolic) {
            list.add("bp_high")
        } else if (record.systolic < thresholds.minSystolic || record.diastolic < thresholds.minDiastolic) {
            list.add("bp_low")
        }
        if (record.pulse > thresholds.maxPulse) {
            list.add("pulse_high")
        } else if (record.pulse < thresholds.minPulse) {
            list.add("pulse_low")
        }
        if (member != null) {
            val bmi = member.calcBmi(record.weight)
            if (bmi > 0.0) {
                val overweight = if (thresholds.useAsianBmi) 23.0 else 25.0
                val obese = if (thresholds.useAsianBmi) 25.0 else 30.0
                when {
                    bmi < 18.5 -> list.add("bmi_low")
                    bmi >= obese -> list.add("bmi_obese")
                    bmi >= overweight -> list.add("bmi_over")
                }
            }
        }
        return list
    }

    fun buildPayload(record: Measurement, member: Member?, thresholds: AlertThresholds): GmailAlertPayload {
        val cases = classifyCases(record, member, thresholds)
        val bmiStr = member?.calcBmi(record.weight)?.takeIf { it > 0.0 }
            ?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
        return GmailAlertPayload(
            cases = cases,
            memberName = member?.name?.trim()?.take(40).orEmpty(),
            bp = "${record.systolic}/${record.diastolic}",
            pulse = record.pulse,
            bmi = bmiStr,
            time = "${record.formattedTime()} ${record.formattedDate()}"
        )
    }

    fun queue(
        account: Account,
        records: Sequence<Measurement>,
        thresholds: AlertThresholds,
        membersById: Map<Long, Member> = emptyMap(),
        enqueue: (Data) -> Unit = ::schedule
    ) {
        if (!account.active || !enabled(account) || !prefs.getBoolean("notifications_enabled", true)) return
        val start = relaySince()
        val to = recipient(account)
        prefs.edit().putString("gmail_to_${account.id}", to).apply()
        val now = System.currentTimeMillis()
        for (record in records) {
            if (record.timestamp < start || record.timestamp < now - DAY || !record.isAlert(thresholds)) continue
            val event = GmailClient.hash("${record.memberId}:${record.id}:${record.timestamp}")
            val payload = buildPayload(record, membersById[record.memberId], thresholds)
            val encryptedPayload = RememberedLogins.encrypt(payload.toJson().toString())
            val data = Data.Builder().putString("owner", account.id).putString("event", event)
                .putLong("start", start).putLong("queued", now).build()
            prefs.edit()
                .putString("gmail_payload_${account.id}_$event", encryptedPayload)
                .putString("gmail_status_${account.id}", "Đang chờ gửi")
                .apply()
            enqueue(data)
        }
    }

    private fun schedule(data: Data) {
        val id = data.getString("owner")
        val request = OneTimeWorkRequest.Builder(GmailAlertWorker::class.java)
            .addTag("gmail_$id")
            .addTag("gmail_shared")
            .setInputData(data)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork("gmail_${id}_${data.getString("event")}",
            ExistingWorkPolicy.KEEP, request)
    }

    /** Trả về true nếu cần thử lại. WorkManager không lưu mã kết nối hay số đo. */
    fun deliver(
        data: Data,
        attempt: Int,
        send: (String, String, String, GmailAlertPayload?) -> String = GmailClient::send
    ): Boolean {
        val id = data.getString("owner") ?: return false
        val event = data.getString("event") ?: return false
        val payloadKey = "gmail_payload_${id}_$event"
        val to = prefs.getString("gmail_to_$id", null)
        val start = data.getLong("start", 0)
        if (to.isNullOrBlank() || !hasRelay() || isOptedOut(id) || relaySince() != start || !prefs.getBoolean("notifications_enabled", true)) {
            prefs.edit().remove(payloadKey).apply()
            return false
        }
        val payload = runCatching {
            GmailAlertPayload.fromJson(RememberedLogins.decrypt(prefs.getString(payloadKey, null).orEmpty()))
        }.getOrNull()
        val expired = System.currentTimeMillis() - data.getLong("queued", 0) > DAY
        val result = if (expired) "expired" else send(storedRelay(), to, event, payload)
        val retry = (result == "retry" || result == "quota") && attempt < 12
        val status = when {
            result == "sent" || result == "duplicate" -> "Đã gửi cảnh báo"
            retry -> "Chưa gửi được, sẽ thử lại"
            result == "invalid" || result == "address" -> "Cần kết nối lại"
            else -> "Không gửi được cảnh báo gần nhất"
        }
        prefs.edit().apply {
            if (!retry) remove(payloadKey)
            if (hasRelay() && !isOptedOut(id) && relaySince() == start) {
                putString("gmail_status_$id", status)
            }
        }.apply()
        return retry
    }

    companion object { private const val DAY = 86_400_000L }
}

class GmailAlertWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = if (GmailAlerts(applicationContext).deliver(inputData, runAttemptCount))
        Result.retry() else Result.success()
}
