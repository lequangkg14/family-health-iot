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
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Chi tiết lượt đo (Nguyễn Bá Duy).
 * Hiển thị đầy đủ thông số của một bản ghi lịch sử đo, tính BMI tại thời điểm đó,
 * đánh giá trạng thái từng chỉ số và cho phép đo lại hoặc xóa lượt đo (nếu có quyền).
 */
object MeasurementDetailScreen {

    fun build(
        ctx: Context,
        measurement: Measurement?,
        member: Member?,
        thresholds: AlertThresholds,
        canDelete: Boolean,
        onDelete: (Long) -> Unit,
        onMeasureAgain: () -> Unit,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        if (measurement == null) {
            val emptyCard = UiTheme.createCard(ctx)
            emptyCard.addView(TextView(ctx).apply {
                text = "Không tìm thấy thông tin lượt đo này."
                textSize = 14f
                setTextColor(UiTheme.TEXT_MUTED)
                setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
            })
            emptyCard.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại Lịch sử") { onBack() })
            root.addView(emptyCard)
            return root
        }

        val isIot = measurement.source.contains("IoT", true)
        val isAlert = measurement.isAlert(thresholds)

        val headCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(AvatarView.create(ctx, member?.name ?: "?", member?.avatar ?: 0, 44, member?.avatarBase64).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 12), 0)
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(ctx).apply {
                    text = member?.name ?: "Thành viên #${measurement.memberId}"
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                })
                addView(TextView(ctx).apply {
                    text = "Đo lúc ${measurement.formattedTime()} ngày ${measurement.formattedDate()}"
                    textSize = 12.5f
                    setTextColor(UiTheme.TEXT_SECONDARY)
                })
            }
            addView(col)
            addView(
                UiTheme.createBadge(
                    ctx,
                    measurement.source,
                    if (isIot) UiTheme.GREEN_LIGHT else UiTheme.BLUE_LIGHT,
                    if (isIot) UiTheme.GREEN else UiTheme.BLUE
                )
            )
        }
        headCard.addView(topRow)
        headCard.addView(UiTheme.createDivider(ctx))

        headCard.addView(
            UiTheme.createNoticeBox(
                ctx,
                if (isAlert) "⚠ Lượt đo này có chỉ số vượt ngưỡng an toàn."
                else "✓ Tất cả chỉ số sinh tồn trong lượt đo này đều bình thường.",
                if (isAlert) UiTheme.ORANGE_LIGHT else UiTheme.GREEN_LIGHT,
                if (isAlert) UiTheme.ORANGE else UiTheme.GREEN,
                if (isAlert) UiTheme.ORANGE_BORDER else UiTheme.GREEN_BORDER
            )
        )
        root.addView(headCard)

        val detailCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        detailCard.addView(UiTheme.createSectionHeader(ctx, "Thông số chi tiết", "Mã bản ghi #${measurement.id}"))

        fun detailRow(label: String, value: String, status: String, warn: Boolean = false) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                val left = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(ctx).apply {
                        text = label; textSize = 12f; setTextColor(UiTheme.TEXT_SECONDARY)
                    })
                    addView(TextView(ctx).apply {
                        text = value; textSize = 16f; setTypeface(null, Typeface.BOLD)
                        setTextColor(if (warn) UiTheme.RED else UiTheme.TEXT_PRIMARY)
                    })
                }
                addView(left)
                addView(
                    UiTheme.createBadge(
                        ctx,
                        status,
                        if (warn) UiTheme.RED_LIGHT else UiTheme.GREEN_LIGHT,
                        if (warn) UiTheme.RED else UiTheme.GREEN
                    )
                )
            }
            detailCard.addView(row)
            detailCard.addView(UiTheme.createDivider(ctx))
        }

        val bmiVal = member?.calcBmi(measurement.weight) ?: 0.0
        val bmiStatus = member?.bmiLabel(bmiVal, thresholds.useAsianBmi) ?: "—"
        detailRow("Cân nặng", "${measurement.weight} kg", "Ghi nhận", false)
        if (member != null) {
            detailRow(
                "Chỉ số BMI (chiều cao ${member.height.toInt()} cm)",
                "${String.format(Locale.US, "%.1f", bmiVal)} kg/m²",
                bmiStatus,
                bmiVal !in 18.5..(if (thresholds.useAsianBmi) 22.9 else 24.9)
            )
        }
        val bpWarn = measurement.systolic >= thresholds.maxSystolic ||
            measurement.diastolic >= thresholds.maxDiastolic ||
            measurement.systolic < thresholds.minSystolic ||
            measurement.diastolic < thresholds.minDiastolic
        detailRow(
            "Huyết áp (Tâm thu / Tâm trương)",
            "${measurement.systolic}/${measurement.diastolic} mmHg",
            if (bpWarn) "Vượt ngưỡng" else "Bình thường",
            bpWarn
        )
        val pulseWarn = measurement.pulse > thresholds.maxPulse || measurement.pulse < thresholds.minPulse
        detailRow(
            "Nhịp tim",
            "${measurement.pulse} bpm",
            if (pulseWarn) "Ngoài ngưỡng" else "Bình thường",
            pulseWarn
        )
        root.addView(detailCard)

        val actCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
        actCard.addView(UiTheme.createPrimaryButton(ctx, "+ Đo & ghi chỉ số mới") { onMeasureAgain() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
        })
        if (canDelete) {
            actCard.addView(
                UiTheme.createSecondaryButton(
                    ctx,
                    "Xóa lượt đo này",
                    textColor = UiTheme.RED,
                    borderColor = UiTheme.RED_BORDER,
                    bgColor = UiTheme.RED_LIGHT
                ) { onDelete(measurement.id) }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
                }
            )
        }
        actCard.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại Lịch sử") { onBack() })
        root.addView(actCard)

        return root
    }
}
