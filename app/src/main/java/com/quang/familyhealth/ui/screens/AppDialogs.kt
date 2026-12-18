package com.quang.familyhealth.ui.screens

import android.app.AlertDialog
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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Esp32Connection
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Tổng hợp 4 hộp thoại (Dialog) Native Android:
 * 1. Ghi chỉ số sức khỏe (Tab Nhập tay & Tự động IoT).
 * 2. Thêm / Chỉnh sửa hồ sơ thành viên.
 * 3. Kết nối thiết bị IoT (xem trạng thái & cấu hình IP ESP32).
 * 4. Trợ giúp & Quyền riêng tư.
 */
object AppDialogs {

    /** 1. Hộp thoại Ghi chỉ số sức khỏe. */
    fun showRecordDialog(
        ctx: Context,
        isAdmin: Boolean,
        visibleMembers: List<Member>,
        initialMember: Member,
        measurements: List<Measurement>,
        devices: List<Device>,
        now: Long,
        onSendTestReading: (deviceId: String) -> Unit,
        onSaveMeasurement: (Measurement) -> Unit,
        onError: (String) -> Unit
    ) {
        var useIot = false
        var chosenMember = initialMember

        val scroll = ScrollView(ctx)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiTheme.dp(ctx, 18)
            setPadding(p, p, p, p)
        }

