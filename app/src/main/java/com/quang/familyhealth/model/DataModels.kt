package com.quang.familyhealth.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/**
 * Vai trò phân quyền (RBAC) trong ứng dụng.
 * ADMIN: Quản trị viên (quản lý toàn bộ thành viên, tài khoản, thiết bị IoT, cấp quyền xem gia đình).
 * USER:  Người dùng thường (xem/sửa hồ sơ cá nhân, và xem các thành viên được Admin cấp quyền).
 */
enum class Role(val wireValue: String, val displayName: String) {
    ADMIN("admin", "Quản trị viên"),
    USER("user", "Người dùng");

    companion object {
        fun fromString(raw: String?): Role =
            if (raw.equals("admin", ignoreCase = true)) ADMIN else USER
    }
}

/**
 * Ngưỡng an toàn tùy chỉnh cho Huyết áp, Nhịp tim và chuẩn BMI.
 */
data class AlertThresholds(
    val maxSystolic: Int = 140,
    val maxDiastolic: Int = 90,
    val minSystolic: Int = 90,
    val minDiastolic: Int = 60,
    val minPulse: Int = 60,
    val maxPulse: Int = 100,
    val useAsianBmi: Boolean = false
)

/**
 * 20 màn hình điều hướng chính (cộng thêm LoginScreen = 21 màn hình giao diện).
 */
enum class AppScreen(val title: String, val subtitle: String, val adminOnly: Boolean = false) {
    ADMIN("Tổng quan quản trị", "Theo dõi thành viên, tài khoản và thiết bị của gia đình tại một nơi.", true),
    HOME("Tổng quan sức khỏe", "Một góc nhìn trọn vẹn về sức khỏe của những người bạn yêu thương."),
    MEMBERS("Hồ sơ gia đình", "Tìm kiếm, lọc và theo dõi sức khỏe từng thành viên."),
    MEMBER_DETAIL("Chi tiết hồ sơ", "Thông tin cá nhân và lịch sử đo gần nhất."),
    MEMBER_FORM("Thông tin thành viên", "Thêm mới hoặc cập nhật hồ sơ sức khỏe thành viên."),
    RECORD("Ghi chỉ số sức khỏe", "Nhập tay hoặc nhận số đo tự động từ thiết bị ESP32."),
    HISTORY("Lịch sử đo", "Lưu lại từng thay đổi, phân biệt nguồn nhập tay và IoT."),
    MEASUREMENT_DETAIL("Chi tiết lượt đo", "Đánh giá chi tiết các chỉ số tại thời điểm đo."),
    BMI_CALCULATOR("Tính BMI & Cân nặng chuẩn", "Tính nhanh BMI theo chuẩn WHO hoặc Châu Á."),
    CHARTS("Biểu đồ sức khỏe", "Theo dõi xu hướng BMI, huyết áp, nhịp tim qua từng ngày."),
    TREND_COMPARE("So sánh xu hướng", "So sánh chênh lệch các lần đo gần nhất và giữa thành viên."),
    HEALTH_STATS("Thống kê chỉ số", "Giá trị thấp nhất, cao nhất và trung bình theo chu kỳ."),
    ALERTS("Thông báo sức khỏe", "Những cảnh báo quan trọng để gia đình luôn an tâm."),
    ALERT_DETAIL("Chi tiết cảnh báo", "Phân tích nguyên nhân vượt ngưỡng và lời khuyên xử lý."),
    THRESHOLD_SETTINGS("Cài đặt ngưỡng an toàn", "Tùy chỉnh ngưỡng huyết áp, nhịp tim và chuẩn BMI."),
    HEALTH_GUIDE("Cẩm nang sức khỏe", "Hướng dẫn đo đúng chuẩn và kiến thức phòng ngừa."),
    ACCOUNTS("Tài khoản & phân quyền", "Quản lý vai trò, khóa tài khoản và cấp quyền xem gia đình.", true),
    DEVICES("Quản lý thiết bị IoT", "Theo dõi kết nối, cấp quyền và nhận dữ liệu từ ESP32.", true),
    SETTINGS("Cá nhân & cài đặt", "Quản lý tài khoản, tiện ích và cấu hình hệ thống."),
    STORAGE_BACKUP("Lưu trữ & sao lưu", "Thông tin tệp dữ liệu cục bộ trên bộ nhớ điện thoại."),
    FORBIDDEN("Không có quyền truy cập", "Tài khoản User không được phép mở các chức năng quản trị.")
}

/**
 * Thông tin tài khoản đăng nhập.
 * Mỗi tài khoản liên kết tới một hồ sơ chính qua [memberId] và danh sách thành viên được phép xem [viewableMemberIds].
 */
data class Account(
    val id: String,
    val name: String,
    val email: String,
    val password: String,
    val role: Role,
    val memberId: Long,
    val active: Boolean = true,
    val viewableMemberIds: List<Long> = emptyList(),
    val familyCode: String = "FAM-2026"
)

/**
 * Thông tin tài khoản & mật khẩu đã từng đăng nhập được ghi nhớ cục bộ trên điện thoại.
 */
data class SavedCredential(
    val name: String,
    val email: String,
    val password: String,
    val role: Role
)

/**
 * Lời mời hoặc yêu cầu gia nhập gia đình 2 chiều có xác nhận.
 * - [direction] = "ADMIN_INVITE": Admin mời User qua Email -> User xác nhận.
 * - [direction] = "USER_JOIN": User nhập mã FAM-XXXX xin vào -> Admin duyệt.
 */
