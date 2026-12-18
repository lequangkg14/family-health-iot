package com.quang.familyhealth.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Esp32DirectStatus
import com.quang.familyhealth.model.canConnectEsp32
import com.quang.familyhealth.model.matchEsp32
import com.quang.familyhealth.model.FamilyRequest
import com.quang.familyhealth.model.LatestReading
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.model.SavedCredential
import com.quang.familyhealth.network.GmailClient
import com.quang.familyhealth.network.ServerSyncClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Kho lưu trữ dữ liệu cục bộ (JSON + SharedPreferences) kết hợp đồng bộ Server Python + SQLite.
 * - Khi chưa cấu hình Server IP: chạy 100% độc lập trên điện thoại.
 * - Khi có Server IP (VD: 192.168.1.22:8000): mọi thay đổi được đẩy lên SQLite Server và đồng bộ giữa nhiều điện thoại.
 */
class LocalRepository(private val context: Context) {

    private val dbFile = File(context.filesDir, "family_health_kotlin_db.json")
    private val prefs = context.getSharedPreferences("family_health_prefs", Context.MODE_PRIVATE)
    internal val gmail = GmailAlerts(context)
    private val random = SecureRandom()
    private val syncExecutor = Executors.newSingleThreadExecutor()

    private val members = mutableListOf<Member>()
    private val measurements = mutableListOf<Measurement>()
    private val accounts = mutableListOf<Account>()
    private val devices = mutableListOf<Device>()
    private val familyRequests = mutableListOf<FamilyRequest>()

    @Volatile
    private var localServerVersion: Long = 0L

    @Volatile
    private var lastServerSyncAt: Long = 0L

    @Volatile
    private var lastServerError: String? = null

    init {
        if (!prefs.getBoolean("cloud_default_v2", false)) {
            prefs.edit()
                .putString("server_host", ServerSyncClient.DEFAULT_CLOUD_HOST)
                .putBoolean("cloud_default_v2", true)
                .apply()
        }
        loadFromDisk()
    }

    // ==================== ĐỌC / GHI JSON & PARSE TRẠNG THÁI ====================

    @Synchronized
    private fun loadFromDisk() {
        if (!dbFile.exists()) {
            resetToSeedData(pushToServer = false)
            return
        }
        try {
            val root = JSONObject(dbFile.readText(Charsets.UTF_8))
            applyJsonToMemory(root, fromServer = false)
        } catch (_: Exception) {
            resetToSeedData(pushToServer = false)
        }
    }

