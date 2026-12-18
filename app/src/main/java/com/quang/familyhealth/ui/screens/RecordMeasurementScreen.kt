package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.model.Esp32ConnState
import androidx.core.widget.doAfterTextChanged
import com.quang.familyhealth.model.Esp32Connection
import com.quang.familyhealth.model.IotMeasurement
import com.quang.familyhealth.model.IotMetric
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Nhập chỉ số sức khỏe (Nguyễn Bá Duy).
 * Hỗ trợ 2 chế độ:
 * - Nhập tay: nhập cân nặng, chiều cao, huyết áp tâm thu/trương, nhịp tim; tự tính BMI và phân loại tức thì.
 * - Tự động (IoT): chọn chỉ số cần đo và nhận kết quả từ từng cảm biến ESP32.
 */
object RecordMeasurementScreen {

    class Content(
        val view: View,
        val updateIot: (Esp32Connection, List<IotMetric>) -> Unit
    )

    fun build(
        ctx: Context,
        ownMemberId: Long = -1L,
        editableMembers: List<Member>,
        initialMember: Member,
        measurements: List<Measurement>,
        thresholds: AlertThresholds,
        initialUseIot: Boolean,
        initialConnection: Esp32Connection,
        iot: IotMeasurement,
        onTabChanged: (Boolean) -> Unit,
        onSelectedMemberChanged: (Long) -> Unit,
        onStartIotMeasure: () -> Unit,
        onStopIotMeasure: () -> Unit,
        onOpenDeviceModal: () -> Unit,
        onSaveMeasurement: (Measurement, Double?) -> Unit,
        onOpenBmiCalculator: () -> Unit,
        onBack: () -> Unit,
        onError: (String) -> Unit
    ): Content {
        var useIot = initialUseIot
        val chosenMember = editableMembers.find { it.id == initialMember.id } ?: editableMembers.first()

        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)

