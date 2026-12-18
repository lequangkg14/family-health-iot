package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Cài đặt ngưỡng an toàn (Nguyễn Cao Quốc Huy).
 * Cho phép tùy chỉnh ngưỡng cảnh báo Huyết áp, Nhịp tim và chuẩn BMI (WHO / Châu Á),
 * lưu xuống SharedPreferences của điện thoại.
 */
object ThresholdSettingsScreen {

    fun build(
        ctx: Context,
        current: AlertThresholds,
        onSave: (AlertThresholds) -> Unit,
        onBack: () -> Unit,
        onError: (String) -> Unit
    ): View {
        var useAsian = current.useAsianBmi
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)

        card.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Ngưỡng an toàn sức khỏe",
                "Hệ thống sẽ phát cảnh báo ngay khi chỉ số nhập tay hoặc từ ESP32 vượt ngoài các ngưỡng này."
            )
        )

        val (maxSysBox, etMaxSys) = UiTheme.createLabeledInput(ctx, "Huyết áp tâm thu tối đa (mmHg)", "140", current.maxSystolic.toString(), InputType.TYPE_CLASS_NUMBER)
        val (maxDiaBox, etMaxDia) = UiTheme.createLabeledInput(ctx, "Huyết áp tâm trương tối đa (mmHg)", "90", current.maxDiastolic.toString(), InputType.TYPE_CLASS_NUMBER)
        val (minSysBox, etMinSys) = UiTheme.createLabeledInput(ctx, "Huyết áp tâm thu tối thiểu (mmHg)", "90", current.minSystolic.toString(), InputType.TYPE_CLASS_NUMBER)
        val (minDiaBox, etMinDia) = UiTheme.createLabeledInput(ctx, "Huyết áp tâm trương tối thiểu (mmHg)", "60", current.minDiastolic.toString(), InputType.TYPE_CLASS_NUMBER)
        val (minPulseBox, etMinPulse) = UiTheme.createLabeledInput(ctx, "Nhịp tim tối thiểu (bpm)", "60", current.minPulse.toString(), InputType.TYPE_CLASS_NUMBER)
        val (maxPulseBox, etMaxPulse) = UiTheme.createLabeledInput(ctx, "Nhịp tim tối đa (bpm)", "100", current.maxPulse.toString(), InputType.TYPE_CLASS_NUMBER)

        val swRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 12))
            addView(TextView(ctx).apply {
                text = "Áp dụng chuẩn BMI Châu Á (Thừa cân ≥ 23.0, Béo phì ≥ 25.0)"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_PRIMARY)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Switch(ctx).apply {
                isChecked = useAsian
                setOnCheckedChangeListener { _, checked -> useAsian = checked }
            })
        }

        card.addView(maxSysBox)
        card.addView(maxDiaBox)
        card.addView(minSysBox)
        card.addView(minDiaBox)
        card.addView(minPulseBox)
        card.addView(maxPulseBox)
        card.addView(swRow)

        card.addView(UiTheme.createPrimaryButton(ctx, "Lưu cấu hình ngưỡng") {
            val maxSys = etMaxSys.text.toString().toIntOrNull()
            val maxDia = etMaxDia.text.toString().toIntOrNull()
            val minSys = etMinSys.text.toString().toIntOrNull()
            val minDia = etMinDia.text.toString().toIntOrNull()
            val minP = etMinPulse.text.toString().toIntOrNull()
            val maxP = etMaxPulse.text.toString().toIntOrNull()

            if (maxSys == null || maxDia == null || minSys == null || minDia == null || minP == null || maxP == null) {
                onError("Vui lòng nhập đầy đủ số nguyên hợp lệ.")
                return@createPrimaryButton
            }
            if (minSys >= maxSys || minDia >= maxDia || minP >= maxP) {
                onError("Ngưỡng tối thiểu phải nhỏ hơn ngưỡng tối đa.")
                return@createPrimaryButton
            }
            onSave(AlertThresholds(maxSys, maxDia, minSys, minDia, minP, maxP, useAsian))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
        })

        card.addView(UiTheme.createSecondaryButton(ctx, "Đặt lại chuẩn y tế mặc định (140/90 · 60-100)") {
            onSave(AlertThresholds())
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
        })

        card.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại") { onBack() })
        root.addView(card)
        return root
    }
}
