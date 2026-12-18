package com.quang.familyhealth.network

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bộ giao tiếp HTTP/HTTPS đồng bộ đa điện thoại:
 * - Chế độ mặc định (Phương án B - Không cần Laptop): dùng Cloud JSON 24/7 qua Internet (`cloud://fh-nhom32-2026`)
 *   hoặc link Firebase Realtime Database (`https://...firebaseio.com/...`), chỉ cần có Wi-Fi/4G là tự đồng bộ.
 * - Tương thích ngược với Server Python + SQLite cục bộ (`http://<IP>:8000`) nếu người dùng nhập IP LAN.
 * - Tự động lọc/xóa các lượt đo sức khỏe (`measurements`) và lời mời cũ (`requests`) quá 30 ngày.
 */
object ServerSyncClient {

    const val DEFAULT_CLOUD_HOST = "cloud://fh-nhom32-2026"
    const val RETENTION_DAYS = 30
    const val RETENTION_MS = RETENTION_DAYS.toLong() * 24L * 60L * 60L * 1000L

    fun normalizeBaseUrl(rawHost: String): String {
        val trimmed = rawHost.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (lower == "cloud" || lower == "auto") return DEFAULT_CLOUD_HOST
        if (lower.startsWith("cloud://")) {
            val slug = trimmed.substringAfter("://")
                .lowercase()
                .replace(Regex("[^a-z0-9_-]"), "-")
                .trim('-')
                .ifEmpty { "fh-nhom32-2026" }
            return "cloud://$slug"
        }
        if (lower.contains("textdb.dev") || lower.contains("firebaseio.com") || lower.contains("firebasedatabase.app")) {
            return if (lower.startsWith("http://") || lower.startsWith("https://")) trimmed else "https://$trimmed"
        }
        var clean = if (lower.startsWith("http://") || lower.startsWith("https://")) trimmed else "http://$trimmed"
        val withoutScheme = clean.substringAfter("://")
        if (!withoutScheme.contains(":") && !withoutScheme.contains("/")) {
            clean = "$clean:8000"
        }
        return clean
    }

    fun isCloudHost(rawHost: String): Boolean {
        val norm = normalizeBaseUrl(rawHost).lowercase()
        return norm.startsWith("cloud://") ||
            norm.contains("textdb.dev") ||
            norm.contains("firebaseio.com") ||
            norm.contains("firebasedatabase.app")
    }

    private fun resolveCloudEndpoint(normHost: String): Pair<String, String> {
        val lower = normHost.lowercase()
        return when {
            lower.startsWith("cloud://") -> {
                val slug = normHost.substringAfter("://")
                val safeKey = "fh_quang_${slug.replace('-', '_')}"
                "https://textdb.dev/api/data/$safeKey" to "POST"
            }
            lower.contains("firebaseio.com") || lower.contains("firebasedatabase.app") -> {
                val url = if (lower.endsWith(".json")) normHost else "$normHost/family_health.json"
                url to "PUT"
            }
            else -> normHost to "POST"
        }
    }

    /** Lọc bỏ toàn bộ lượt đo & lời mời đã quá 30 ngày trong gói JSON đồng bộ. */
    fun pruneExpiredInJson(root: JSONObject, now: Long = System.currentTimeMillis()): JSONObject {
        val cutoff = now - RETENTION_MS

        val oldMea = root.optJSONArray("measurements")
        val keptMea = JSONArray()
        if (oldMea != null) {
            for (i in 0 until oldMea.length()) {
                val item = oldMea.optJSONObject(i) ?: continue
                val ts = item.optLong("timestamp", 0L)
                if (ts <= 0L || ts >= cutoff) keptMea.put(item)
            }
        }
        root.put("measurements", keptMea)

        val oldReq = root.optJSONArray("requests")
        val keptReq = JSONArray()
        if (oldReq != null) {
            for (i in 0 until oldReq.length()) {
                val item = oldReq.optJSONObject(i) ?: continue
                val ts = item.optLong("createdAt", 0L)
                if (ts <= 0L || ts >= cutoff) keptReq.put(item)
            }
        }
        root.put("requests", keptReq)
        return root
    }