        card.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Ghi chỉ số sức khỏe mới"
            )
        )

        val tabsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 12))
        }
        val tabManual = TextView(ctx)
        val tabIot = TextView(ctx)

        // Khối điều khiển IoT theo từng cảm biến (chỉ hiện khi chọn tab Tự động IoT)
        val iotControlBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 10))
        }

        fun refreshIotControls(connection: Esp32Connection) {
            iotControlBox.removeAllViews()
            val esp32Status = connection.direct
            val anyMeasuring = iot.measuring.isNotEmpty() || IotMetric.entries.any { it.isActive(esp32Status) }
            val anyReceived = IotMetric.entries.any { iot.received(it) }
            val message = when {
                !connection.allowed -> "Hãy tham gia gia đình để kết nối ESP32."
                connection.sharedOnline -> "Thiết bị gia đình đang hoạt động. Kết nối trực tiếp để đo."
                connection.connected && anyMeasuring -> "● Đang đo tự động từ ESP32 (${esp32Status.host})..."
                connection.connected && anyReceived -> "✓ Đã nhận chỉ số từ ESP32 (${esp32Status.host})"
                else -> connection.label
            }
            val (noticeBg, noticeFg, noticeBorder) = when {
                !connection.online -> Triple(UiTheme.ORANGE_LIGHT, UiTheme.ORANGE, UiTheme.ORANGE_BORDER)
                connection.connected && anyMeasuring -> Triple(UiTheme.GREEN_LIGHT, UiTheme.GREEN, UiTheme.GREEN_BORDER)
                connection.connected && anyReceived -> Triple(UiTheme.BLUE_LIGHT, UiTheme.BLUE, UiTheme.BLUE_BORDER)
                else -> Triple(UiTheme.GREEN_LIGHT, UiTheme.GREEN, UiTheme.GREEN_BORDER)
            }
            iotControlBox.addView(UiTheme.createNoticeBox(ctx, message, noticeBg, noticeFg, noticeBorder))
            if (!connection.connected) {
                if (connection.allowed) {
                    val label = if (esp32Status.state == Esp32ConnState.IDLE) "Kết nối ESP32 ngay" else "Cấu hình IP ESP32"
                    iotControlBox.addView(UiTheme.createSecondaryButton(ctx, label) { onOpenDeviceModal() })
                }
                return
            }

            val checklistCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = UiTheme.roundedBg(UiTheme.SURFACE_SUBTLE, 10, UiTheme.BORDER, 1, ctx)
                setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 10)) }
            }

            IotMetric.entries.forEach { metric ->
                val isMeasuring = metric in iot.measuring || metric.isActive(esp32Status)
                val isReceived = !isMeasuring && iot.received(metric)

                val (rowBg, rowBorder) = when {
                    isMeasuring -> UiTheme.GREEN_LIGHT to UiTheme.GREEN_BORDER
                    isReceived -> UiTheme.BLUE_LIGHT to UiTheme.BLUE_BORDER
                    else -> UiTheme.CARD_BG to UiTheme.BORDER
                }

                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.roundedBg(rowBg, 9, rowBorder, 1, ctx)
                    setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 6))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 6)) }
                }
                val cb = CheckBox(ctx).apply {
                    text = metric.label
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    isChecked = metric in iot.selected
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) iot.selected.add(metric) else iot.selected.remove(metric)
                    }
                }
                row.addView(cb)

                val badge = when {
                    isMeasuring -> UiTheme.createBadge(ctx, "Đang đo", UiTheme.GREEN, Color.WHITE)
                    isReceived -> UiTheme.createBadge(ctx, "Đã nhận", UiTheme.BLUE, Color.WHITE)
                    else -> UiTheme.createBadge(ctx, "Chờ đo", UiTheme.RED_LIGHT, UiTheme.RED).apply {
                        background = UiTheme.roundedBg(UiTheme.RED_LIGHT, 50, UiTheme.RED_BORDER, 1, ctx)
                    }
                }
                row.addView(badge)
                checklistCard.addView(row)
            }
            iotControlBox.addView(checklistCard)

            iotControlBox.addView(
                UiTheme.createPrimaryButton(ctx, "▶ Bắt đầu đo các chỉ số đã chọn", bgColor = UiTheme.GREEN) {
                    onStartIotMeasure()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 6)) }
                }
            )

            if (iot.measuring.isNotEmpty() || IotMetric.entries.any { it.isActive(esp32Status) }) {
                iotControlBox.addView(
                    UiTheme.createSecondaryButton(
                        ctx,
                        "Hủy đo",
                        textColor = UiTheme.RED,
                        borderColor = UiTheme.RED_BORDER,
                        bgColor = UiTheme.RED_LIGHT
                    ) { onStopIotMeasure() }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 6)) }
                    }
                )
            }

            iotControlBox.addView(
                UiTheme.createSecondaryButton(ctx, "Cấu hình IP ESP32 (${esp32Status.host})") {
                    onOpenDeviceModal()
                }
            )
        }
        refreshIotControls(initialConnection)

        val (wBox, etWeight) = UiTheme.createLabeledInput(
            ctx,
            "Cân nặng (kg) · Nhập tay",
            "VD: 65.5",
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val (hBox, etHeight) = UiTheme.createLabeledInput(
            ctx,
            "Chiều cao (cm)",
            "VD: 170",
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val (sysBox, etSys) = UiTheme.createLabeledInput(
            ctx,
            "Huyết áp tâm thu (mmHg)",
            "120",
            inputType = InputType.TYPE_CLASS_NUMBER
        )
        val (diaBox, etDia) = UiTheme.createLabeledInput(
            ctx,
            "Huyết áp tâm trương (mmHg)",
            "80",
            inputType = InputType.TYPE_CLASS_NUMBER
        )
        val (pulseBox, etPulse) = UiTheme.createLabeledInput(
            ctx,
            "Nhịp tim (bpm)",
            "VD: 76",
            inputType = InputType.TYPE_CLASS_NUMBER
        )

        val bmiPreview = TextView(ctx).apply {
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiTheme.BLUE)
            background = UiTheme.roundedBg(UiTheme.BLUE_LIGHT, 10, UiTheme.BLUE_BORDER, 1, ctx)
            setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 12)) }
        }

        fun updateBmiPreview() {
            val w = etWeight.text.toString().replace(',', '.').toDoubleOrNull()
            val h = etHeight.text.toString().toDoubleOrNull() ?: chosenMember.height
            if (w != null && w > 0) {
                if (h > 0.0) {
                    val m = h / 100.0
                    val bmi = w / (m * m)
                    val label = chosenMember.bmiLabel(bmi, thresholds.useAsianBmi)
                    bmiPreview.text = "BMI dự kiến: ${String.format(Locale.US, "%.1f", bmi)} kg/m² ($label) · Chiều cao ${String.format(Locale.US, "%.1f", h)} cm"
                } else {
                    bmiPreview.text = "Hãy nhập chiều cao hoặc đo chiều cao bằng IoT để tính BMI."
                }
            } else {
                bmiPreview.text = "Kết quả BMI sẽ tự tính khi có cân nặng."
            }
        }

        val bmiWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { updateBmiPreview() }
            override fun afterTextChanged(s: Editable?) {}
        }
        etWeight.addTextChangedListener(bmiWatcher)
        etHeight.addTextChangedListener(bmiWatcher)

        var enteredWeight: String? = null
        var settingWeight = false
        etWeight.doAfterTextChanged { if (!settingWeight) enteredWeight = it.toString() }

        fun refreshFields() {
            val latestRec = measurements.firstOrNull { it.memberId == chosenMember.id }

            fun styleTab(tv: TextView, active: Boolean) {
                tv.textSize = 13f
                tv.gravity = Gravity.CENTER
                tv.setTypeface(null, Typeface.BOLD)
                tv.setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                tv.background = UiTheme.roundedBg(
                    if (active) UiTheme.BLUE else UiTheme.CHIP_BG,
                    9,
                    if (active) null else UiTheme.BORDER,
                    1,
                    ctx
                )
                tv.setPadding(0, UiTheme.dp(ctx, 9), 0, UiTheme.dp(ctx, 9))
            }
            styleTab(tabManual, !useIot)
            styleTab(tabIot, useIot)

            iotControlBox.visibility = if (useIot) View.VISIBLE else View.GONE
            // Trong tab IoT không lấy cân nặng cũ hoặc giá trị mặc định của ESP32.
            val previousWeight = latestRec?.weight ?: chosenMember.weight.takeIf { it > 0.0 }
            settingWeight = true
            etWeight.setText(enteredWeight ?: if (useIot) "" else previousWeight?.toString().orEmpty())
            settingWeight = false

            val height = iot.height.takeIf { useIot } ?: chosenMember.height.takeIf { it > 0.0 }
            val pulse = iot.pulse.takeIf { useIot } ?: latestRec?.pulse
            val sys = iot.systolic.takeIf { useIot } ?: latestRec?.systolic
            val dia = iot.diastolic.takeIf { useIot } ?: latestRec?.diastolic
            etHeight.setText(height?.toString().orEmpty())
            etPulse.setText(pulse?.toString().orEmpty())
            etSys.setText(sys?.toString().orEmpty())
            etDia.setText(dia?.toString().orEmpty())
            updateBmiPreview()
        }

        tabManual.text = "Nhập tay"
        tabManual.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(0, 0, UiTheme.dp(ctx, 4), 0)
        }
        tabManual.setOnClickListener {
            useIot = false
            onTabChanged(false)
            refreshFields()
        }

        tabIot.text = "Tự động (IoT)"
        tabIot.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(UiTheme.dp(ctx, 4), 0, 0, 0)
        }
        tabIot.setOnClickListener {
            useIot = true
            onTabChanged(true)
            refreshFields()
        }

        tabsRow.addView(tabManual)
        tabsRow.addView(tabIot)
        card.addView(tabsRow)

        if (editableMembers.size > 1) {
            card.addView(TextView(ctx).apply {
                text = "Thành viên được đo"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_SECONDARY)
            })
            card.addView(Spinner(ctx).apply {
                adapter = UiTheme.createSpinnerAdapter(
                    ctx,
                    editableMembers.map { if (it.id == ownMemberId) "Tôi" else it.name }
                )
                setSelection(editableMembers.indexOfFirst { it.id == chosenMember.id }.coerceAtLeast(0), false)
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        val m = editableMembers.getOrNull(pos) ?: return
                        if (m.id != chosenMember.id) onSelectedMemberChanged(m.id)
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            })
        }

        card.addView(iotControlBox)

        card.addView(wBox)
        card.addView(hBox)
        card.addView(sysBox)
        card.addView(diaBox)
        card.addView(pulseBox)
        card.addView(bmiPreview)

        refreshFields()

        card.addView(UiTheme.createPrimaryButton(ctx, "Lưu chỉ số vào lịch sử") {
            val w = etWeight.text.toString().replace(',', '.').toDoubleOrNull()
            val h = etHeight.text.toString().toDoubleOrNull()
            val sys = etSys.text.toString().toIntOrNull()
            val dia = etDia.text.toString().toIntOrNull()
            val pulse = etPulse.text.toString().toIntOrNull()

            if (w == null || w < 10 || w > 300) {
                onError("Cân nặng phải nằm trong khoảng 10 - 300 kg.")
                return@createPrimaryButton
            }
            if (h != null && (h < 50 || h > 250)) {
                onError("Chiều cao phải nằm trong khoảng 50 - 250 cm.")
                return@createPrimaryButton
            }
            if (pulse == null || pulse < 20 || pulse > 250) {
                onError("Nhịp tim phải nằm trong khoảng 20 - 250 bpm.")
                return@createPrimaryButton
            }
            if (sys == null || dia == null || sys <= dia) {
                onError("Huyết áp tâm thu phải lớn hơn tâm trương.")
                return@createPrimaryButton
            }

            onSaveMeasurement(
                Measurement(
                    id = System.currentTimeMillis(),
                    memberId = chosenMember.id,
                    weight = w,
                    systolic = sys,
                    diastolic = dia,
                    pulse = pulse,
                    source = if (useIot) "Tự động (IoT)" else "Nhập tay",
                    timestamp = System.currentTimeMillis()
                ),
                h
            )
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
        })

        card.addView(UiTheme.createSecondaryButton(ctx, "Mở máy tính BMI & Cân nặng chuẩn") {
            onOpenBmiCalculator()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
        })

        card.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại") { onBack() })
        root.addView(card)
        return Content(root) { connection, received ->
            refreshIotControls(connection)
            if (useIot) {
                if (IotMetric.HEIGHT in received) etHeight.setText(iot.height.toString())
                if (IotMetric.PULSE in received) etPulse.setText(iot.pulse.toString())
                if (IotMetric.BP in received) {
                    etSys.setText(iot.systolic.toString())
                    etDia.setText(iot.diastolic.toString())
                }
            }
        }
    }
}
