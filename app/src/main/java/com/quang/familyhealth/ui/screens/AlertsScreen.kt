package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Thông báo & Cảnh báo sức khỏe (Nguyễn Cao Quốc Huy).
 * Tự động lọc các số đo vượt ngưỡng theo cấu hình [AlertThresholds] và dẫn vào chi tiết lời khuyên.
 */
object AlertsScreen {

    fun build(
        ctx: Context,
        members: List<Member>,
        selectedMember: Member,
        measurements: List<Measurement>,
        thresholds: AlertThresholds,
        alertsRead: Boolean,
        onMarkAllRead: () -> Unit,
        onSelectAlert: (Long) -> Unit,
        onOpenThresholds: () -> Unit,
        onOpenGuide: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        val alerts = measurements.filter { it.isAlert(thresholds) }
        val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Cảnh báo & cập nhật", "${alerts.size} chỉ số cần chú ý").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (alerts.isNotEmpty()) {
                addView(TextView(ctx).apply {
                    text = if (alertsRead) "✓ Đã đọc" else "Đánh dấu đã đọc"
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (alertsRead) UiTheme.GREEN else UiTheme.BLUE)
                    isClickable = true
                    setOnClickListener { onMarkAllRead() }
                })
            }
        }
        card.addView(head)

        if (alerts.isEmpty()) {
            card.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    "✓ Tất cả chỉ số đo gần đây đều nằm trong ngưỡng bình thường.",
                    UiTheme.GREEN_LIGHT,
                    UiTheme.GREEN,
                    UiTheme.GREEN_BORDER
                )
            )
        } else {
            val memberMap = members.associateBy { it.id }
            alerts.forEachIndexed { idx, r ->
                if (idx > 0) card.addView(UiTheme.createDivider(ctx))
                val name = memberMap[r.memberId]?.name ?: "Thành viên"
                val reason = buildString {
                    if (r.systolic >= thresholds.maxSystolic || r.diastolic >= thresholds.maxDiastolic) append("Huyết áp cao ${r.systolic}/${r.diastolic} mmHg")
                    else if (r.systolic < thresholds.minSystolic || r.diastolic < thresholds.minDiastolic) append("Huyết áp thấp ${r.systolic}/${r.diastolic} mmHg")
                    if (r.pulse > thresholds.maxPulse || r.pulse < thresholds.minPulse) {
                        if (isNotEmpty()) append(" · ")
                        append("Nhịp tim ${r.pulse} bpm")
                    }
                }
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onSelectAlert(r.id) }

                    addView(UiTheme.createBadge(ctx, "!", UiTheme.ORANGE_LIGHT, UiTheme.ORANGE).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, 0, UiTheme.dp(ctx, 10), 0) }
                    })

                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = "Chỉ số cần chú ý · $name"
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "$reason. Hãy nghỉ ngơi và đo lại sau 15 phút."
                            textSize = 12.5f
                            setTextColor(UiTheme.TEXT_SECONDARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "${r.formattedDate()} ${r.formattedTime()} (${r.source})"
                            textSize = 11f
                            setTextColor(UiTheme.TEXT_MUTED)
                        })
                    }
                    addView(col)

                    if (!alertsRead) {
                        addView(UiTheme.createBadge(ctx, "Mới", UiTheme.BLUE_LIGHT, UiTheme.BLUE))
                    }
                }
                card.addView(row)
            }
        }

        // Thêm 1 thẻ nhắc BMI của thành viên đang chọn
        card.addView(UiTheme.createDivider(ctx))
        val latestW = measurements.firstOrNull { it.memberId == selectedMember.id }?.weight ?: selectedMember.weight
        val bmi = selectedMember.calcBmi(latestW)
        card.addView(
            UiTheme.createNoticeBox(
                ctx,
                "Chỉ số BMI của ${selectedMember.name}: ${String.format(Locale.US, "%.1f", bmi)} (${selectedMember.bmiLabel(bmi, thresholds.useAsianBmi)}). Duy trì theo dõi sức khỏe mỗi ngày.",
                UiTheme.BLUE_LIGHT,
                UiTheme.BLUE,
                UiTheme.BLUE_BORDER
            )
        )
        root.addView(card)

        val toolsCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(UiTheme.createPrimaryButton(ctx, "Cài đặt ngưỡng") { onOpenThresholds() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                }
            })
            addView(UiTheme.createSecondaryButton(ctx, "Cẩm nang y tế") { onOpenGuide() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        toolsCard.addView(btnRow)
        root.addView(toolsCard)

        // Ghi chú y tế
        root.addView(
            UiTheme.createNoticeBox(
                ctx,
                "Lưu ý y tế: Cảnh báo chỉ mang tính tham khảo. Hãy liên hệ bác sĩ nếu có dấu hiệu bất thường kéo dài.",
                UiTheme.ORANGE_LIGHT,
                UiTheme.ORANGE,
                UiTheme.ORANGE_BORDER
            )
        )
        return root
    }
}