    /** Hợp nhất gói thay đổi (Delta Upsert / Delete) vào bản chụp Cloud và dọn dữ liệu quá 30 ngày. */
    fun mergeDeltaIntoRemote(
        remote: JSONObject,
        delta: JSONObject,
        now: Long = System.currentTimeMillis()
    ): JSONObject {
        val remoteVer = remote.optLong("version", 0L)
        if (delta.optBoolean("seedIfEmpty", false) &&
            remoteVer > 0L &&
            (remote.optJSONArray("accounts")?.length() ?: 0) > 0
        ) {
            return pruneExpiredInJson(remote, now)
        }

        if (delta.optBoolean("replaceAll", false)) {
            val replaced = JSONObject().apply {
                put("version", remoteVer + 1L)
                put("syncedAt", now)
                put("members", delta.optJSONArray("members") ?: JSONArray())
                put("accounts", delta.optJSONArray("accounts") ?: JSONArray())
                put("requests", delta.optJSONArray("requests") ?: JSONArray())
                put("measurements", delta.optJSONArray("measurements") ?: JSONArray())
                put("devices", delta.optJSONArray("devices") ?: JSONArray())
            }
            return pruneExpiredInJson(replaced, now)
        }

        fun mergeArray(
            existingArr: JSONArray?,
            upsertArr: JSONArray?,
            deleteArr: JSONArray?,
            idAsLong: Boolean
        ): JSONArray {
            val map = LinkedHashMap<String, JSONObject>()
            if (existingArr != null) {
                for (i in 0 until existingArr.length()) {
                    val obj = existingArr.optJSONObject(i) ?: continue
                    val key = if (idAsLong) obj.optLong("id").toString() else obj.optString("id")
                    if (key.isNotEmpty()) map[key] = obj
                }
            }
            if (upsertArr != null) {
                for (i in 0 until upsertArr.length()) {
                    val obj = upsertArr.optJSONObject(i) ?: continue
                    val key = if (idAsLong) obj.optLong("id").toString() else obj.optString("id")
                    if (key.isNotEmpty()) map[key] = obj
                }
            }
            if (deleteArr != null) {
                for (i in 0 until deleteArr.length()) {
                    val delKey = if (idAsLong) deleteArr.optLong(i).toString() else deleteArr.optString(i)
                    map.remove(delKey)
                }
            }
            val out = JSONArray()
            for (v in map.values) out.put(v)
            return out
        }

        val deletedMembers = delta.optJSONArray("deletedMemberIds")
        val deletedMemberSet = HashSet<Long>()
        if (deletedMembers != null) {
            for (i in 0 until deletedMembers.length()) deletedMemberSet.add(deletedMembers.optLong(i))
        }

        val mergedMembers = mergeArray(remote.optJSONArray("members"), delta.optJSONArray("members"), deletedMembers, true)
        val mergedAccounts = mergeArray(remote.optJSONArray("accounts"), delta.optJSONArray("accounts"), delta.optJSONArray("deletedAccountIds"), false)
        val mergedRequests = mergeArray(remote.optJSONArray("requests"), delta.optJSONArray("requests"), delta.optJSONArray("deletedRequestIds"), true)
        val rawMeasurements = mergeArray(remote.optJSONArray("measurements"), delta.optJSONArray("measurements"), delta.optJSONArray("deletedMeasurementIds"), true)
        val filteredMeasurements = if (deletedMemberSet.isEmpty()) {
            rawMeasurements
        } else {
            JSONArray().apply {
                for (i in 0 until rawMeasurements.length()) {
                    val item = rawMeasurements.optJSONObject(i) ?: continue
                    if (!deletedMemberSet.contains(item.optLong("memberId"))) put(item)
                }
            }
        }
        val mergedDevices = mergeArray(remote.optJSONArray("devices"), delta.optJSONArray("devices"), delta.optJSONArray("deletedDeviceIds"), false)

        val result = JSONObject().apply {
            put("version", remoteVer + 1L)
            put("syncedAt", now)
            put("members", mergedMembers)
            put("accounts", mergedAccounts)
            put("requests", mergedRequests)
            put("measurements", filteredMeasurements)
            put("devices", mergedDevices)
        }
        return pruneExpiredInJson(result, now)
    }

    private fun httpGetJson(urlStr: String, timeoutMs: Int = 4500): Result<JSONObject> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(RuntimeException("Server trả mã HTTP $code"))
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
            if (text.isEmpty() || text == "null" || text == "\"\"") {
                return Result.success(JSONObject().put("version", 0L))
            }
            val parsedValue = org.json.JSONTokener(text).nextValue()
            val json = when (parsedValue) {
                is JSONObject -> parsedValue
                is String -> {
                    val inner = parsedValue.trim()
                    if (inner.isEmpty() || inner == "null") JSONObject().put("version", 0L)
                    else JSONObject(inner)
                }
                else -> JSONObject(text)
            }
            Result.success(pruneExpiredInJson(json))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpWriteJson(urlStr: String, method: String, body: JSONObject, timeoutMs: Int = 5000): Result<JSONObject> {
        var conn: HttpURLConnection? = null
        return try {
            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                doOutput = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }?.trim() ?: "{}"
            if (code !in 200..299) {
                val errMsg = try {
                    JSONObject(text).optString("error", "Lỗi đồng bộ HTTP $code")
                } catch (_: Exception) {
                    "Lỗi đồng bộ HTTP $code"
                }
                return Result.failure(RuntimeException(errMsg))
            }
            Result.success(body)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchState(rawHost: String): Result<JSONObject> {
        val base = normalizeBaseUrl(rawHost)
        if (base.isEmpty()) return Result.failure(IllegalArgumentException("Chưa cấu hình đồng bộ."))
        if (isCloudHost(base)) {
            val (endpoint, _) = resolveCloudEndpoint(base)
            return httpGetJson(endpoint)
        }
        return httpGetJson("$base/api/state", timeoutMs = 2500)
    }

    fun pushState(rawHost: String, body: JSONObject): Result<JSONObject> {
        val base = normalizeBaseUrl(rawHost)
        if (base.isEmpty()) return Result.failure(IllegalArgumentException("Chưa cấu hình đồng bộ."))
        if (isCloudHost(base)) {
            val (endpoint, writeMethod) = resolveCloudEndpoint(base)
            val remote = httpGetJson(endpoint).getOrElse { return Result.failure(it) }
            if (body.has("expectedAccountVersion") &&
                body.optLong("expectedAccountVersion") != remote.optLong("version", 0L)
            ) return Result.failure(IllegalStateException("Dữ liệu đã thay đổi. Hãy thử lại."))
            val merged = mergeDeltaIntoRemote(remote, body)
            return httpWriteJson(endpoint, writeMethod, merged)
        }
        var conn: HttpURLConnection? = null
        return try {
            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            conn = (URL("$base/api/sync").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3000
                readTimeout = 3000
                useCaches = false
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
            val json = JSONObject(text)
            if (code !in 200..299) {
                return Result.failure(RuntimeException(json.optString("error", "Lỗi Server HTTP $code")))
            }
            Result.success(pruneExpiredInJson(json))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