data class FamilyRequest(
    val id: Long,
    val familyCode: String,
    val adminId: String,
    val adminName: String,
    val userId: String,
    val userName: String,
    val userEmail: String,
    val direction: String,
    val status: String = "PENDING",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Hồ sơ sức khỏe của một thành viên gia đình.
 */
data class Member(
    val id: Long,
    val name: String,
    val birth: String,      // Định dạng yyyy-MM-dd (hoặc rỗng nếu chưa cập nhật)
    val gender: String,     // "Nam", "Nữ", "Khác", "Chưa cập nhật"
    val height: Double,     // Chiều cao (cm), <= 0 nếu chưa cập nhật
    val weight: Double,     // Cân nặng hiện tại (kg), <= 0 nếu chưa cập nhật
    val avatar: Int,        // Chỉ số màu avatar (0..3)
    val familyCode: String = "FAM-2026",
    val avatarBase64: String? = null // Ảnh đại diện từ thư viện điện thoại (JPEG Base64 thu nhỏ)
) {
    /** Tính tuổi dựa trên ngày sinh [birth] (trả về 0 nếu chưa nhập). */
    fun age(): Int {
        if (birth.isBlank()) return 0
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val dob = sdf.parse(birth) ?: return 0
            val birthCal = Calendar.getInstance().apply { time = dob }
            val nowCal = Calendar.getInstance()
            var years = nowCal.get(Calendar.YEAR) - birthCal.get(Calendar.YEAR)
            if (nowCal.get(Calendar.DAY_OF_YEAR) < birthCal.get(Calendar.DAY_OF_YEAR)) {
                years--
            }
            years.coerceIn(1, 120)
        } catch (_: Exception) {
            0
        }
    }

    /** Tính chỉ số BMI từ cân nặng truyền vào (trả về 0.0 nếu thiếu chiều cao hoặc cân nặng). */
    fun calcBmi(weightKg: Double = weight): Double {
        if (height <= 0.0 || weightKg <= 0.0) return 0.0
        val meters = height / 100.0
        if (meters <= 0.0) return 0.0
        return weightKg / meters.pow(2.0)
    }

    /** Phân loại tình trạng cơ thể theo chỉ số BMI (hỗ trợ chuẩn WHO và Châu Á). */
    fun bmiLabel(bmiValue: Double = calcBmi(), useAsianBmi: Boolean = false): String {
        if (bmiValue <= 0.0) return "Chưa có"
        val overweight = if (useAsianBmi) 23.0 else 25.0
        val obese = if (useAsianBmi) 25.0 else 30.0
        return when {
            bmiValue < 18.5 -> "Thiếu cân"
            bmiValue < overweight -> "Bình thường"
            bmiValue < obese -> "Thừa cân"
            else -> "Béo phì"
        }
    }
}

/**
 * Một lượt đo chỉ số sức khỏe (cân nặng, huyết áp, nhịp tim).
 */
data class Measurement(
    val id: Long,
    val memberId: Long,
    val weight: Double,
    val systolic: Int,      // Huyết áp tâm thu (mmHg)
    val diastolic: Int,     // Huyết áp tâm trương (mmHg)
    val pulse: Int,         // Nhịp tim (bpm)
    val source: String,     // "Nhập tay" hoặc "Tự động (IoT)" (tương thích cả "Thủ công" / "IoT")
    val timestamp: Long     // Mốc thời gian mili-giây
) {
    /** Trả về true nếu số đo vượt ngưỡng an toàn cần cảnh báo. */
    fun isAlert(thresholds: AlertThresholds = AlertThresholds()): Boolean =
        systolic >= thresholds.maxSystolic ||
            diastolic >= thresholds.maxDiastolic ||
            systolic < thresholds.minSystolic ||
            diastolic < thresholds.minDiastolic ||
            pulse > thresholds.maxPulse ||
            pulse < thresholds.minPulse

    fun formattedDate(): String =
        SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")).format(Date(timestamp))

    fun formattedTime(): String =
        SimpleDateFormat("HH:mm", Locale.forLanguageTag("vi-VN")).format(Date(timestamp))
}

/**
 * Gói dữ liệu mới nhất thiết bị ESP32 vừa gửi lên.
 */
data class LatestReading(
    val weight: Double? = null,
    val height: Double? = null,
    val pulse: Int? = null,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val spo2: Int? = null,
    val at: Long
)

/**
 * Thiết bị đo IoT (ESP32) được quản lý trong hệ thống.
 */
data class Device(
    val id: String,
    val name: String,
    val model: String,
    val apiKey: String,
    val assignedMemberIds: List<Long>,
    val lastSeen: Long? = null,
    val latest: LatestReading? = null,
    val familyCode: String = "FAM-2026"
) {
    companion object {
        const val ONLINE_MS = 90_000L
    }

    /** Thiết bị được xem là đang kết nối (online) nếu có tín hiệu trong 90 giây gần nhất. */
    fun isOnline(now: Long = System.currentTimeMillis()): Boolean {
        val seen = lastSeen ?: return false
        return (now - seen) in 0L..ONLINE_MS
    }
}

/**
 * Trạng thái kết nối trực tiếp từ App tới ESP32 qua mạng WiFi nội bộ.
 */
enum class Esp32ConnState {
    IDLE, CONNECTING, CONNECTED, ERROR
}

/**
 * Dữ liệu phản hồi trực tiếp từ endpoint GET http://<IP_ESP32>/latest.
 */
data class Esp32DirectStatus(
    val state: Esp32ConnState = Esp32ConnState.IDLE,
    val host: String = "",
    val deviceId: String? = null,
    val seq: Long? = null,
    val height: Double? = null,
    val pulse: Int? = null,
    val spo2: Int? = null,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val activeHeight: Boolean = false,
    val activePulse: Boolean = false,
    val activeBp: Boolean = false,
    val heightSeq: Long = 0L,
    val pulseSeq: Long = 0L,
    val bpSeq: Long = 0L,
    val deviceName: String? = null,
    val message: String = ""
)
