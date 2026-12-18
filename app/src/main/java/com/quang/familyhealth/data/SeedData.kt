package com.quang.familyhealth.data

import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.model.Role

/**
 * Dữ liệu mẫu khởi tạo lần đầu khi cài app (hoặc khi người dùng bấm "Khôi phục dữ liệu mẫu").
 * Ngày đo được tính lùi từ thời điểm hiện tại để biểu đồ 7 / 14 / 30 ngày luôn có dữ liệu trực quan.
 */
object SeedData {
    val DEMO_EMAILS = setOf("admin@gmail.com", "ba@gmail.com", "me@gmail.com", "emgai@gmail.com")

    fun createMembers(): List<Member> = listOf(
        Member(id = 1L, name = "Quang", birth = "1998-05-12", gender = "Nam", height = 172.0, weight = 65.5, avatar = 0, familyCode = "FAM-2026"),
        Member(id = 2L, name = "Mẹ", birth = "1972-09-20", gender = "Nữ", height = 158.0, weight = 54.0, avatar = 1, familyCode = "FAM-2026"),
        Member(id = 3L, name = "Ba", birth = "1968-02-14", gender = "Nam", height = 168.0, weight = 71.0, avatar = 2, familyCode = "FAM-2026"),
        Member(id = 4L, name = "Em gái", birth = "2004-11-03", gender = "Nữ", height = 160.0, weight = 49.0, avatar = 3, familyCode = "FAM-2026")
    )

    fun createAccounts(): List<Account> = listOf(
        Account(id = "1", name = "Quang (Admin)", email = "admin@gmail.com", password = "Admin123", role = Role.ADMIN, memberId = 1L, active = true, familyCode = "FAM-2026"),
        Account(id = "2", name = "Ba", email = "ba@gmail.com", password = "User123", role = Role.USER, memberId = 3L, active = true, familyCode = "FAM-2026"),
        Account(id = "3", name = "Mẹ", email = "me@gmail.com", password = "User123", role = Role.USER, memberId = 2L, active = true, familyCode = "FAM-2026"),
        Account(id = "4", name = "Em gái", email = "emgai@gmail.com", password = "User123", role = Role.USER, memberId = 4L, active = true, familyCode = "FAM-2026")
    )

    fun createDevices(): List<Device> = listOf(
        Device(
            id = "esp32-demo-01",
            name = "Trạm đo phòng khách",
            model = "ESP32 + Serial Monitor / MAX30102",
            apiKey = "fhk_demo_esp32_01_local_secret",
            assignedMemberIds = listOf(1L),
            lastSeen = null,
            latest = null,
            familyCode = "FAM-2026"
        )
    )

