package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Thống kê tổng hợp chỉ số sức khỏe (Trần Phúc Thịnh).
 * Tính Min, Max và Trung bình (Avg) cho Cân nặng, BMI, Huyết áp và Nhịp tim trong 7 / 14 / 30 ngày.
 */
object HealthStatsScreen {

    fun build(
        ctx: Context,
        selectedMember: Member,
        measurements: List<Measurement>,
        currentDays: Int,
        now: Long,
        onChangeDays: (Int) -> Unit,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val topCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        topCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Thống kê chỉ số (${selectedMember.name})",
                "Tổng hợp giá trị thấp nhất, cao nhất và trung bình theo chu kỳ."
            )
        )

        val daysRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (d in listOf(7, 14, 30)) {
            val active = d == currentDays
            daysRow.addView(TextView(ctx).apply {
                text = "$d ngày"
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                background = UiTheme.roundedBg(
                    if (active) UiTheme.BLUE else UiTheme.CHIP_BG,
                    8,
                    if (active) null else UiTheme.BORDER,
                    1,
                    ctx
                )
                setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(UiTheme.dp(ctx, 3), 0, UiTheme.dp(ctx, 3), 0)
                }
                isClickable = true
                setOnClickListener { onChangeDays(d) }
            })
        }
        topCard.addView(daysRow)
        root.addView(topCard)

        val start = now - currentDays * 86_400_000L
        val records = measurements.filter {
            it.memberId == selectedMember.id && it.timestamp in start..(now + 60_000L)
        }

        val statsCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        if (records.isEmpty()) {
            statsCard.addView(TextView(ctx).apply {
                text = "Chưa có lượt đo nào trong $currentDays ngày gần đây."
                textSize = 13.5f
                setTextColor(UiTheme.TEXT_MUTED)
            })
        } else {
            fun statBlock(title: String, minVal: String, avgVal: String, maxVal: String, unit: String) {
                statsCard.addView(TextView(ctx).apply {
                    text = "$title ($unit)"
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    setPadding(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 6))
                })
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
                    fun cell(label: String, v: String, color: Int): LinearLayout {
                        return LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            background = UiTheme.roundedBg(UiTheme.SURFACE_SUBTLE, 9, UiTheme.BORDER, 1, ctx)
                            setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(UiTheme.dp(ctx, 3), 0, UiTheme.dp(ctx, 3), 0)
                            }
                            addView(TextView(ctx).apply { text = label; textSize = 11f; setTextColor(UiTheme.TEXT_MUTED) })
                            addView(TextView(ctx).apply {
                                text = v; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(color)
                            })
                        }
                    }
                    addView(cell("Thấp nhất", minVal, UiTheme.BLUE))
                    addView(cell("Trung bình", avgVal, UiTheme.GREEN))
                    addView(cell("Cao nhất", maxVal, UiTheme.ORANGE))
                }
                statsCard.addView(row)
                statsCard.addView(UiTheme.createDivider(ctx))
            }

            val weights = records.map { it.weight }
            val bmis = records.map { selectedMember.calcBmi(it.weight) }
            val sysList = records.map { it.systolic }
            val diaList = records.map { it.diastolic }
            val pulses = records.map { it.pulse }

            statBlock(
                "Cân nặng",
                String.format(Locale.US, "%.1f", weights.min()),
                String.format(Locale.US, "%.1f", weights.average()),
                String.format(Locale.US, "%.1f", weights.max()),
                "kg"
            )
            statBlock(
                "Chỉ số BMI",
                String.format(Locale.US, "%.1f", bmis.min()),
                String.format(Locale.US, "%.1f", bmis.average()),
                String.format(Locale.US, "%.1f", bmis.max()),
                "kg/m²"
            )
            statBlock(
                "Huyết áp tâm thu",
                "${sysList.min()}",
                "${sysList.average().toInt()}",
                "${sysList.max()}",
                "mmHg"
            )
            statBlock(
                "Huyết áp tâm trương",
                "${diaList.min()}",
                "${diaList.average().toInt()}",
                "${diaList.max()}",
                "mmHg"
            )
            statBlock(
                "Nhịp tim",
                "${pulses.min()}",
                "${pulses.average().toInt()}",
                "${pulses.max()}",
                "bpm"
            )
        }
        root.addView(statsCard)
        root.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại Biểu đồ") { onBack() })
        return root
    }
}
