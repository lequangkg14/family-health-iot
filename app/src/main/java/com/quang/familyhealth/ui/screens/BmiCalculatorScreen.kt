package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale
import kotlin.math.pow

/**
 * Màn hình Công cụ tính nhanh BMI & Cân nặng lý tưởng (Nguyễn Bá Duy).
 * Tính theo chuẩn WHO Quốc tế.
 */
object BmiCalculatorScreen {

    fun build(
        ctx: Context,
        selectedMember: Member,
        useAsianBmiDefault: Boolean,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)

        card.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Công cụ tính BMI & Cân nặng chuẩn",
                "Công thức: BMI = Cân nặng (kg) / [Chiều cao (m)]²"
            )
        )

        val (wBox, etWeight) = UiTheme.createLabeledInput(
            ctx,
            "Cân nặng (kg)",
            "65.5",
            if (selectedMember.weight > 0.0) selectedMember.weight.toString() else "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val (hBox, etHeight) = UiTheme.createLabeledInput(
            ctx,
            "Chiều cao (cm)",
            "170",
            if (selectedMember.height > 0.0) selectedMember.height.toInt().toString() else "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val resultTitle = TextView(ctx).apply {
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiTheme.BLUE)
        }
        val resultDetail = TextView(ctx).apply {
            textSize = 13.5f
            setTextColor(UiTheme.TEXT_PRIMARY)
            setPadding(0, UiTheme.dp(ctx, 4), 0, 0)
        }
        val resultBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.roundedBg(UiTheme.BLUE_LIGHT, 12, UiTheme.BLUE_BORDER, 1, ctx)
            setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 12)) }
            addView(resultTitle)
            addView(resultDetail)
        }

        fun recalc() {
            val w = etWeight.text.toString().toDoubleOrNull()
            val h = etHeight.text.toString().toDoubleOrNull()
            if (w == null || h == null || w <= 0 || h < 50) {
                resultTitle.text = "— kg/m²"
                resultDetail.text = "Nhập cân nặng và chiều cao hợp lệ (>= 50 cm) để xem kết quả."
                return
            }
            val m = h / 100.0
            val bmi = w / m.pow(2.0)
            val overweight = 25.0
            val obese = 30.0
            val label = when {
                bmi < 18.5 -> "Thiếu cân"
                bmi < overweight -> "Bình thường"
                bmi < obese -> "Thừa cân"
                else -> "Béo phì"
            }
            val target22 = 22.0 * m * m
            resultTitle.text = "${String.format(Locale.US, "%.1f", bmi)} · $label"
            resultDetail.text = "Cân nặng lý tưởng: ${String.format(Locale.US, "%.1f", target22)} kg"
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { recalc() }
            override fun afterTextChanged(s: Editable?) {}
        }
        etWeight.addTextChangedListener(watcher)
        etHeight.addTextChangedListener(watcher)

        card.addView(wBox)
        card.addView(hBox)
        card.addView(resultBox)
        recalc()

        card.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại") { onBack() })
        root.addView(card)
        return root
    }
}