    fun createMeasurements(now: Long = System.currentTimeMillis()): List<Measurement> {
        val day = 86_400_000L
        val hour = 3_600_000L
        // Tạo dữ liệu đo liên tục 20 ngày gần nhất cho cả 4 thành viên (80 lượt đo)
        val list = mutableListOf<Measurement>()
        var idSeq = now - 30 * day

        fun add(memberId: Long, daysAgo: Int, hoursOffset: Int, w: Double, sys: Int, dia: Int, p: Int, src: String) {
            val ts = now - daysAgo * day - hoursOffset * hour
            list.add(
                Measurement(
                    id = ++idSeq,
                    memberId = memberId,
                    weight = w,
                    systolic = sys,
                    diastolic = dia,
                    pulse = p,
                    source = src,
                    timestamp = ts
                )
            )
        }

        // Quang (id = 1): cân nặng 65.5 - 66.8 kg, huyết áp 116/74 - 124/81, nhịp tim 69 - 78
        val quangWeights = doubleArrayOf(65.5, 65.6, 65.7, 65.6, 65.8, 65.9, 66.0, 65.9, 66.1, 66.2, 66.1, 66.3, 66.4, 66.5, 66.4, 66.6, 66.7, 66.6, 66.8, 66.7)
        val quangSys = intArrayOf(118, 120, 117, 119, 121, 118, 122, 120, 116, 119, 121, 123, 120, 122, 124, 119, 121, 118, 122, 120)
        val quangDia = intArrayOf(76, 78, 75, 77, 79, 76, 80, 77, 74, 78, 79, 80, 78, 79, 81, 77, 78, 76, 80, 78)
        val quangPulse = intArrayOf(72, 74, 70, 73, 75, 71, 74, 72, 69, 73, 75, 76, 74, 77, 78, 72, 74, 71, 75, 73)

        // Mẹ (id = 2): cân nặng 54.0 - 54.8 kg, huyết áp 120/78 - 128/83, nhịp tim 74 - 82 (ngày 0 có nhịp tim 106 cảnh báo)
        val meWeights = doubleArrayOf(54.0, 54.1, 54.2, 54.1, 54.3, 54.4, 54.3, 54.5, 54.4, 54.6, 54.5, 54.6, 54.7, 54.6, 54.7, 54.8, 54.6, 54.7, 54.8, 54.7)
        val meSys = intArrayOf(126, 124, 122, 125, 123, 121, 124, 126, 122, 125, 127, 124, 123, 126, 128, 124, 122, 120, 125, 124)
        val meDia = intArrayOf(82, 80, 79, 81, 80, 78, 80, 82, 79, 81, 82, 80, 79, 81, 83, 80, 79, 78, 81, 80)
        val mePulse = intArrayOf(106, 78, 76, 79, 77, 75, 80, 78, 74, 76, 81, 79, 77, 80, 82, 78, 76, 75, 79, 77)

        // Ba (id = 3): cân nặng 71.0 - 72.1 kg, huyết áp 132/84 - 138/88 (ngày 0 có HA 148/94 cảnh báo), nhịp tim 75 - 82
        val baWeights = doubleArrayOf(71.0, 71.1, 71.2, 71.3, 71.2, 71.4, 71.5, 71.4, 71.6, 71.7, 71.6, 71.8, 71.7, 71.9, 71.8, 72.0, 71.9, 72.0, 72.1, 72.0)
        val baSys = intArrayOf(148, 136, 134, 135, 133, 136, 134, 137, 135, 132, 136, 138, 135, 137, 134, 136, 133, 135, 138, 136)
        val baDia = intArrayOf(94, 86, 85, 86, 84, 87, 85, 87, 86, 84, 86, 88, 85, 87, 85, 86, 84, 86, 88, 86)
        val baPulse = intArrayOf(82, 79, 77, 78, 76, 80, 77, 81, 78, 75, 79, 81, 78, 80, 77, 79, 76, 78, 81, 79)

        // Em gái (id = 4): cân nặng 49.0 - 49.6 kg, huyết áp 108/68 - 114/74, nhịp tim 66 - 74
        val emWeights = doubleArrayOf(49.0, 49.1, 49.0, 49.2, 49.1, 49.3, 49.2, 49.4, 49.3, 49.4, 49.2, 49.3, 49.5, 49.4, 49.5, 49.6, 49.4, 49.5, 49.6, 49.5)
        val emSys = intArrayOf(110, 112, 109, 111, 113, 110, 108, 112, 110, 111, 114, 112, 109, 111, 113, 110, 108, 111, 112, 110)
        val emDia = intArrayOf(70, 72, 69, 71, 73, 70, 68, 72, 70, 71, 74, 71, 69, 71, 73, 70, 68, 71, 72, 70)
        val emPulse = intArrayOf(68, 71, 67, 70, 72, 69, 66, 71, 68, 70, 74, 72, 69, 71, 73, 68, 67, 70, 72, 69)

        for (daysAgo in 19 downTo 0) {
            val srcQuang = if (daysAgo % 2 == 0) "IoT" else "Thủ công"
            val srcMe = if (daysAgo % 2 == 0) "IoT" else "Thủ công"
            val srcBa = if (daysAgo % 2 == 0) "Thủ công" else "IoT"
            val srcEm = if (daysAgo % 2 == 0) "IoT" else "Thủ công"
            val h = 1 + (daysAgo % 5)

            add(1L, daysAgo, h, quangWeights[daysAgo], quangSys[daysAgo], quangDia[daysAgo], quangPulse[daysAgo], srcQuang)
            add(2L, daysAgo, h + 1, meWeights[daysAgo], meSys[daysAgo], meDia[daysAgo], mePulse[daysAgo], srcMe)
            add(3L, daysAgo, h + 1, baWeights[daysAgo], baSys[daysAgo], baDia[daysAgo], baPulse[daysAgo], srcBa)
            add(4L, daysAgo, h + 2, emWeights[daysAgo], emSys[daysAgo], emDia[daysAgo], emPulse[daysAgo], srcEm)
        }

        return list.sortedByDescending { it.timestamp }
    }
}
