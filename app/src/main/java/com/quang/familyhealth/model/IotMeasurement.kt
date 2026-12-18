package com.quang.familyhealth.model

/** Các chỉ số được phép yêu cầu qua /start. Cân nặng luôn do người dùng nhập. */
enum class IotMetric(val key: String, val label: String) {
    HEIGHT("height", "Chiều cao (cm)"),
    PULSE("pulse", "Nhịp tim (bpm)"),
    BP("bp", "Huyết áp (mmHg)");

    fun isActive(status: Esp32DirectStatus): Boolean = when (this) {
        HEIGHT -> status.activeHeight
        PULSE -> status.activePulse
        BP -> status.activeBp
    }
}

class IotMeasurement {
    val selected = mutableSetOf(IotMetric.PULSE)
    val measuring = mutableSetOf<IotMetric>()
    private var baseline = Esp32DirectStatus()
    private val readings = mutableMapOf<IotMetric, Esp32DirectStatus>()
    val height get() = readings[IotMetric.HEIGHT]?.height
    val pulse get() = readings[IotMetric.PULSE]?.pulse
    val systolic get() = readings[IotMetric.BP]?.systolic
    val diastolic get() = readings[IotMetric.BP]?.diastolic
    fun received(metric: IotMetric) = metric in readings

    fun start(status: Esp32DirectStatus) {
        baseline = status
        measuring.clear()
        measuring.addAll(selected)
        readings.keys.removeAll(selected)
    }

    fun receive(status: Esp32DirectStatus): List<IotMetric> {
        val received = measuring.filter {
            when (it) {
                IotMetric.HEIGHT -> status.heightSeq > baseline.heightSeq && status.height != null
                IotMetric.PULSE -> status.pulseSeq > baseline.pulseSeq && status.pulse != null
                IotMetric.BP -> status.bpSeq > baseline.bpSeq && status.systolic != null && status.diastolic != null
            }
        }
        received.forEach { readings[it] = status }
        measuring.removeAll(received)
        return received
    }

    fun reset() {
        measuring.clear()
        readings.clear()
    }
}
