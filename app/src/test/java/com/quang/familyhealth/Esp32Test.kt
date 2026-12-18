package com.quang.familyhealth

import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Esp32ConnState
import com.quang.familyhealth.model.Esp32DirectStatus
import com.quang.familyhealth.model.IotMeasurement
import com.quang.familyhealth.model.IotMetric
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.model.esp32Connection
import com.quang.familyhealth.model.matchEsp32
import org.junit.Assert.*
import org.junit.Test

class Esp32Test {
    private val now = 1_000_000L
    private val user = Account("u", "An", "an@example.org", "", Role.USER, 2)
    private val device = Device("station", "Trạm đo", "ESP32", "", listOf(1), lastSeen = now)
    private val direct = Esp32DirectStatus(
        state = Esp32ConnState.CONNECTED, deviceId = device.id, deviceName = "ESP32"
    )

    @Test fun directConnectionDoesNotRequireRegisteredDeviceOrHeartbeat() {
        for (role in Role.entries) {
            val account = user.copy(role = role)
            assertTrue(account.esp32Connection(emptyList(), 2, direct, now).connected)
            val result = account.esp32Connection(listOf(device.copy(lastSeen = null)), 2, direct, now)
            assertTrue(result.online)
            assertEquals("Đã kết nối", result.label)
        }
    }

    @Test fun usesRealDeviceIdAndDoesNotPickAnUnrelatedStation() {
        val assigned = device.copy(id = "old", assignedMemberIds = listOf(2), lastSeen = null)
        val devices = listOf(assigned, device)
        assertEquals(device, devices.matchEsp32("station", user.familyCode))
        assertNull(devices.matchEsp32("esp32-demo-01", user.familyCode))
        assertNull(devices.matchEsp32("station", "FAM-OTHER"))
        assertEquals(device, user.esp32Connection(devices, 2, direct, now).device)
        val shared = user.esp32Connection(devices, 2, Esp32DirectStatus(), now)
        assertTrue(shared.sharedOnline)
        assertFalse(shared.connected)
        assertEquals(device, shared.device)
    }

    @Test fun failureAndExpiryOverrideCachedSignal() {
        val devices = listOf(device)
        for (state in listOf(Esp32ConnState.CONNECTING, Esp32ConnState.ERROR)) {
            assertFalse(user.esp32Connection(devices, 2, direct.copy(state = state), now).online)
        }
        assertFalse(user.esp32Connection(devices, 2, Esp32DirectStatus(), now + 90_001).online)
        val personal = user.copy(familyCode = "IND-2")
        assertFalse(personal.esp32Connection(devices, 2, direct, now).online)
    }

    @Test fun onlyRequestedNewReadingsAreAccepted() {
        assertEquals(setOf("height", "pulse", "bp"), IotMetric.entries.map { it.key }.toSet())
        val measurement = IotMeasurement()
        val initial = direct.copy(pulse = 75, pulseSeq = 1)
        measurement.start(initial)
        assertTrue(measurement.receive(initial).isEmpty())
        val next = initial.copy(height = 172.0, heightSeq = 2, pulse = 80, pulseSeq = 2)
        assertEquals(listOf(IotMetric.PULSE), measurement.receive(next))
        assertNull(measurement.height)
        assertEquals(80, measurement.pulse)
        assertTrue(measurement.receive(next).isEmpty())
        measurement.reset()
        assertNull(measurement.pulse)
    }
}
