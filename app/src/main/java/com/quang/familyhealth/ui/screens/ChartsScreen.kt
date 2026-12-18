package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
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
import com.quang.familyhealth.ui.components.HealthChartView
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Biểu đồ sức khỏe.
 * Cho phép chọn thành viên, chọn loại chỉ số (BMI, Huyết áp, Nhịp tim) và khoảng thời gian (7, 14, 30 ngày),
 * vẽ đồ thị bằng Canvas thuần Kotlin và hiển thị phân tích BMI chi tiết.
 */
object ChartsScreen {

    fun build(
        ctx: Context,
        ownMemberId: Long = -1L,
        visibleMembers: List<Member>,
        selectedMember: Member,
        measurements: List<Measurement>,
        currentMetric: String,
        currentDays: Int,
        now: Long,
        onSelectMember: (Long) -> Unit,
        onChangeMetric: (String) -> Unit,
        onChangeDays: (Int) -> Unit,
        onOpenCompare: () -> Unit,
        onOpenStats: () -> Unit
    ): View {
        fun displayName(m: Member) = if (m.id == ownMemberId) "Tôi" else m.name
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Bộ chọn thành viên + khoảng thời gian
        val controlCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
        if (visibleMembers.size > 1) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
                addView(TextView(ctx).apply {
                    text = "Thành viên:"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_SECONDARY)
                    setPadding(0, 0, UiTheme.dp(ctx, 8), 0)
                })
                addView(Spinner(ctx).apply {
                    adapter = UiTheme.createSpinnerAdapter(ctx, visibleMembers.map(::displayName))
                    setSelection(visibleMembers.indexOfFirst { it.id == selectedMember.id }.coerceAtLeast(0), false)
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                            val chosen = visibleMembers.getOrNull(pos) ?: return
                            if (chosen.id != selectedMember.id) onSelectMember(chosen.id)
                        }
                        override fun onNothingSelected(p: AdapterView<*>?) {}
                    }
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
            }
            controlCard.addView(row)
        }

        // Tabs chọn loại chỉ số
        val metricRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
        }
        for (m in listOf("BMI", "Huyết áp", "Nhịp tim")) {
            val active = m == currentMetric
            metricRow.addView(TextView(ctx).apply {
                text = m
                textSize = 13f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                background = UiTheme.roundedBg(
                    if (active) UiTheme.BLUE else UiTheme.CHIP_BG,
                    9,
                    if (active) null else UiTheme.BORDER,
                    1,
                    ctx
                )
                setPadding(0, UiTheme.dp(ctx, 9), 0, UiTheme.dp(ctx, 9))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(UiTheme.dp(ctx, 3), 0, UiTheme.dp(ctx, 3), 0)
                }
                isClickable = true
                setOnClickListener { onChangeMetric(m) }
            })
        }
        controlCard.addView(metricRow)

        // Tabs chọn số ngày
        val daysRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (d in listOf(7, 14, 30)) {
            val active = d == currentDays
            daysRow.addView(TextView(ctx).apply {
                text = "$d ngày"
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (active) UiTheme.BLUE else UiTheme.TEXT_SECONDARY)
                background = UiTheme.roundedBg(
                    if (active) UiTheme.BLUE_LIGHT else UiTheme.CARD_BG,
                    8,
                    if (active) UiTheme.BLUE else UiTheme.BORDER,
                    1,
                    ctx
                )
                setPadding(0, UiTheme.dp(ctx, 7), 0, UiTheme.dp(ctx, 7))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(UiTheme.dp(ctx, 3), 0, UiTheme.dp(ctx, 3), 0)
                }
                isClickable = true
                setOnClickListener { onChangeDays(d) }
            })
        }
        controlCard.addView(daysRow)
        root.addView(controlCard)

        // Thẻ vẽ biểu đồ
        val memberRecords = measurements.filter { it.memberId == selectedMember.id }
        val chartCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        chartCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Biểu đồ $currentMetric (${displayName(selectedMember)})",
                "Dữ liệu thực tế trong $currentDays ngày gần nhất"
            )
        )
        chartCard.addView(HealthChartView(ctx).apply {
            setData(currentMetric, currentDays, memberRecords, selectedMember.height, now)
        })

        // Chú thích màu sắc biểu đồ
        val legend = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, UiTheme.dp(ctx, 8), 0, 0)
            fun item(label: String, color: Int): TextView {
                return TextView(ctx).apply {
                    text = "● $label"
                    textSize = 11.5f
                    setTextColor(color)
                    setPadding(UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8), 0)
                }
            }
            if (currentMetric == "Huyết áp") {
                addView(item("Tâm thu", UiTheme.BLUE))
                addView(item("Tâm trương", UiTheme.GREEN))
            } else {
                addView(item("Xu hướng $currentMetric (Nhập tay & IoT)", UiTheme.BLUE))
            }
            addView(item("Vùng an toàn", Color.parseColor("#42B883")))
        }
        chartCard.addView(legend)

        val actRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 10), 0, 0)
            addView(UiTheme.createSecondaryButton(ctx, "So sánh xu hướng") { onOpenCompare() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                }
            })
            addView(UiTheme.createSecondaryButton(ctx, "Thống kê Min/Max/TB") { onOpenStats() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        chartCard.addView(actRow)
        root.addView(chartCard)

        // Khung phân tích chỉ số BMI
        val latestWeight = memberRecords.firstOrNull()?.weight ?: selectedMember.weight
        val bmi = selectedMember.calcBmi(latestWeight)
        val bmiStatus = selectedMember.bmiLabel(bmi)

        val insightCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        insightCard.addView(UiTheme.createSectionHeader(ctx, "Hiểu sức khỏe của bạn"))
        insightCard.addView(TextView(ctx).apply {
            text = "BMI hiện tại của ${displayName(selectedMember)} là ${String.format(Locale.US, "%.1f", bmi)} kg/m², thuộc nhóm $bmiStatus."
            textSize = 14f
            setTextColor(UiTheme.TEXT_PRIMARY)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
        })

        // Thanh thang đo BMI 4 màu
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 10))
            fun seg(colorHex: String, weight: Float): View = View(ctx).apply {
                setBackgroundColor(Color.parseColor(colorHex))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
            }
            addView(seg("#3B9CF6", 18f))
            addView(seg("#2FC58A", 32f))
            addView(seg("#F6B73C", 23f))
            addView(seg("#EF5B5B", 27f))
        }
        insightCard.addView(bar)

        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 10))
            for (txt in listOf("< 18.5\nThiếu cân", "18.5 - 24.9\nBình thường", "25 - 29.9\nThừa cân", "≥ 30\nBéo phì")) {
                addView(TextView(ctx).apply {
                    text = txt
                    textSize = 10.5f
                    gravity = Gravity.CENTER
                    setTextColor(UiTheme.TEXT_MUTED)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
            }
        }
        insightCard.addView(labels)
        insightCard.addView(TextView(ctx).apply {
            text = "Thông tin chỉ mang tính tham khảo, không thay thế tư vấn y tế chuyên sâu."
            textSize = 11.5f
            setTextColor(UiTheme.TEXT_MUTED)
        })
        root.addView(insightCard)

        return root
    }
}