    @Synchronized
    private fun applyJsonToMemory(root: JSONObject, fromServer: Boolean = true) {
        val previous = if (fromServer) getCurrentAccount()?.takeIf(gmail::enabled) else null
        val known = previous?.let { measurements.mapTo(HashSet()) { record -> record.id } }
        members.clear()
        measurements.clear()
        accounts.clear()
        devices.clear()
        familyRequests.clear()

        val memArr = root.optJSONArray("members") ?: JSONArray()
        for (i in 0 until memArr.length()) {
            val o = memArr.getJSONObject(i)
            members.add(
                Member(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    birth = o.getString("birth"),
                    gender = o.getString("gender"),
                    height = o.getDouble("height"),
                    weight = o.getDouble("weight"),
                    avatar = o.optInt("avatar", 0),
                    familyCode = o.optString("familyCode", "FAM-2026"),
                    avatarBase64 = o.optString("avatarBase64", "").ifBlank { null }
                )
            )
        }

        val accArr = root.optJSONArray("accounts") ?: JSONArray()
        for (i in 0 until accArr.length()) {
            val o = accArr.getJSONObject(i)
            val viewable = mutableListOf<Long>()
            val vArr = o.optJSONArray("viewableMemberIds") ?: JSONArray()
            for (j in 0 until vArr.length()) viewable.add(vArr.getLong(j))
            accounts.add(
                Account(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    email = o.getString("email"),
                    password = o.getString("password"),
                    role = Role.fromString(o.optString("role", "user")),
                    memberId = o.getLong("memberId"),
                    active = o.optBoolean("active", true),
                    viewableMemberIds = viewable,
                    familyCode = o.optString("familyCode", "FAM-2026")
                )
            )
        }

        val meaArr = root.optJSONArray("measurements") ?: JSONArray()
        for (i in 0 until meaArr.length()) {
            val o = meaArr.getJSONObject(i)
            measurements.add(
                Measurement(
                    id = o.getLong("id"),
                    memberId = o.getLong("memberId"),
                    weight = o.getDouble("weight"),
                    systolic = o.getInt("systolic"),
                    diastolic = o.getInt("diastolic"),
                    pulse = o.getInt("pulse"),
                    source = o.getString("source"),
                    timestamp = o.getLong("timestamp")
                )
            )
        }
        measurements.sortByDescending { it.timestamp }

        val devArr = root.optJSONArray("devices") ?: JSONArray()
        for (i in 0 until devArr.length()) {
            val o = devArr.getJSONObject(i)
            val assigned = mutableListOf<Long>()
            val aArr = o.optJSONArray("assignedMemberIds") ?: JSONArray()
            for (j in 0 until aArr.length()) assigned.add(aArr.getLong(j))

            val latestObj = o.optJSONObject("latest")
            val latest = latestObj?.let {
                LatestReading(
                    weight = if (it.has("weight") && !it.isNull("weight")) it.getDouble("weight") else null,
                    height = if (it.has("height") && !it.isNull("height")) it.getDouble("height") else null,
                    pulse = if (it.has("pulse") && !it.isNull("pulse")) it.getInt("pulse") else null,
                    systolic = if (it.has("systolic") && !it.isNull("systolic")) it.getInt("systolic") else null,
                    diastolic = if (it.has("diastolic") && !it.isNull("diastolic")) it.getInt("diastolic") else null,
                    spo2 = if (it.has("spo2") && !it.isNull("spo2")) it.getInt("spo2") else null,
                    at = it.getLong("at")
                )
            }

            devices.add(
                Device(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    model = o.getString("model"),
                    apiKey = o.optString("apiKey", ""),
                    assignedMemberIds = assigned,
                    lastSeen = if (o.has("lastSeen") && !o.isNull("lastSeen")) o.getLong("lastSeen") else null,
                    latest = latest,
                    familyCode = o.optString("familyCode", "FAM-2026")
                )
            )
        }

        val reqArr = root.optJSONArray("requests") ?: JSONArray()
        for (i in 0 until reqArr.length()) {
            val o = reqArr.getJSONObject(i)
            familyRequests.add(
                FamilyRequest(
                    id = o.getLong("id"),
                    familyCode = o.getString("familyCode"),
                    adminId = o.getString("adminId"),
                    adminName = o.getString("adminName"),
                    userId = o.getString("userId"),
                    userName = o.getString("userName"),
                    userEmail = o.getString("userEmail"),
                    direction = o.getString("direction"),
                    status = o.optString("status", "PENDING"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
        pruneExpiredData()
        if (previous != null && known != null) {
            val actor = getCurrentAccount()
            if (actor == null || !gmail.enabled(actor)) {
                gmail.clearAccountJobs(previous.id)
            } else {
                notifyNewAlerts(actor, measurements.asSequence().filter { it.id !in known })
            }
        }
    }

    private fun notifyNewAlerts(actor: Account, fresh: Sequence<Measurement>) {
        if (!isNotificationsEnabled() || !gmail.enabled(actor)) return
        val visibleMembers = getVisibleMembers(actor).associateBy { it.id }
        gmail.queue(actor, fresh.filter { it.memberId in visibleMembers }, getAlertThresholds(), visibleMembers)
    }

    /** Tự động xóa các lượt đo sức khỏe và lời mời gia đình đã cũ quá 30 ngày (cuốn chiếu theo biểu đồ 30 ngày). */
    @Synchronized
    fun pruneExpiredData(now: Long = System.currentTimeMillis()): Int {
        val cutoff = now - ServerSyncClient.RETENTION_MS
        val beforeCount = measurements.size + familyRequests.size
        measurements.removeAll { it.timestamp in 1 until cutoff }
        familyRequests.removeAll { it.createdAt in 1 until cutoff }
        return beforeCount - (measurements.size + familyRequests.size)
    }

    private fun memberToJson(m: Member) = JSONObject().apply {
        put("id", m.id); put("name", m.name); put("birth", m.birth)
        put("gender", m.gender); put("height", m.height); put("weight", m.weight)
        put("avatar", m.avatar); put("familyCode", m.familyCode)
        if (!m.avatarBase64.isNullOrBlank()) put("avatarBase64", m.avatarBase64)
    }

    private fun accountToJson(a: Account) = JSONObject().apply {
        put("id", a.id); put("name", a.name); put("email", a.email)
        put("password", a.password); put("role", a.role.wireValue)
        put("memberId", a.memberId); put("active", a.active)
        put("viewableMemberIds", JSONArray(a.viewableMemberIds))
        put("familyCode", a.familyCode)
    }

    private fun measurementToJson(r: Measurement) = JSONObject().apply {
        put("id", r.id); put("memberId", r.memberId); put("weight", r.weight)
        put("systolic", r.systolic); put("diastolic", r.diastolic)
        put("pulse", r.pulse); put("source", r.source); put("timestamp", r.timestamp)
    }

    private fun deviceToJson(d: Device) = JSONObject().apply {
        put("id", d.id); put("name", d.name); put("model", d.model); put("apiKey", d.apiKey)
        put("assignedMemberIds", JSONArray(d.assignedMemberIds))
        put("familyCode", d.familyCode)
        if (d.lastSeen != null) put("lastSeen", d.lastSeen) else put("lastSeen", JSONObject.NULL)
        if (d.latest != null) {
            put("latest", JSONObject().apply {
                if (d.latest.weight != null) put("weight", d.latest.weight)
                if (d.latest.height != null) put("height", d.latest.height)
                if (d.latest.pulse != null) put("pulse", d.latest.pulse)
                if (d.latest.systolic != null) put("systolic", d.latest.systolic)
                if (d.latest.diastolic != null) put("diastolic", d.latest.diastolic)
                if (d.latest.spo2 != null) put("spo2", d.latest.spo2)
                put("at", d.latest.at)
            })
        } else put("latest", JSONObject.NULL)
    }

    private fun requestToJson(req: FamilyRequest) = JSONObject().apply {
        put("id", req.id); put("familyCode", req.familyCode)
        put("adminId", req.adminId); put("adminName", req.adminName)
        put("userId", req.userId); put("userName", req.userName); put("userEmail", req.userEmail)
        put("direction", req.direction); put("status", req.status); put("createdAt", req.createdAt)
    }

    @Synchronized
    private fun buildFullJson(): JSONObject {
        val root = JSONObject()
        root.put("members", JSONArray().apply { members.forEach { put(memberToJson(it)) } })
        root.put("accounts", JSONArray().apply { accounts.forEach { put(accountToJson(it)) } })
        root.put("measurements", JSONArray().apply { measurements.forEach { put(measurementToJson(it)) } })
        root.put("devices", JSONArray().apply { devices.forEach { put(deviceToJson(it)) } })
        root.put("requests", JSONArray().apply { familyRequests.forEach { put(requestToJson(it)) } })
        return root
    }

    @Synchronized
    private fun persistLocalOnly() {
        dbFile.writeText(buildFullJson().toString(2), Charsets.UTF_8)
    }

    @Synchronized
    fun resetToSeedData(pushToServer: Boolean = true) {
        accounts.forEach { gmail.clearAccountJobs(it.id) }
        members.clear(); members.addAll(SeedData.createMembers())
        accounts.clear(); accounts.addAll(SeedData.createAccounts())
        measurements.clear(); measurements.addAll(SeedData.createMeasurements())
        devices.clear(); devices.addAll(SeedData.createDevices())
        familyRequests.clear()
        persistLocalOnly()
        if (pushToServer) {
            val payload = buildFullJson().apply { put("replaceAll", true) }
            schedulePushPayload(payload)
        }
    }

    // ==================== ĐỒNG BỘ CLOUD INTERNET / SERVER ====================

    fun getServerHost(): String =
        prefs.getString("server_host", ServerSyncClient.DEFAULT_CLOUD_HOST) ?: ServerSyncClient.DEFAULT_CLOUD_HOST

    fun setServerHost(host: String) {
        prefs.edit().putString("server_host", host.trim()).apply()
        localServerVersion = 0L
        lastServerError = null
    }

    fun getLastServerSyncAt(): Long = lastServerSyncAt
    fun getLastServerError(): String? = lastServerError
    fun getLocalServerVersion(): Long = localServerVersion

    /** Đẩy 1 gói cập nhật lên Server ở luồng nền tuần tự để tránh xung đột mạng trên Main Thread. */
    private fun schedulePushPayload(payload: JSONObject) {
        val host = getServerHost().trim()
        if (host.isEmpty()) return
        syncExecutor.execute {
            val res = ServerSyncClient.pushState(host, payload)
            res.onSuccess { remote ->
                synchronized(this@LocalRepository) {
                    val ver = remote.optLong("version", localServerVersion)
                    localServerVersion = ver
                    lastServerSyncAt = System.currentTimeMillis()
                    lastServerError = null
                    applyJsonToMemory(remote)
                    persistLocalOnly()
                }
            }.onFailure { err ->
                lastServerError = err.message
            }
        }
    }

    /**
     * Đồng bộ kéo trạng thái mới nhất từ Server SQLite (chỉ được gọi từ Thread nền!).
     * Trả về `true` nếu dữ liệu thay đổi cần vẽ lại giao diện.
     */
    fun pullFromServerBlocking(seedIfEmpty: Boolean = true): Result<Boolean> {
        val host = getServerHost().trim()
        if (host.isEmpty()) return Result.success(false)
        val versionAtStart = localServerVersion
        val fetchRes = ServerSyncClient.fetchState(host)
        fetchRes.onFailure { err ->
            lastServerError = err.message
            return Result.failure(err)
        }
        val remote = fetchRes.getOrThrow()
        val remoteVer = remote.optLong("version", 0L)
        if (remoteVer == 0L && seedIfEmpty) {
            val seedPayload = synchronized(this) {
                buildFullJson().apply { put("seedIfEmpty", true) }
            }
            val pushRes = ServerSyncClient.pushState(host, seedPayload)
            pushRes.onFailure { err ->
                lastServerError = err.message
                return Result.failure(err)
            }
            val seeded = pushRes.getOrThrow()
            synchronized(this) {
                localServerVersion = seeded.optLong("version", 1L)
                lastServerSyncAt = System.currentTimeMillis()
                lastServerError = null
                applyJsonToMemory(seeded)
                persistLocalOnly()
            }
            return Result.success(true)
        }

        if (remoteVer != localServerVersion) {
            synchronized(this) {
                if (host != getServerHost().trim() ||
                    (versionAtStart != localServerVersion && remoteVer <= localServerVersion)
                ) return Result.success(false)
                localServerVersion = remoteVer
                lastServerSyncAt = System.currentTimeMillis()
                lastServerError = null
                applyJsonToMemory(remote)
                persistLocalOnly()
            }
            return Result.success(true)
        }
        lastServerSyncAt = System.currentTimeMillis()
        lastServerError = null
        return Result.success(false)
    }

    fun shutdown() {
        syncExecutor.shutdownNow()
    }

    // ==================== ĐĂNG NHẬP / ĐĂNG KÝ / PHIÊN ====================

    @Synchronized
    fun getCurrentAccount(): Account? {
        val id = prefs.getString("session_account_id", null) ?: return null
        val acc = accounts.find { it.id == id }
        return if (acc != null && acc.active) acc else null
    }

    @Synchronized
    fun signIn(email: String, password: String): Account {
        val mail = email.trim().lowercase(Locale.US)
        val found = accounts.find { it.email.lowercase(Locale.US) == mail && AccountPassword.matches(it.password, password) }
            ?: throw IllegalArgumentException("Email hoặc mật khẩu không đúng.")
        if (!found.active) {
            throw IllegalStateException("Tài khoản này đang bị khóa.")
        }
        prefs.edit().putString("session_account_id", found.id).apply()
        return found
    }

    private fun generateUniqueFamilyCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        while (true) {
            val suffix = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
            val candidate = "FAM-$suffix"
            if (accounts.none { it.familyCode.equals(candidate, true) }) return candidate
        }
    }

    /**
     * Đăng ký tài khoản mới (chọn vai trò ADMIN tạo gia đình riêng với mã `FAM-XXXX`, hoặc USER cá nhân).
     */
    @Synchronized
    fun register(
        name: String,
        email: String,
        password: String,
        role: Role = Role.USER,
        familyCode: String = "",
        recoveryCode: String = AccountPassword.newRecoveryCode()
    ): Account {
        val cleanName = name.trim()
        val mail = email.trim().lowercase(Locale.US)
        if (cleanName.isEmpty()) throw IllegalArgumentException("Vui lòng nhập họ và tên.")
        if (!mail.contains("@")) throw IllegalArgumentException("Email không hợp lệ.")
        requirePassword(password)
        if (accounts.any { it.email.lowercase(Locale.US) == mail }) {
            throw IllegalArgumentException("Email này đã được sử dụng.")
        }

        val memberId = System.currentTimeMillis()
        val famCode = if (role == Role.ADMIN) generateUniqueFamilyCode() else "IND-$memberId"
        val member = Member(
            id = memberId,
            name = cleanName,
            birth = "",
            gender = "Chưa cập nhật",
            height = 0.0,
            weight = 0.0,
            avatar = members.size % 4,
            familyCode = famCode
        )
        val account = Account(
            id = memberId.toString(),
            name = cleanName,
            email = mail,
            password = AccountPassword.create(password, recoveryCode),
            role = role,
            memberId = memberId,
            active = true,
            viewableMemberIds = emptyList(),
            familyCode = famCode
        )
        // Kiểm tra mã trước khi ghi tài khoản. Chỉ chuyển gia đình sau khi Admin duyệt.
        val request = familyCode.takeIf { role == Role.USER && it.isNotBlank() }
            ?.let { buildJoinRequest(account, it) }
        members.add(member)
        accounts.add(account)
        if (request != null) familyRequests.add(0, request)
        persistLocalOnly()
        prefs.edit().putString("session_account_id", account.id).apply()

        val delta = JSONObject().apply {
            put("members", JSONArray().put(memberToJson(member)))
            put("accounts", JSONArray().put(accountToJson(account)))
            if (request != null) put("requests", JSONArray().put(requestToJson(request)))
        }
        schedulePushPayload(delta)
        return account
    }

    fun signOut() {
        prefs.edit().remove("session_account_id").apply()
    }

    private fun requirePassword(password: String) {
        require(password.length >= 6 && password.isNotBlank()) { "Mật khẩu phải có ít nhất 6 ký tự." }
    }

    sealed class AccountEdit {
        class Email(val email: String, val password: String) : AccountEdit()
        class Password(val current: String, val replacement: String) : AccountEdit()
        class Reset(val email: String, val code: String, val replacement: String) : AccountEdit()
    }

    class AccountResult(val email: String, val newCode: String?)

    private fun clearResetOtp() {
        prefs.edit()
            .remove("reset_otp_email")
            .remove("reset_otp_hash")
            .remove("reset_otp_exp")
            .remove("reset_otp_tries")
            .apply()
    }

    internal fun saveResetOtp(email: String, otp: String, now: Long = System.currentTimeMillis()) {
        val normalized = email.trim().lowercase(Locale.US)
        prefs.edit()
            .putString("reset_otp_email", normalized)
            .putString("reset_otp_hash", GmailClient.hash("$normalized:$otp"))
            .putLong("reset_otp_exp", now + 10 * 60_000L)
            .putInt("reset_otp_tries", 0)
            .apply()
    }

    private fun verifyResetOtp(email: String, rawCode: String): Boolean {
        val clean = rawCode.trim()
        if (!Regex("^\\d{6}$").matches(clean)) return false
        val normalized = email.trim().lowercase(Locale.US)
        val savedEmail = prefs.getString("reset_otp_email", null) ?: return false
        val savedHash = prefs.getString("reset_otp_hash", null) ?: return false
        if (savedEmail != normalized || savedHash.isBlank()) return false
        val exp = prefs.getLong("reset_otp_exp", 0L)
        if (System.currentTimeMillis() > exp) {
            clearResetOtp()
            throw IllegalArgumentException("Mã xác nhận đã hết hạn (quá 10 phút). Hãy bấm Gửi lại mã về Gmail.")
        }
        val tries = prefs.getInt("reset_otp_tries", 0)
        if (tries >= 5) {
            clearResetOtp()
            throw IllegalArgumentException("Bạn đã nhập sai mã quá 5 lần. Hãy bấm Gửi lại mã mới về Gmail.")
        }
        val expectedHash = GmailClient.hash("$savedEmail:$clean")
        if (MessageDigest.isEqual(savedHash.toByteArray(), expectedHash.toByteArray())) {
            return true
        }
        prefs.edit().putInt("reset_otp_tries", tries + 1).apply()
        return false
    }

    /** Tạo mã OTP 6 số (hiệu lực 10 phút) và gửi tới Gmail của tài khoản yêu cầu đặt lại mật khẩu. */
    fun requestPasswordResetOtp(
        email: String,
        send: (String, String) -> Unit = { to, otp -> gmail.sendResetOtp(to, otp) },
        complete: (Result<String>) -> Unit
    ) {
        val session = getCurrentAccount()?.id
        val host = getServerHost().trim()
        syncExecutor.execute {
            complete(runCatching {
                val mail = email.trim().lowercase(Locale.US)
                require(GmailClient.validEmail(mail)) { "Vui lòng nhập email hợp lệ." }
                if (host.isNotEmpty()) {
                    pullFromServerBlocking(seedIfEmpty = false).getOrElse {
                        error("Không thể kiểm tra tài khoản trên máy chủ. Hãy thử lại khi có kết nối.")
                    }
                }
                val acc = synchronized(this) {
                    accounts.find {
                        it.email.equals(mail, true) && (session == null || it.id == session)
                    } ?: error("Không tìm thấy tài khoản nào với email này.")
                }
                require(acc.active) { "Tài khoản này đang bị khóa." }
                val otp = String.format(Locale.US, "%06d", random.nextInt(1_000_000))
                send(mail, otp)
                saveResetOtp(mail, otp)
                mail
            })
        }
    }

    /** Xếp sau các lần ghi đang chờ. Khi có máy chủ, chỉ báo thành công sau khi máy chủ xác nhận. */
    fun editAccount(edit: AccountEdit, complete: (Result<AccountResult>) -> Unit) {
        val session = getCurrentAccount()?.id
        val host = getServerHost().trim()
        syncExecutor.execute {
            complete(runCatching {
                if (host.isNotEmpty()) {
                    pullFromServerBlocking(seedIfEmpty = false).getOrElse {
                        error("Không thể kiểm tra tài khoản trên máy chủ. Hãy thử lại khi có kết nối.")
                    }
                }
                val before = synchronized(this) {
                    if (edit is AccountEdit.Reset) {
                        accounts.find { it.active && it.email.equals(edit.email.trim(), true) &&
                            (session == null || it.id == session) }
                            ?: error("Email hoặc mã xác nhận không đúng.")
                    } else {
                        getCurrentAccount()?.takeIf { it.id == session } ?: error("Hãy đăng nhập lại.")
                    }
                }
                val usedOtp = edit is AccountEdit.Reset && verifyResetOtp(before.email, edit.code)
                val recoverySecret = if (edit is AccountEdit.Email) null else AccountPassword.newRecoveryCode()
                val after = applyAccountEdit(before, edit, recoverySecret, otpVerified = usedOtp)
                val delta = synchronized(this) {
                    check(getCurrentAccount()?.id == session && host == getServerHost().trim() && before in accounts) {
                        "Tài khoản đã thay đổi. Hãy thử lại."
                    }
                    require(accounts.none { it.id != after.id && it.email.equals(after.email, true) }) {
                        "Email này đã được sử dụng."
                    }
                    JSONObject().apply {
                        put("expectedAccountVersion", localServerVersion)
                        put("accounts", JSONArray().put(accountToJson(after)))
                        if (before.email != after.email) {
                            put("requests", JSONArray().apply {
                                familyRequests.filter { it.userId == after.id }.forEach {
                                    put(requestToJson(it.copy(userEmail = after.email)))
                                }
                            })
                        }
                    }
                }
                val remote = if (host.isEmpty()) null else ServerSyncClient.pushState(host, delta).getOrElse {
                    error("Máy chủ chưa xác nhận thay đổi. Vui lòng kiểm tra kết nối rồi thử lại.")
                }
                synchronized(this) {
                    check(host == getServerHost().trim()) { "Cấu hình đồng bộ đã thay đổi." }
                    if (remote == null) {
                        val index = accounts.indexOf(before)
                        check(index >= 0) { "Tài khoản đã thay đổi. Hãy thử lại." }
                        accounts[index] = after
                        if (after.email != before.email) {
                            familyRequests.replaceAll { if (it.userId == after.id) it.copy(userEmail = after.email) else it }
                        }
                    } else {
                        val version = remote.getLong("version")
                        if (version >= localServerVersion) {
                            applyJsonToMemory(remote)
                            localServerVersion = version
                            lastServerSyncAt = System.currentTimeMillis()
                            lastServerError = null
                        }
                        check(accounts.any { it.id == after.id && it.email == after.email && it.password == after.password }) {
                            "Máy chủ chưa ghi nhận thay đổi. Hãy thử lại."
                        }
                    }
                    persistLocalOnly()
                    if (usedOtp) clearResetOtp()
                    if (edit is AccountEdit.Email) {
                        gmail.clearAccountJobs(before.id)
                        val remembered = getSavedCredentials().any { it.email.equals(before.email, true) }
                        removeSavedCredential(before.email)
                        removeSavedCredential(after.email)
                        if (remembered) saveCredential(after, edit.password)
                    } else {
                        removeSavedCredential(before.email)
                    }
                    if (edit is AccountEdit.Reset && getCurrentAccount()?.id == after.id) signOut()
                }
                AccountResult(after.email, null)
            })
        }
    }

    private fun applyAccountEdit(
        account: Account,
        edit: AccountEdit,
        code: String?,
        otpVerified: Boolean = false
    ): Account {
        fun verify(input: String) {
            require(AccountPassword.matches(account.password, input)) { "Mật khẩu hiện tại không đúng." }
        }
        fun changePassword(replacement: String): Account {
            requirePassword(replacement)
            return account.copy(password = AccountPassword.create(replacement, checkNotNull(code)))
        }
        return when (edit) {
            is AccountEdit.Email -> {
                val mail = edit.email.trim().lowercase(Locale.US)
                require(android.util.Patterns.EMAIL_ADDRESS.matcher(mail).matches()) { "Email mới không hợp lệ." }
                require(!mail.equals(account.email, true)) { "Hãy nhập email khác email hiện tại." }
                verify(edit.password)
                account.copy(email = mail)
            }
            is AccountEdit.Password -> {
                verify(edit.current)
                require(edit.current != edit.replacement) { "Mật khẩu mới phải khác mật khẩu hiện tại." }
                changePassword(edit.replacement)
            }
            is AccountEdit.Reset -> {
                require(otpVerified) {
                    "Email hoặc mã xác nhận không đúng."
                }
                require(!AccountPassword.matches(account.password, edit.replacement)) {
                    "Mật khẩu mới phải khác mật khẩu cũ."
                }
                changePassword(edit.replacement)
            }
        }
    }

    // ==================== GHI NHỚ TÀI KHOẢN & MẬT KHẨU ĐÃ ĐĂNG NHẬP ====================

    fun isRememberCredentialsEnabled(): Boolean =
        prefs.getBoolean("remember_credentials_enabled", true)

    fun setRememberCredentialsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("remember_credentials_enabled", enabled).apply()
    }

    @Synchronized
    fun getSavedCredentials(): List<SavedCredential> {
        return try {
            val encrypted = prefs.getString("remembered_credentials_v1", null)
            val raw = encrypted?.let(RememberedLogins::decrypt)
                ?: prefs.getString("remembered_credentials_json", null) ?: return emptyList()
            val arr = JSONArray(raw)
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val email = o.optString("email", "").trim()
                    val password = o.optString("password", "")
                    if (email.isNotEmpty() && password.isNotEmpty()) {
                        add(
                            SavedCredential(
                                name = o.optString("name", email),
                                email = email,
                                password = password,
                                role = Role.fromString(o.optString("role", "user"))
                            )
                        )
                    }
                }
            }
            if (encrypted == null) persistSavedCredentials(items)
            items
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveCredential(account: Account, rawPassword: String) {
        val mail = account.email.trim()
        if (mail.isEmpty() || rawPassword.isEmpty()) return
        val updated = buildList {
            add(SavedCredential(account.name, mail, rawPassword, account.role))
            for (item in getSavedCredentials()) {
                if (!item.email.equals(mail, ignoreCase = true)) {
                    add(item)
                }
            }
        }.take(8)
        persistSavedCredentials(updated)
    }

    @Synchronized
    fun removeSavedCredential(email: String) {
        val updated = getSavedCredentials().filterNot { it.email.equals(email.trim(), ignoreCase = true) }
        persistSavedCredentials(updated)
    }

    private fun persistSavedCredentials(items: List<SavedCredential>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(JSONObject().apply {
                put("name", item.name)
                put("email", item.email)
                put("password", item.password)
                put("role", item.role.wireValue)
            })
        }
        val encrypted = if (items.isEmpty()) null else runCatching {
            RememberedLogins.encrypt(arr.toString())
        }.getOrNull()
        prefs.edit().remove("remembered_credentials_json")
            .putString("remembered_credentials_v1", encrypted).apply()
    }

    // ==================== GIA ĐÌNH 2 CHIỀU (MỜI EMAIL & XIN VÀO BẰNG MÃ FAM) ====================

    /** Chiều 1: Admin nhập Email của User để gửi lời mời (User xác nhận mới vào). */
    @Synchronized
    fun sendInviteByEmail(actor: Account, targetEmail: String): FamilyRequest {
        val admin = requireAdmin(actor)
        val mail = targetEmail.trim().lowercase(Locale.US)
        if (mail.isEmpty() || !mail.contains("@")) {
            throw IllegalArgumentException("Vui lòng nhập Email hợp lệ của User.")
        }
        val targetUser = accounts.find { it.email.lowercase(Locale.US) == mail }
            ?: throw IllegalArgumentException("Không tìm thấy tài khoản nào có email \"$mail\" trên hệ thống.")
        if (targetUser.role == Role.ADMIN) {
            throw IllegalStateException("Tài khoản này là Admin, không thể mời làm thành viên phụ thuộc.")
        }
        if (targetUser.familyCode.equals(admin.familyCode, true)) {
            throw IllegalStateException("${targetUser.name} đã ở trong gia đình ${admin.familyCode} rồi.")
        }
        val dup = familyRequests.any {
            it.familyCode == admin.familyCode && it.userId == targetUser.id && it.status == "PENDING"
        }
        if (dup) {
            throw IllegalStateException("Đã có lời mời hoặc yêu cầu đang chờ xác nhận với ${targetUser.name}.")
        }
        val req = FamilyRequest(
            id = System.currentTimeMillis(),
            familyCode = admin.familyCode,
            adminId = admin.id,
            adminName = admin.name,
            userId = targetUser.id,
            userName = targetUser.name,
            userEmail = targetUser.email,
            direction = "ADMIN_INVITE",
            status = "PENDING",
            createdAt = System.currentTimeMillis()
        )
        familyRequests.add(0, req)
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("requests", JSONArray().put(requestToJson(req))) })
        return req
    }

    /** Chiều 2: User nhập Mã gia đình (FAM-XXXX) để gửi yêu cầu (Admin duyệt mới vào). */
    @Synchronized
    fun sendJoinRequestByCode(actor: Account, rawCode: String): FamilyRequest {
        val req = buildJoinRequest(requireActiveActor(actor), rawCode)
        familyRequests.add(0, req)
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("requests", JSONArray().put(requestToJson(req))) })
        return req
    }

    private fun buildJoinRequest(user: Account, rawCode: String): FamilyRequest {
        if (user.role == Role.ADMIN) {
            throw IllegalStateException("Tài khoản Admin đã có gia đình riêng (${user.familyCode}).")
        }
        val code = rawCode.trim().uppercase(Locale.US)
        if (!code.startsWith("FAM-")) {
            throw IllegalArgumentException("Mã gia đình không hợp lệ (ví dụ: FAM-2026).")
        }
        if (user.familyCode.equals(code, true)) {
            throw IllegalStateException("Bạn đang ở trong gia đình $code rồi.")
        }
        val targetAdmin = accounts.find { it.role == Role.ADMIN && it.familyCode.equals(code, true) && it.active }
            ?: throw IllegalArgumentException("Không tìm thấy gia đình có mã \"$code\".")
        val dup = familyRequests.any {
            it.familyCode == targetAdmin.familyCode && it.userId == user.id && it.status == "PENDING"
        }
        if (dup) {
            throw IllegalStateException("Bạn đã gửi yêu cầu tới $code rồi, vui lòng chờ Admin duyệt.")
        }
        return FamilyRequest(
            id = System.currentTimeMillis(),
            familyCode = targetAdmin.familyCode,
            adminId = targetAdmin.id,
            adminName = targetAdmin.name,
            userId = user.id,
            userName = user.name,
            userEmail = user.email,
            direction = "USER_JOIN",
            status = "PENDING",
            createdAt = System.currentTimeMillis()
        )
    }

    /** Xác nhận hoặc từ chối lời mời / yêu cầu gia nhập (đúng vai trò người nhận). */
    @Synchronized
    fun respondToFamilyRequest(actor: Account, requestId: Long, accept: Boolean) {
        val fresh = requireActiveActor(actor)
        val idx = familyRequests.indexOfFirst { it.id == requestId }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy lời mời/yêu cầu.")
        val req = familyRequests[idx]
        if (req.status != "PENDING") {
            throw IllegalStateException("Yêu cầu này đã được xử lý trước đó.")
        }
        if (req.direction == "ADMIN_INVITE" && fresh.id != req.userId) {
            throw SecurityException("Chỉ ${req.userName} mới có quyền xác nhận lời mời này.")
        }
        if (req.direction == "USER_JOIN" && !(fresh.role == Role.ADMIN && fresh.familyCode == req.familyCode)) {
            throw SecurityException("Chỉ Admin của gia đình ${req.familyCode} mới có quyền duyệt yêu cầu này.")
        }

        val updatedReq = req.copy(status = if (accept) "ACCEPTED" else "REJECTED")
        familyRequests[idx] = updatedReq

        val delta = JSONObject().apply {
            put("requests", JSONArray().put(requestToJson(updatedReq)))
        }

        if (accept) {
            val uIdx = accounts.indexOfFirst { it.id == req.userId }
            if (uIdx >= 0) {
                val updatedUser = accounts[uIdx].copy(familyCode = req.familyCode)
                accounts[uIdx] = updatedUser
                delta.put("accounts", JSONArray().put(accountToJson(updatedUser)))

                val mIdx = members.indexOfFirst { it.id == updatedUser.memberId }
                if (mIdx >= 0) {
                    val updatedMem = members[mIdx].copy(familyCode = req.familyCode)
                    members[mIdx] = updatedMem
                    delta.put("members", JSONArray().put(memberToJson(updatedMem)))
                }
            }
        }
        persistLocalOnly()
        schedulePushPayload(delta)
    }

    /** Thành viên tự rời khỏi gia đình hiện tại; giữ nguyên toàn bộ hồ sơ, lượt đo và biểu đồ cá nhân. */
    @Synchronized
    fun leaveFamily(actor: Account) {
        val fresh = requireActiveActor(actor)
        if (fresh.role == Role.ADMIN) {
            throw IllegalStateException("Tài khoản Quản trị viên (Admin) không thể tự rời gia đình.")
        }
        if (!fresh.familyCode.startsWith("FAM-", ignoreCase = true)) {
            throw IllegalStateException("Bạn hiện chưa tham gia gia đình nào.")
        }
        detachAccountFromFamily(fresh)
    }

    /** Admin cho một thành viên rời khỏi gia đình; hồ sơ & lịch sử đo cá nhân của người đó vẫn giữ lại. */
    @Synchronized
    fun removeMemberFromFamily(actor: Account, targetAccountId: String) {
        val admin = requireAdmin(actor)
        val target = accounts.find { it.id == targetAccountId }
            ?: throw IllegalArgumentException("Không tìm thấy tài khoản.")
        if (target.id == admin.id) {
            throw IllegalStateException("Không thể tự xóa chính tài khoản Admin đang đăng nhập.")
        }
        if (target.familyCode != admin.familyCode) {
            throw SecurityException("Tài khoản này không thuộc gia đình ${admin.familyCode}.")
        }
        detachAccountFromFamily(target)
    }

    private fun detachAccountFromFamily(target: Account) {
        val oldFam = target.familyCode
        val personalCode = "IND-${target.memberId}"
        val delta = JSONObject()

        val uIdx = accounts.indexOfFirst { it.id == target.id }
        if (uIdx >= 0) {
            val updatedUser = accounts[uIdx].copy(
                familyCode = personalCode,
                viewableMemberIds = emptyList(),
                role = Role.USER
            )
            accounts[uIdx] = updatedUser
            delta.put("accounts", JSONArray().put(accountToJson(updatedUser)))
        }

        val mIdx = members.indexOfFirst { it.id == target.memberId }
        if (mIdx >= 0) {
            val updatedMem = members[mIdx].copy(familyCode = personalCode)
            members[mIdx] = updatedMem
            delta.put("members", JSONArray().put(memberToJson(updatedMem)))
        }

        val updatedReqs = JSONArray()
        for (i in familyRequests.indices) {
            val r = familyRequests[i]
            if (r.userId == target.id && r.familyCode == oldFam && r.status == "PENDING") {
                val cancelled = r.copy(status = "REJECTED")
                familyRequests[i] = cancelled
                updatedReqs.put(requestToJson(cancelled))
            }
        }
        if (updatedReqs.length() > 0) delta.put("requests", updatedReqs)

        persistLocalOnly()
        schedulePushPayload(delta)
    }

    @Synchronized
    fun getPendingRequestsFor(actor: Account): List<FamilyRequest> {
        val fresh = accounts.find { it.id == actor.id } ?: return emptyList()
        return if (fresh.role == Role.ADMIN) {
            familyRequests.filter { it.familyCode == fresh.familyCode && it.status == "PENDING" }
        } else {
            familyRequests.filter { it.userId == fresh.id && it.status == "PENDING" }
        }
    }

    // ==================== KIỂM TRA PHÂN QUYỀN (RBAC) ====================

    private fun requireActiveActor(actor: Account): Account {
        val fresh = accounts.find { it.id == actor.id }
            ?: throw SecurityException("Phiên đăng nhập không tồn tại.")
        if (!fresh.active) throw SecurityException("Tài khoản đã bị khóa.")
        return fresh
    }

    private fun requireAdmin(actor: Account): Account {
        val fresh = requireActiveActor(actor)
        if (fresh.role != Role.ADMIN) {
            throw SecurityException("Bạn không có quyền Admin để thực hiện thao tác này.")
        }
        return fresh
    }

    // ==================== THÀNH VIÊN & SỐ ĐO ====================

    @Synchronized
    fun getVisibleMembers(actor: Account): List<Member> {
        val fresh = requireActiveActor(actor)
        if (fresh.role == Role.ADMIN || fresh.familyCode.startsWith("FAM-", ignoreCase = true)) {
            return members.filter { it.familyCode == fresh.familyCode }
                .ifEmpty { members.filter { it.id == fresh.memberId } }
        }
        return members.filter { it.id == fresh.memberId }
    }

    @Synchronized
    fun saveMember(actor: Account, member: Member) {
        val fresh = requireActiveActor(actor)
        if (fresh.role != Role.ADMIN && member.id != fresh.memberId) {
            throw SecurityException("Bạn chỉ được sửa hồ sơ cá nhân của mình.")
        }
        val fixedMember = member.copy(familyCode = fresh.familyCode)
        val idx = members.indexOfFirst { it.id == fixedMember.id }
        val changedAccs = JSONArray()
        if (idx >= 0) {
            members[idx] = fixedMember
            for (i in accounts.indices) {
                if (accounts[i].memberId == fixedMember.id && !SeedData.DEMO_EMAILS.contains(accounts[i].email)) {
                    accounts[i] = accounts[i].copy(name = fixedMember.name)
                    changedAccs.put(accountToJson(accounts[i]))
                }
            }
        } else {
            requireAdmin(fresh)
            members.add(fixedMember)
        }
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply {
            put("members", JSONArray().put(memberToJson(fixedMember)))
            if (changedAccs.length() > 0) put("accounts", changedAccs)
        })
    }

    @Synchronized
    fun deleteMember(actor: Account, memberId: Long) {
        val admin = requireAdmin(actor)
        val linked = accounts.filter { it.memberId == memberId }
        val locked = linked.find { it.id == admin.id || SeedData.DEMO_EMAILS.contains(it.email) }
        if (locked != null) {
            throw IllegalStateException("Không thể xóa: hồ sơ đang liên kết với tài khoản ${locked.email}.")
        }
        val famMembers = members.filter { it.familyCode == admin.familyCode }
        if (famMembers.size <= 1) {
            throw IllegalStateException("Phải giữ lại ít nhất 1 hồ sơ trong gia đình.")
        }
        members.removeAll { it.id == memberId }
        measurements.removeAll { it.memberId == memberId }
        accounts.removeAll { it.memberId == memberId }

        val updatedAccs = JSONArray()
        for (i in accounts.indices) {
            val a = accounts[i]
            if (a.viewableMemberIds.contains(memberId)) {
                accounts[i] = a.copy(viewableMemberIds = a.viewableMemberIds.filter { it != memberId })
                updatedAccs.put(accountToJson(accounts[i]))
            }
        }
        val updatedDevs = JSONArray()
        for (i in devices.indices) {
            val d = devices[i]
            if (d.assignedMemberIds.contains(memberId)) {
                devices[i] = d.copy(assignedMemberIds = d.assignedMemberIds.filter { it != memberId })
                updatedDevs.put(deviceToJson(devices[i]))
            }
        }
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply {
            put("deletedMemberIds", JSONArray().put(memberId))
            if (updatedAccs.length() > 0) put("accounts", updatedAccs)
            if (updatedDevs.length() > 0) put("devices", updatedDevs)
        })
    }

    @Synchronized
    fun getVisibleMeasurements(actor: Account): List<Measurement> {
        val allowedMemberIds = getVisibleMembers(actor).map { it.id }.toSet()
        return measurements.filter { allowedMemberIds.contains(it.memberId) }.sortedByDescending { it.timestamp }
    }

    @Synchronized
    fun deleteMeasurement(actor: Account, measurementId: Long) {
        val fresh = requireActiveActor(actor)
        val rec = measurements.find { it.id == measurementId }
            ?: throw IllegalArgumentException("Không tìm thấy lượt đo.")
        if (fresh.role != Role.ADMIN && rec.memberId != fresh.memberId) {
            throw SecurityException("Bạn chỉ được xóa lượt đo của chính mình.")
        }
        measurements.removeAll { it.id == measurementId }
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply {
            put("deletedMeasurementIds", JSONArray().put(measurementId))
        })
    }

    @Synchronized
    fun addMeasurement(actor: Account, record: Measurement) {
        val fresh = requireActiveActor(actor)
        if (fresh.role != Role.ADMIN && record.memberId != fresh.memberId) {
            throw SecurityException("Bạn chỉ được ghi chỉ số cho chính mình.")
        }
        if (record.systolic <= record.diastolic) {
            throw IllegalArgumentException("Huyết áp tâm thu phải lớn hơn tâm trương.")
        }
        measurements.add(0, record)
        val delta = JSONObject().apply {
            put("measurements", JSONArray().put(measurementToJson(record)))
        }
        val mIdx = members.indexOfFirst { it.id == record.memberId }
        if (mIdx >= 0) {
            members[mIdx] = members[mIdx].copy(weight = record.weight)
            delta.put("members", JSONArray().put(memberToJson(members[mIdx])))
        }
        pruneExpiredData()
        persistLocalOnly()
        schedulePushPayload(delta)
        notifyNewAlerts(fresh, sequenceOf(record))
    }

    // ==================== QUẢN LÝ TÀI KHOẢN & CẤP QUYỀN GIA ĐÌNH ====================

    @Synchronized
    fun getVisibleAccounts(actor: Account): List<Account> {
        val fresh = requireActiveActor(actor)
        return if (fresh.role == Role.ADMIN) {
            accounts.filter { it.familyCode == fresh.familyCode }
        } else {
            listOf(fresh)
        }
    }

    @Synchronized
    fun createUserAccountByAdmin(
        actor: Account,
        name: String,
        email: String,
        password: String,
        role: Role = Role.USER
    ): Account {
        val admin = requireAdmin(actor)
        val cleanName = name.trim()
        val mail = email.trim().lowercase(Locale.US)
        if (cleanName.isEmpty()) throw IllegalArgumentException("Vui lòng nhập họ và tên.")
        if (!GmailClient.validEmail(mail)) throw IllegalArgumentException("Email không hợp lệ.")
        requirePassword(password)
        if (accounts.any { it.email.equals(mail, true) }) {
            throw IllegalArgumentException("Email này đã được sử dụng.")
        }

        var nextId = System.currentTimeMillis()
        while (members.any { it.id == nextId } || accounts.any { it.id == nextId.toString() }) {
            nextId++
        }
        val member = Member(
            id = nextId,
            name = cleanName,
            birth = "",
            gender = "Chưa cập nhật",
            height = 0.0,
            weight = 0.0,
            avatar = members.size % 4,
            familyCode = admin.familyCode
        )
        val account = Account(
            id = nextId.toString(),
            name = cleanName,
            email = mail,
            password = AccountPassword.create(password, AccountPassword.newRecoveryCode()),
            role = role,
            memberId = nextId,
            active = true,
            viewableMemberIds = listOf(nextId),
            familyCode = admin.familyCode
        )
        members.add(member)
        accounts.add(account)
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply {
            put("members", JSONArray().put(memberToJson(member)))
            put("accounts", JSONArray().put(accountToJson(account)))
        })
        return account
    }

    @Synchronized
    fun adminEditUserAccount(
        actor: Account,
        targetId: String,
        newName: String,
        newEmail: String,
        newPassword: String?
    ) {
        val admin = requireAdmin(actor)
        if (targetId == admin.id) {
            throw IllegalStateException("Để sửa tài khoản của chính bạn, hãy dùng mục Cá nhân → Quản lý tài khoản.")
        }
        val idx = accounts.indexOfFirst { it.id == targetId && it.familyCode == admin.familyCode }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy tài khoản trong gia đình.")

        val old = accounts[idx]
        val cleanName = newName.trim()
        val mail = newEmail.trim().lowercase(Locale.US)
        if (cleanName.isEmpty()) throw IllegalArgumentException("Họ và tên không được để trống.")
        if (!GmailClient.validEmail(mail)) throw IllegalArgumentException("Email không hợp lệ.")
        if (accounts.any { it.id != targetId && it.email.equals(mail, true) }) {
            throw IllegalArgumentException("Email này đã được sử dụng bởi tài khoản khác.")
        }

        val cleanPass = newPassword?.trim().orEmpty()
        val updatedPassword = if (cleanPass.isNotEmpty()) {
            requirePassword(cleanPass)
            AccountPassword.create(cleanPass, AccountPassword.newRecoveryCode())
        } else {
            old.password
        }

        val updatedAcc = old.copy(name = cleanName, email = mail, password = updatedPassword)
        accounts[idx] = updatedAcc

        val delta = JSONObject().apply {
            put("accounts", JSONArray().put(accountToJson(updatedAcc)))
        }

        val mIdx = members.indexOfFirst { it.id == old.memberId }
        if (mIdx >= 0 && members[mIdx].name != cleanName) {
            val updatedMember = members[mIdx].copy(name = cleanName)
            members[mIdx] = updatedMember
            delta.put("members", JSONArray().put(memberToJson(updatedMember)))
        }

        if (!old.email.equals(mail, true)) {
            gmail.clearAccountJobs(old.id)
            removeSavedCredential(old.email)
            removeSavedCredential(mail)
            val updatedReqs = JSONArray()
            for (i in familyRequests.indices) {
                val r = familyRequests[i]
                if (r.userId == old.id) {
                    val nextReq = r.copy(userEmail = mail, userName = cleanName)
                    familyRequests[i] = nextReq
                    updatedReqs.put(requestToJson(nextReq))
                }
            }
            if (updatedReqs.length() > 0) delta.put("requests", updatedReqs)
        } else if (cleanPass.isNotEmpty()) {
            removeSavedCredential(old.email)
        }

        persistLocalOnly()
        schedulePushPayload(delta)
    }

    @Synchronized
    fun deleteUserAccountByAdmin(actor: Account, targetId: String) {
        val admin = requireAdmin(actor)
        if (targetId == admin.id) {
            throw IllegalStateException("Không thể tự xóa tài khoản Admin đang đăng nhập.")
        }
        val target = accounts.find { it.id == targetId && it.familyCode == admin.familyCode }
            ?: throw IllegalArgumentException("Không tìm thấy tài khoản trong gia đình.")

        val deletedReqIds = familyRequests.filter { it.userId == target.id }.map { it.id }
        accounts.removeAll { it.id == target.id }
        members.removeAll { it.id == target.memberId }
        measurements.removeAll { it.memberId == target.memberId }
        familyRequests.removeAll { it.userId == target.id }

        val updatedAccs = JSONArray()
        for (i in accounts.indices) {
            val a = accounts[i]
            if (a.viewableMemberIds.contains(target.memberId)) {
                accounts[i] = a.copy(viewableMemberIds = a.viewableMemberIds.filter { it != target.memberId })
                updatedAccs.put(accountToJson(accounts[i]))
            }
        }
        val updatedDevs = JSONArray()
        for (i in devices.indices) {
            val d = devices[i]
            if (d.assignedMemberIds.contains(target.memberId)) {
                devices[i] = d.copy(assignedMemberIds = d.assignedMemberIds.filter { it != target.memberId })
                updatedDevs.put(deviceToJson(devices[i]))
            }
        }

        gmail.clearAccountJobs(target.id)
        removeSavedCredential(target.email)
        persistLocalOnly()

        schedulePushPayload(JSONObject().apply {
            put("deletedAccountIds", JSONArray().put(target.id))
            put("deletedMemberIds", JSONArray().put(target.memberId))
            if (deletedReqIds.isNotEmpty()) put("deletedRequestIds", JSONArray(deletedReqIds))
            if (updatedAccs.length() > 0) put("accounts", updatedAccs)
            if (updatedDevs.length() > 0) put("devices", updatedDevs)
        })
    }

    @Synchronized
    fun updateAccount(actor: Account, targetId: String, newRole: Role? = null, active: Boolean? = null) {
        val admin = requireAdmin(actor)
        if (targetId == admin.id) {
            throw IllegalStateException("Không thể tự đổi vai trò hoặc tự khóa tài khoản đang đăng nhập.")
        }
        val idx = accounts.indexOfFirst { it.id == targetId && it.familyCode == admin.familyCode }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy tài khoản trong gia đình.")
        val old = accounts[idx]
        accounts[idx] = old.copy(
            role = newRole ?: old.role,
            active = active ?: old.active
        )
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply {
            put("accounts", JSONArray().put(accountToJson(accounts[idx])))
        })
    }

    @Synchronized
    fun toggleAccountMemberViewPermission(actor: Account, targetAccountId: String, memberId: Long): Boolean {
        val admin = requireAdmin(actor)
        val idx = accounts.indexOfFirst { it.id == targetAccountId && it.familyCode == admin.familyCode }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy tài khoản trong gia đình.")
        val target = accounts[idx]
        if (target.memberId == memberId) {
            throw IllegalStateException("Tài khoản luôn được quyền xem hồ sơ của chính mình.")
        }
        val granted = target.viewableMemberIds.contains(memberId)
        val nextList = if (granted) {
            target.viewableMemberIds.filter { it != memberId }
        } else {
            (target.viewableMemberIds + memberId).distinct()
        }
        accounts[idx] = target.copy(viewableMemberIds = nextList)
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply {
            put("accounts", JSONArray().put(accountToJson(accounts[idx])))
        })
        return !granted
    }

    // ==================== THIẾT BỊ IOT & ESP32 (DÙNG RIÊNG / DÙNG CHUNG) ====================

    @Synchronized
    fun getVisibleDevices(actor: Account): List<Device> {
        val fresh = requireActiveActor(actor)
        return if (fresh.canConnectEsp32) devices.filter { it.familyCode == fresh.familyCode } else emptyList()
    }

    @Synchronized
    fun createDevice(actor: Account, name: String, model: String): Device {
        val admin = requireAdmin(actor)
        val cleanName = name.trim()
        if (cleanName.isEmpty()) throw IllegalArgumentException("Vui lòng nhập tên thiết bị.")
        val cleanModel = model.trim().ifEmpty { "ESP32 + Serial Monitor / MAX30102" }
        val slug = cleanName.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "esp32" }
        val id = "$slug-${randomHex(2)}"
        val apiKey = "fhk_${randomHex(20)}"
        val dev = Device(
            id = id,
            name = cleanName,
            model = cleanModel,
            apiKey = apiKey,
            assignedMemberIds = listOf(admin.memberId),
            lastSeen = null,
            latest = null,
            familyCode = admin.familyCode
        )
        devices.add(dev)
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("devices", JSONArray().put(deviceToJson(dev))) })
        return dev
    }

    @Synchronized
    fun rotateDeviceKey(actor: Account, deviceId: String): Device {
        requireAdmin(actor)
        val idx = devices.indexOfFirst { it.id == deviceId }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy thiết bị.")
        val updated = devices[idx].copy(apiKey = "fhk_${randomHex(20)}")
        devices[idx] = updated
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("devices", JSONArray().put(deviceToJson(updated))) })
        return updated
    }

    @Synchronized
    fun toggleDeviceMemberAssignment(actor: Account, deviceId: String, memberId: Long): Boolean {
        requireAdmin(actor)
        val idx = devices.indexOfFirst { it.id == deviceId }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy thiết bị.")
        val d = devices[idx]
        val assigned = d.assignedMemberIds.contains(memberId)
        val nextList = if (assigned) {
            d.assignedMemberIds.filter { it != memberId }
        } else {
            d.assignedMemberIds + memberId
        }
        devices[idx] = d.copy(assignedMemberIds = nextList)
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("devices", JSONArray().put(deviceToJson(devices[idx]))) })
        return !assigned
    }

    @Synchronized
    fun deleteDevice(actor: Account, deviceId: String) {
        requireAdmin(actor)
        devices.removeAll { it.id == deviceId }
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("deletedDeviceIds", JSONArray().put(deviceId)) })
    }

    @Synchronized
    fun sendTestReading(actor: Account, deviceId: String) {
        requireAdmin(actor)
        val idx = devices.indexOfFirst { it.id == deviceId }
        if (idx < 0) throw IllegalArgumentException("Không tìm thấy thiết bị.")
        val d = devices[idx]
        val owner = members.find { it.id == d.assignedMemberIds.firstOrNull() }
        val now = System.currentTimeMillis()
        val baseWeight = owner?.weight ?: 60.0
        val w = (((baseWeight + (Math.random() - 0.5) * 1.2) * 10.0).roundToInt()) / 10.0
        val p = (74 + (Math.random() - 0.5) * 14).roundToInt()
        val spo2 = (98 + (Math.random() - 0.5) * 2).roundToInt()
        devices[idx] = d.copy(
            lastSeen = now,
            latest = LatestReading(weight = w, pulse = p, systolic = 120, diastolic = 80, spo2 = spo2, at = now)
        )
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("devices", JSONArray().put(deviceToJson(devices[idx]))) })
    }

    /** Đồng bộ tín hiệu của trạm đo. Lượt đo chỉ được lưu từ biểu mẫu có cân nặng nhập tay. */
    @Synchronized
    fun receiveEsp32Reading(actor: Account, status: Esp32DirectStatus, now: Long): Device? {
        val fresh = getCurrentAccount() ?: return null
        if (fresh.id != actor.id || fresh.familyCode != actor.familyCode || !fresh.canConnectEsp32) return null
        val id = status.deviceId ?: return null
        val device = devices.matchEsp32(id, fresh.familyCode) ?: run {
            // Gia đình mới chưa có trạm. Gắn kết nối đầu tiên của Admin vào đúng gia đình,
            // kể cả khi nhiều mạch dùng cùng ID mặc định của firmware.
            if (fresh.role != Role.ADMIN || devices.any { it.familyCode == fresh.familyCode }) return null
            Device(
                id = "${fresh.familyCode}-$id",
                name = status.deviceName ?: "ESP32",
                model = "ESP32",
                apiKey = "fhk_${randomHex(20)}",
                assignedMemberIds = listOf(fresh.memberId),
                familyCode = fresh.familyCode
            )
        }
        val updated = device.copy(
            lastSeen = now,
            latest = LatestReading(
                height = status.height?.takeIf { it in 50.0..250.0 } ?: device.latest?.height,
                pulse = status.pulse ?: device.latest?.pulse,
                systolic = status.systolic ?: device.latest?.systolic,
                diastolic = status.diastolic ?: device.latest?.diastolic,
                spo2 = status.spo2 ?: device.latest?.spo2,
                at = now
            )
        )
        saveDeviceStatus(updated)
        return updated
    }

    @Synchronized
    fun disconnectEsp32(deviceId: String, lastSyncAt: Long) {
        val actor = getCurrentAccount() ?: return
        // Không xóa tín hiệu mới hơn do điện thoại khác trong gia đình gửi lên.
        val device = devices.find {
            it.id == deviceId && it.familyCode == actor.familyCode && it.lastSeen == lastSyncAt
        } ?: return
        saveDeviceStatus(device.copy(lastSeen = null))
    }

    private fun saveDeviceStatus(device: Device) {
        val index = devices.indexOfFirst { it.id == device.id }
        if (index < 0) devices.add(device) else devices[index] = device
        persistLocalOnly()
        schedulePushPayload(JSONObject().apply { put("devices", JSONArray().put(deviceToJson(device))) })
    }

    // ==================== XUẤT DỮ LIỆU CSV ====================

    @Synchronized
    fun exportCsv(actor: Account): String {
        val visibleMembers = getVisibleMembers(actor).associateBy { it.id }
        val rows = getVisibleMeasurements(actor)
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder("\uFEFFThành viên,Thời gian đo,Cân nặng (kg),Tâm thu (mmHg),Tâm trương (mmHg),Nhịp tim (bpm),Nguồn\n")
        for (r in rows) {
            val name = visibleMembers[r.memberId]?.name ?: "Thành viên #${r.memberId}"
            sb.append("\"$name\",${sdf.format(Date(r.timestamp))},${r.weight},${r.systolic},${r.diastolic},${r.pulse},${r.source}\n")
        }
        return sb.toString()
    }

    // ==================== TÙY CHỌN & CẤU HÌNH ESP32 ====================

    fun getEsp32Host(familyCode: String): String {
        val legacy = prefs.getString("esp32_host", null)
        if (legacy != null) {
            prefs.edit().remove("esp32_host").putString("esp32_host_$familyCode", legacy).apply()
        }
        return prefs.getString("esp32_host_$familyCode", "") ?: ""
    }

    fun setEsp32Host(familyCode: String, host: String) {
        prefs.edit().putString("esp32_host_$familyCode", host.trim()).apply()
    }

    fun isNotificationsEnabled(): Boolean = prefs.getBoolean("notifications_enabled", true)
    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("notifications_enabled", enabled).apply()
    }

    fun isDarkMode(): Boolean = prefs.getBoolean("dark_mode_enabled", false)
    fun setDarkMode(enabled: Boolean) {
        prefs.edit().putBoolean("dark_mode_enabled", enabled).apply()
    }

    // ==================== ẢNH ĐẠI DIỆN HỒ SƠ (TỪ THƯ VIỆN ĐIỆN THOẠI) ====================

    /** Đọc ảnh từ thư viện, cắt vuông 160x160 px và nén JPEG Base64 để lưu kèm hồ sơ. */
    fun encodeAvatarFromUri(uri: Uri): String? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            val targetSample = 320
            while (bounds.outWidth / sampleSize > targetSample && bounds.outHeight / sampleSize > targetSample) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val side = minOf(decoded.width, decoded.height)
            val cropX = (decoded.width - side) / 2
            val cropY = (decoded.height - side) / 2
            val square = Bitmap.createBitmap(decoded, cropX, cropY, side, side)
            val scaled = if (side != 160) Bitmap.createScaledBitmap(square, 160, 160, true) else square

            val baos = java.io.ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    // ==================== NGƯỠNG AN TOÀN TÙY CHỈNH ====================

    fun getAlertThresholds(): AlertThresholds = AlertThresholds(
        maxSystolic = prefs.getInt("th_max_sys", 140),
        maxDiastolic = prefs.getInt("th_max_dia", 90),
        minSystolic = prefs.getInt("th_min_sys", 90),
        minDiastolic = prefs.getInt("th_min_dia", 60),
        minPulse = prefs.getInt("th_min_pulse", 60),
        maxPulse = prefs.getInt("th_max_pulse", 100),
        useAsianBmi = prefs.getBoolean("th_asian_bmi", false)
    )

    fun setAlertThresholds(t: AlertThresholds) {
        prefs.edit()
            .putInt("th_max_sys", t.maxSystolic)
            .putInt("th_max_dia", t.maxDiastolic)
            .putInt("th_min_sys", t.minSystolic)
            .putInt("th_min_dia", t.minDiastolic)
            .putInt("th_min_pulse", t.minPulse)
            .putInt("th_max_pulse", t.maxPulse)
            .putBoolean("th_asian_bmi", t.useAsianBmi)
            .apply()
    }

    // ==================== THỐNG KÊ LƯU TRỮ CỤC BỘ ====================

    data class StorageStats(
        val filePath: String,
        val fileSizeBytes: Long,
        val memberCount: Int,
        val accountCount: Int,
        val measurementCount: Int,
        val deviceCount: Int
    )

    @Synchronized
    fun getStorageStats(): StorageStats = StorageStats(
        filePath = dbFile.absolutePath,
        fileSizeBytes = if (dbFile.exists()) dbFile.length() else 0L,
        memberCount = members.size,
        accountCount = accounts.size,
        measurementCount = measurements.size,
        deviceCount = devices.size
    )

    @Synchronized
    fun getRawJsonPreview(maxChars: Int = 1800): String {
        if (!dbFile.exists()) return "{}"
        val preview = buildFullJson()
        val accountRows = preview.getJSONArray("accounts")
        for (i in 0 until accountRows.length()) accountRows.getJSONObject(i).remove("password")
        val text = preview.toString(2)
        return if (text.length <= maxChars) text else text.take(maxChars) + "\n... (còn nữa)"
    }

    private fun randomHex(byteLen: Int): String {
        val bytes = ByteArray(byteLen)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
