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
 * Màn hình Chi tiết hồ sơ & Lịch sử đo nhanh (Nguyễn Đình Vũ).
 * Cho phép xem ngay thông tin sức khỏe, BMI và danh sách các lượt đo (kèm nguồn Nhập tay / IoT)
 * từ kết quả tìm kiếm hoặc khi User được Admin cấp quyền xem thành viên gia đình.
 */
object MemberDetailScreen {

    fun build(
        ctx: Context,
        member: Member,
        measurements: List<Measurement>,
        thresholds: AlertThresholds,
        canEdit: Boolean,
        onEditProfile: () -> Unit,
        onViewCharts: () -> Unit,
        onSelectMeasurement: (Long) -> Unit,
        onViewAllHistory: () -> Unit,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val memberRecs = measurements.filter { it.memberId == member.id }
        val latest = memberRecs.firstOrNull()
        val weight = latest?.weight ?: member.weight
        val bmi = member.calcBmi(weight)
        val bmiStatus = member.bmiLabel(bmi, thresholds.useAsianBmi)

        val headCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(AvatarView.create(ctx, member.name, member.avatar, 52, member.avatarBase64).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 12), 0)
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(ctx).apply {
                    text = member.name; textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.TEXT_PRIMARY)
                })
                addView(TextView(ctx).apply {
                    text = if (member.birth.isBlank()) {
                        "Chưa cập nhật ngày sinh · ${member.gender}"
                    } else {
                        "${member.age()} tuổi · ${member.gender} · Sinh ${member.birth}"
                    }
                    textSize = 12.5f; setTextColor(UiTheme.TEXT_SECONDARY)
                })
            }
            addView(col)
            if (latest?.isAlert(thresholds) == true) {
                addView(UiTheme.createBadge(ctx, "⚠ Cần chú ý", UiTheme.RED_LIGHT, UiTheme.RED))
            }
        }
        headCard.addView(topRow)
        headCard.addView(UiTheme.createDivider(ctx))

        val statsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 10))
            fun col(label: String, value: String): LinearLayout {
                return LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(ctx).apply { text = label; textSize = 11.5f; setTextColor(UiTheme.TEXT_MUTED) })
                    addView(TextView(ctx).apply {
                        text = value; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.TEXT_PRIMARY)
                    })
                }
            }
            addView(col("Chiều cao", if (member.height > 0.0) "${member.height.toInt()} cm" else "--"))
            addView(col("Cân nặng", if (weight > 0.0) "$weight kg" else "--"))
            addView(col("BMI ($bmiStatus)", if (bmi > 0.0) String.format(Locale.US, "%.1f", bmi) else "--"))
        }
        headCard.addView(statsRow)

        val actRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(UiTheme.createPrimaryButton(ctx, "Xem biểu đồ") { onViewCharts() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, if (canEdit) UiTheme.dp(ctx, 6) else 0, 0)
                }
            })
            if (canEdit) {
                addView(UiTheme.createSecondaryButton(ctx, "Chỉnh sửa hồ sơ") { onEditProfile() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
            }
        }
        headCard.addView(actRow)
        root.addView(headCard)

        val histCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        val histHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Lịch sử đo gần nhất", "${memberRecs.size} lượt đo").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = "Xem tất cả →"
                textSize = 12.5f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.BLUE)
                isClickable = true
                setOnClickListener { onViewAllHistory() }
            })
        }
        histCard.addView(histHead)

        val recent = memberRecs.take(8)
        if (recent.isEmpty()) {
            histCard.addView(TextView(ctx).apply {
                text = "Thành viên này chưa có lượt đo nào."
                textSize = 13f; setTextColor(UiTheme.TEXT_MUTED)
            })
        } else {
            recent.forEachIndexed { idx, r ->
                if (idx > 0) histCard.addView(UiTheme.createDivider(ctx))
                val isIot = r.source.contains("IoT", true)
                val warn = r.isAlert(thresholds)
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiTheme.dp(ctx, 7), 0, UiTheme.dp(ctx, 7))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onSelectMeasurement(r.id) }

                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = "${r.weight} kg · ${r.systolic}/${r.diastolic} mmHg · ${r.pulse} bpm"
                            textSize = 13.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(if (warn) UiTheme.RED else UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "${r.formattedDate()} ${r.formattedTime()}"
                            textSize = 11.5f
                            setTextColor(UiTheme.TEXT_MUTED)
                        })
                    }
                    addView(col)
                    addView(
                        UiTheme.createBadge(
                            ctx,
                            r.source,
                            if (isIot) UiTheme.GREEN_LIGHT else UiTheme.BLUE_LIGHT,
                            if (isIot) UiTheme.GREEN else UiTheme.BLUE
                        )
                    )
                }
                histCard.addView(row)
            }
        }
        root.addView(histCard)
        root.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại danh sách") { onBack() })
        return root
    }
}