        // Tabs Nhập tay | Tự động (IoT)
        val tabsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 12))
        }
        val tabManual = TextView(ctx)
        val tabIot = TextView(ctx)

        val iotInfoBox = TextView(ctx)
        val btnSendTest = UiTheme.createSecondaryButton(ctx, "Gửi số đo thử (ESP32)") {
            val dev = devices.firstOrNull { it.assignedMemberIds.contains(chosenMember.id) }
            if (dev != null) onSendTestReading(dev.id)
        }

        val (wBox, etWeight) = UiTheme.createLabeledInput(
            ctx,
            "Cân nặng (kg) · Nhập tay",
            "VD: 65.5",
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
            "Chờ thiết bị…",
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
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 10)) }
        }

        fun updateBmiPreview() {
            val w = etWeight.text.toString().toDoubleOrNull()
            if (w != null && w > 0) {
                val bmi = chosenMember.calcBmi(w)
                bmiPreview.text = "Kết quả BMI dự kiến: ${String.format(Locale.US, "%.1f", bmi)} kg/m² (${chosenMember.bmiLabel(bmi)})"
            } else {
                bmiPreview.text = "Kết quả BMI sẽ tự tính khi có cân nặng."
            }
        }

        etWeight.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { updateBmiPreview() }
            override fun afterTextChanged(s: Editable?) {}
        })

        fun refreshFields() {
            val latestRec = measurements.firstOrNull { it.memberId == chosenMember.id }
            val dev = devices.firstOrNull { it.assignedMemberIds.contains(chosenMember.id) }
            val online = dev?.isOnline(now) == true

            // Style tabs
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

            etSys.setText(latestRec?.systolic?.toString() ?: "")
            etDia.setText(latestRec?.diastolic?.toString() ?: "")

            if (useIot) {
                iotInfoBox.visibility = View.VISIBLE
                btnSendTest.visibility = if (isAdmin && dev != null) View.VISIBLE else View.GONE
                etPulse.isEnabled = false
                etWeight.setText("")
                if (dev == null) {
                    iotInfoBox.text = "⚠ Chưa có thiết bị IoT được cấp quyền cho ${chosenMember.name}."
                    iotInfoBox.background = UiTheme.roundedBg(UiTheme.ORANGE_LIGHT, 9, UiTheme.ORANGE_BORDER, 1, ctx)
                    iotInfoBox.setTextColor(UiTheme.ORANGE)
                    etPulse.setText("")
                } else if (online && dev.latest != null) {
                    iotInfoBox.text = "✓ Đang nhận từ ${dev.name}: ${dev.latest.pulse ?: "—"} bpm"
                    iotInfoBox.background = UiTheme.roundedBg(UiTheme.GREEN_LIGHT, 9, UiTheme.GREEN_BORDER, 1, ctx)
                    iotInfoBox.setTextColor(UiTheme.GREEN)
                    etPulse.setText(dev.latest.pulse?.toString() ?: "")
                } else {
                    iotInfoBox.text = "⚠ Thiết bị đang ngoại tuyến (${UiTheme.formatAgo(dev.lastSeen, now)}). Hãy bật ESP32 hoặc chuyển sang Nhập tay."
                    iotInfoBox.background = UiTheme.roundedBg(UiTheme.ORANGE_LIGHT, 9, UiTheme.ORANGE_BORDER, 1, ctx)
                    iotInfoBox.setTextColor(UiTheme.ORANGE)
                    etPulse.setText("")
                }
            } else {
                iotInfoBox.visibility = View.GONE
                btnSendTest.visibility = View.GONE
                etPulse.isEnabled = true
                val initW = latestRec?.weight ?: chosenMember.weight.takeIf { it > 0.0 }
                etWeight.setText(initW?.toString() ?: "")
                etPulse.setText(latestRec?.pulse?.toString() ?: "")
            }
            updateBmiPreview()
        }

        tabManual.text = "Nhập tay"
        tabManual.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(0, 0, UiTheme.dp(ctx, 4), 0)
        }
        tabManual.setOnClickListener { useIot = false; refreshFields() }

        tabIot.text = "Tự động (IoT)"
        tabIot.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(UiTheme.dp(ctx, 4), 0, 0, 0)
        }
        tabIot.setOnClickListener { useIot = true; refreshFields() }

        tabsRow.addView(tabManual)
        tabsRow.addView(tabIot)
        container.addView(tabsRow)

        if (visibleMembers.size > 1) {
            container.addView(TextView(ctx).apply {
                text = "Thành viên"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_SECONDARY)
            })
            container.addView(Spinner(ctx).apply {
                adapter = UiTheme.createSpinnerAdapter(ctx, visibleMembers.map { it.name })
                setSelection(visibleMembers.indexOfFirst { it.id == chosenMember.id }.coerceAtLeast(0), false)
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        val m = visibleMembers.getOrNull(pos) ?: return
                        if (m.id != chosenMember.id) {
                            chosenMember = m
                            refreshFields()
                        }
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            })
        }

        iotInfoBox.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8))
        iotInfoBox.textSize = 12.5f
        iotInfoBox.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 8)) }
        container.addView(iotInfoBox)
        container.addView(btnSendTest.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 10)) }
        })

        container.addView(wBox)
        container.addView(sysBox)
        container.addView(diaBox)
        container.addView(pulseBox)
        container.addView(bmiPreview)

        refreshFields()
        scroll.addView(container)

        val dlg = UiTheme.createAlertDialogBuilder(ctx)
            .setTitle("Nhập chỉ số sức khỏe")
            .setView(scroll)
            .setPositiveButton("Lưu chỉ số", null)
            .setNegativeButton("Hủy", null)
            .create()

        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val dev = devices.firstOrNull { it.assignedMemberIds.contains(chosenMember.id) }
                if (useIot && dev?.isOnline(now) != true) {
                    onError("Thiết bị đang ngoại tuyến, chưa có số đo IoT để lưu.")
                    return@setOnClickListener
                }
                val w = etWeight.text.toString().toDoubleOrNull()
                val sys = etSys.text.toString().toIntOrNull()
                val dia = etDia.text.toString().toIntOrNull()
                val pulse = etPulse.text.toString().toIntOrNull()

                if (w == null || w < 10 || w > 300) {
                    onError("Cân nặng phải nằm trong khoảng 10 - 300 kg.")
                    return@setOnClickListener
                }
                if (pulse == null || pulse < 20 || pulse > 250) {
                    onError("Nhịp tim phải nằm trong khoảng 20 - 250 bpm.")
                    return@setOnClickListener
                }
                if (sys == null || dia == null || sys <= dia) {
                    onError("Huyết áp tâm thu phải lớn hơn tâm trương.")
                    return@setOnClickListener
                }

                onSaveMeasurement(
                    Measurement(
                        id = System.currentTimeMillis(),
                        memberId = chosenMember.id,
                        weight = w,
                        systolic = sys,
                        diastolic = dia,
                        pulse = pulse,
                        source = if (useIot) "IoT" else "Thủ công",
                        timestamp = System.currentTimeMillis()
                    )
                )
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    /** 2. Hộp thoại Thêm / Chỉnh sửa hồ sơ thành viên. */
    fun showProfileDialog(
        ctx: Context,
        isAdmin: Boolean,
        editing: Member?,
        totalMembers: Int,
        onSave: (Member) -> Unit,
        onDelete: ((Member) -> Unit)?,
        onError: (String) -> Unit
    ) {
        val scroll = ScrollView(ctx)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiTheme.dp(ctx, 18)
            setPadding(p, p, p, p)
        }

        val (nameBox, etName) = UiTheme.createLabeledInput(ctx, "Họ và tên", "Nhập tên thành viên", editing?.name ?: "")
        val (birthBox, etBirth) = UiTheme.createLabeledInput(ctx, "Ngày sinh (YYYY-MM-DD)", "VD: 1998-05-12", editing?.birth ?: "")
        val (heightBox, etHeight) = UiTheme.createLabeledInput(
            ctx,
            "Chiều cao (cm)",
            "VD: 165",
            if ((editing?.height ?: 0.0) > 0.0) editing!!.height.toInt().toString() else "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val (weightBox, etWeight) = UiTheme.createLabeledInput(
            ctx,
            "Cân nặng (kg)",
            "VD: 60",
            if ((editing?.weight ?: 0.0) > 0.0) editing!!.weight.toString() else "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val genders = listOf("Nam", "Nữ", "Khác")
        var selectedGender = editing?.gender ?: "Nam"
        val genderSpinner = Spinner(ctx).apply {
            adapter = UiTheme.createSpinnerAdapter(ctx, genders)
            setSelection(genders.indexOf(selectedGender).coerceAtLeast(0), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    selectedGender = genders[pos]
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }

        container.addView(nameBox)
        container.addView(birthBox)
        container.addView(TextView(ctx).apply {
            text = "Giới tính"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiTheme.TEXT_SECONDARY)
        })
        container.addView(genderSpinner)
        container.addView(heightBox)
        container.addView(weightBox)

        scroll.addView(container)

        val builder = UiTheme.createAlertDialogBuilder(ctx)
            .setTitle(if (editing == null) "Thêm thành viên mới" else "Chỉnh sửa hồ sơ")
            .setView(scroll)
            .setPositiveButton(if (editing == null) "Thêm" else "Lưu thay đổi", null)
            .setNegativeButton("Hủy", null)

        if (isAdmin && editing != null && totalMembers > 1 && onDelete != null) {
            builder.setNeutralButton("Xóa hồ sơ") { _, _ -> onDelete(editing) }
        }

        val dlg = builder.create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text.toString().trim()
                val birth = etBirth.text.toString().trim()
                val h = etHeight.text.toString().toDoubleOrNull()
                val w = etWeight.text.toString().toDoubleOrNull()
                if (name.isEmpty()) {
                    onError("Vui lòng nhập họ tên.")
                    return@setOnClickListener
                }
                if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(birth)) {
                    onError("Ngày sinh phải theo định dạng YYYY-MM-DD (ví dụ 1998-05-12).")
                    return@setOnClickListener
                }
                if (h == null || h < 50 || h > 250 || w == null || w < 10 || w > 300) {
                    onError("Chiều cao (50-250 cm) hoặc cân nặng (10-300 kg) không hợp lệ.")
                    return@setOnClickListener
                }
                val member = Member(
                    id = editing?.id ?: System.currentTimeMillis(),
                    name = name,
                    birth = birth,
                    gender = selectedGender,
                    height = h,
                    weight = w,
                    avatar = editing?.avatar ?: (totalMembers % 4),
                    familyCode = editing?.familyCode ?: "FAM-2026",
                    avatarBase64 = editing?.avatarBase64
                )
                onSave(member)
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    class DeviceDialog(val dialog: AlertDialog, val panel: DevicesScreen.DirectPanel?)

    /** 3. Hộp thoại Kết nối Thiết bị IoT & Cấu hình IP ESP32 (mọi thành viên trong gia đình đều dùng được). */
    fun showDeviceDialog(
        ctx: Context,
        connection: Esp32Connection,
        measuringTargetLabel: String,
        esp32HostDraft: String,
        onHostDraftChanged: (String) -> Unit,
        onConnectEsp32: (String) -> Unit,
        onDisconnectEsp32: () -> Unit
    ): DeviceDialog {
        val scroll = ScrollView(ctx)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiTheme.dp(ctx, 16)
            setPadding(p, p, p, p)
        }

        lateinit var dialogRef: AlertDialog
        val panel = if (connection.allowed) {
            DevicesScreen.buildEsp32DirectPanel(
                ctx,
                esp32HostDraft,
                measuringTargetLabel,
                connection,
                onHostDraftChanged,
                onConnect = { host ->
                    onConnectEsp32(host)
                    dialogRef.dismiss()
                },
                onDisconnect = {
                    onDisconnectEsp32()
                    dialogRef.dismiss()
                }
            ).also { container.addView(it.view) }
        } else {
            container.addView(UiTheme.createNoticeBox(
                ctx, "Hãy tham gia gia đình để kết nối ESP32. Bạn có thể nhập mã gia đình trong Hồ sơ hoặc chấp nhận lời mời.",
                UiTheme.ORANGE_LIGHT, UiTheme.ORANGE, UiTheme.ORANGE_BORDER
            ))
            null
        }

        scroll.addView(container)
        dialogRef = UiTheme.createAlertDialogBuilder(ctx)
            .setTitle("Kết nối thiết bị ESP32")
            .setView(scroll)
            .setNegativeButton("Đóng", null)
            .create()
        dialogRef.show()
        return DeviceDialog(dialogRef, panel)
    }

    /** 4. Hộp thoại Trợ giúp & Quyền riêng tư. */
    fun showHelpDialog(ctx: Context) {
        val msg = """
            1. Theo dõi sức khỏe gia đình:
               Chọn Đo trên thanh dưới để ghi chỉ số. Vào Cá nhân → Lịch sử đo để xem lại kết quả.

            2. Kết nối ESP32 (không cần cảm biến thật):
               Trong Đo → Tự động (IoT), kết nối ESP32 bằng địa chỉ IP, chọn chiều cao, nhịp tim hoặc huyết áp rồi bấm Bắt đầu đo. Nhập cân nặng bằng tay ở ô bên dưới trước khi lưu.

            3. Lưu trữ dữ liệu:
               Toàn bộ tài khoản, hồ sơ và lịch sử đo được lưu trực tiếp trong bộ nhớ điện thoại. Bạn có thể xuất file CSV bất kỳ lúc nào.

            4. Lưu ý y tế:
               Các chỉ số và cảnh báo chỉ mang tính tham khảo, không dùng để chẩn đoán bệnh.
        """.trimIndent()

        UiTheme.createAlertDialogBuilder(ctx)
            .setTitle("Trợ giúp & quyền riêng tư")
            .setMessage(msg)
            .setPositiveButton("Đã hiểu", null)
            .show()
    }
}
