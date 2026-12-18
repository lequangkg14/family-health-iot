package com.quang.familyhealth.model

val Account.canConnectEsp32: Boolean
    get() = active && (role == Role.ADMIN || familyCode.startsWith("FAM-", ignoreCase = true))

/** Chỉ kết nối trực tiếp mới gửi được lệnh đo. Tín hiệu đồng bộ dùng để báo trạng thái gia đình. */
data class Esp32Connection(
    val device: Device?,
    val direct: Esp32DirectStatus,
    val allowed: Boolean,
    val sharedOnline: Boolean
) {
    val connected get() = direct.state == Esp32ConnState.CONNECTED
    val online get() = connected || sharedOnline
    val name get() = device?.name ?: direct.deviceName ?: "Thiết bị IoT"
    val label get() = when (direct.state) {
        Esp32ConnState.CONNECTED -> "Đã kết nối"
        Esp32ConnState.CONNECTING -> "Đang kết nối…"
        Esp32ConnState.ERROR -> "Mất kết nối với ESP32"
        Esp32ConnState.IDLE -> if (sharedOnline) "Đã kết nối trong gia đình" else "Chưa kết nối"
    }
}

/** Firmware chưa cấu hình dùng ID mặc định. Chỉ suy ra thiết bị khi có đúng một trạm trong nhà. */
fun List<Device>.matchEsp32(id: String?, familyCode: String): Device? {
    val family = filter { it.familyCode == familyCode }
    return family.find { it.id == id || it.id == "$familyCode-$id" }
        ?: family.singleOrNull()?.takeIf { id == "esp32-demo-01" || id == "esp32" }
}

fun Account.esp32Connection(
    devices: List<Device>,
    memberId: Long,
    status: Esp32DirectStatus,
    now: Long
): Esp32Connection {
    if (!canConnectEsp32) return Esp32Connection(null, Esp32DirectStatus(), false, false)
    val family = devices.filter { it.familyCode == familyCode }
    val device = if (status.state == Esp32ConnState.CONNECTED) {
        family.matchEsp32(status.deviceId, familyCode)
    } else {
        family.maxWithOrNull(compareBy<Device>(
            { it.isOnline(now) }, { memberId in it.assignedMemberIds }, { it.lastSeen ?: 0L }
        ))
    }
    val shared = status.state == Esp32ConnState.IDLE && device?.isOnline(now) == true
    return Esp32Connection(device, status, true, shared)
}
