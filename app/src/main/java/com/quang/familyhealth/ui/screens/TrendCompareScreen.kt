package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình So sánh xu hướng (Trần Phúc Thịnh).
 * - So sánh chi tiết 2 lần đo gần nhất của thành viên đang chọn (▲ Tăng / ▼ Giảm / ● Ổn định).
 * - So sánh chỉ số hiện tại giữa 2 thành viên trong gia đình (khi có >= 2 thành viên).
 */
object TrendCompareScreen {

    fun build(
        ctx: Context,
        visibleMembers: List<Member>,
        selectedMember: Member,
        measurements: List<Measurement>,
        onSelectMember: (Long) -> Unit,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        if (visibleMembers.size > 1) {
            val selCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(ctx).apply {
                    text = "Thành viên:"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_SECONDARY)
                    setPadding(0, 0, UiTheme.dp(ctx, 8), 0)
                })
                addView(Spinner(ctx).apply {
                    adapter = UiTheme.createSpinnerAdapter(ctx, visibleMembers.map { it.name })
                    setSelection(visibleMembers.indexOfFirst { it.id == selectedMember.id }.coerceAtLeast(0), false)
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                            val m = visibleMembers.getOrNull(pos) ?: return
                            if (m.id != selectedMember.id) onSelectMember(m.id)
                        }
                        override fun onNothingSelected(p: AdapterView<*>?) {}
                    }
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
            }
            selCard.addView(row)
            root.addView(selCard)
        }

        // 1. So sánh 2 lần đo gần nhất
        val memberRecs = measurements.filter { it.memberId == selectedMember.id }.sortedByDescending { it.timestamp }
        val compareCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        compareCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "So sánh 2 lần đo gần nhất (${selectedMember.name})",
                "Nhận biết nhanh xu hướng tăng hoặc giảm giữa 2 lần đo liên tiếp"
            )
        )

        if (memberRecs.size < 2) {
            compareCard.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    "Cần ít nhất 2 lượt đo của ${selectedMember.name} để so sánh xu hướng tăng/giảm.",
                    UiTheme.BLUE_LIGHT,
                    UiTheme.BLUE,
                    UiTheme.BLUE_BORDER
                )
            )
        } else {
            val newest = memberRecs[0]
            val prev = memberRecs[1]

            compareCard.addView(TextView(ctx).apply {
                text = "Lần trước: ${prev.formattedDate()} ${prev.formattedTime()} (${prev.source})\n" +
                    "Gần nhất: ${newest.formattedDate()} ${newest.formattedTime()} (${newest.source})"
                textSize = 12.5f
                setTextColor(UiTheme.TEXT_SECONDARY)
                setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
            })

            fun trendRow(label: String, prevStr: String, newStr: String, diff: Double, unit: String, decimals: Int = 1) {
                val arrow = when {
                    diff > 0.05 -> "▲ Tăng +${if (decimals == 0) diff.toInt() else String.format(Locale.US, "%.1f", diff)} $unit"
                    diff < -0.05 -> "▼ Giảm ${if (decimals == 0) diff.toInt() else String.format(Locale.US, "%.1f", diff)} $unit"
                    else -> "● Ổn định (0 $unit)"
                }
                val color = when {
                    diff > 0.05 -> UiTheme.ORANGE
                    diff < -0.05 -> UiTheme.GREEN
                    else -> UiTheme.BLUE
                }
                val bg = when {
                    diff > 0.05 -> UiTheme.ORANGE_LIGHT
                    diff < -0.05 -> UiTheme.GREEN_LIGHT
                    else -> UiTheme.BLUE_LIGHT
                }
                val r = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = label; textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "$prevStr  →  $newStr $unit"; textSize = 12.5f; setTextColor(UiTheme.TEXT_SECONDARY)
                        })
                    }
                    addView(col)
                    addView(UiTheme.createBadge(ctx, arrow, bg, color))
                }
                compareCard.addView(r)
                compareCard.addView(UiTheme.createDivider(ctx))
            }

            val bmiPrev = selectedMember.calcBmi(prev.weight)
            val bmiNew = selectedMember.calcBmi(newest.weight)
            trendRow("Cân nặng", "${prev.weight}", "${newest.weight}", newest.weight - prev.weight, "kg", 1)
            trendRow(
                "Chỉ số BMI",
                String.format(Locale.US, "%.1f", bmiPrev),
                String.format(Locale.US, "%.1f", bmiNew),
                bmiNew - bmiPrev,
                "kg/m²",
                1
            )
            trendRow("Huyết áp tâm thu", "${prev.systolic}", "${newest.systolic}", (newest.systolic - prev.systolic).toDouble(), "mmHg", 0)
            trendRow("Huyết áp tâm trương", "${prev.diastolic}", "${newest.diastolic}", (newest.diastolic - prev.diastolic).toDouble(), "mmHg", 0)
            trendRow("Nhịp tim", "${prev.pulse}", "${newest.pulse}", (newest.pulse - prev.pulse).toDouble(), "bpm", 0)
        }
        root.addView(compareCard)

        root.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại Biểu đồ") { onBack() })
        return root
    }
}
