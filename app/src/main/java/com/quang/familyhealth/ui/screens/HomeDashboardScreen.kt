package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.AppScreen
import com.quang.familyhealth.model.Esp32Connection
import com.quang.familyhealth.model.FamilyRequest
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.DeviceCardView
import com.quang.familyhealth.ui.components.HealthChartView
import com.quang.familyhealth.ui.components.MetricCardView
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Tổng quan sức khỏe (Trang chủ).
 * Hiển thị lời chào, 3 thẻ chỉ số, cảnh báo gần đây, biểu đồ BMI,
 * thiết bị IoT và lịch sử đo gần đây.
 */
object HomeDashboardScreen {

    fun build(
        ctx: Context,
        accountName: String,
        isAdmin: Boolean,
        ownMemberId: Long = -1L,
        visibleMembers: List<Member>,
        selectedMember: Member,
        visibleMeasurements: List<Measurement>,
        connection: Esp32Connection,
        pendingInvites: List<FamilyRequest> = emptyList(),
        now: Long,
        onSelectMember: (Long) -> Unit,
        onOpenRecord: () -> Unit,
        onOpenDeviceModal: () -> Unit,
        onRespondInvite: (requestId: Long, accept: Boolean) -> Unit = { _, _ -> },
        onNavigate: (AppScreen) -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        pendingInvites.firstOrNull { it.direction == "USER_JOIN" }?.let { request ->
            root.addView(UiTheme.createNoticeBox(
                ctx, "Đã gửi yêu cầu tham gia ${request.familyCode}. Đang chờ chủ gia đình duyệt.",
                UiTheme.BLUE_LIGHT, UiTheme.BLUE, UiTheme.BLUE_BORDER
            ))
        }

        // Lời mời gia nhập gia đình (nếu có) hiện nổi bật ngay đầu Trang chủ của User
        for (inv in pendingInvites.filter { it.direction == "ADMIN_INVITE" }) {
            val invCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
            invCard.addView(
                UiTheme.createSectionHeader(
                    ctx,
                    "💌 Lời mời vào gia đình (${inv.familyCode})",
                    "${inv.adminName} mời bạn gia nhập gia đình."
                )
            )
            val btnRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(UiTheme.createPrimaryButton(ctx, "Chấp nhận") {
                    onRespondInvite(inv.id, true)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                    }
                })
                addView(
                    UiTheme.createSecondaryButton(
                        ctx, "Từ chối",
                        textColor = UiTheme.RED, borderColor = UiTheme.RED_BORDER, bgColor = UiTheme.RED_LIGHT
                    ) { onRespondInvite(inv.id, false) }
                )
            }
            invCard.addView(btnRow)
            root.addView(invCard)
        }

        // 1. Banner chào mừng màu xanh gradient
        val banner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#3B84FF"), Color.parseColor("#2463EB"))
            ).apply {
                cornerRadius = UiTheme.dp(ctx, 16).toFloat()
            }
            val p = UiTheme.dp(ctx, 18)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 14)) }

            addView(TextView(ctx).apply {
                text = "CÙNG NHAU KHỎE MẠNH HƠN"
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#D8E8FF"))
            })
            addView(TextView(ctx).apply {
                text = "Xin chào, $accountName"
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 4))
            })
            addView(TextView(ctx).apply {
                text = "Hôm nay, bạn đã kiểm tra chỉ số sức khỏe chưa?"
                textSize = 13f
                setTextColor(Color.parseColor("#E6F0FF"))
                setPadding(0, 0, 0, UiTheme.dp(ctx, 12))
            })
            addView(TextView(ctx).apply {
                text = "+  Đo / Ghi chỉ số sức khỏe ngay  →"
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1D4ED8"))
                gravity = Gravity.CENTER
                background = UiTheme.roundedBg(Color.WHITE, 12, Color.parseColor("#DBEAFE"), 1, ctx)
                setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14))
                elevation = UiTheme.dp(ctx, 4).toFloat()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                isClickable = true
                isFocusable = true
                setOnClickListener { onOpenRecord() }
            })
        }
        root.addView(banner)

        // 2. Chỉ hiển thị các chỉ số của bản thân ở Trang chủ
        val ownMember = visibleMembers.find { it.id == ownMemberId } ?: selectedMember
        val memberMeasurements = visibleMeasurements.filter { it.memberId == ownMember.id }
        val latest = memberMeasurements.firstOrNull()
        val weight = latest?.weight ?: ownMember.weight
        val bmiVal = ownMember.calcBmi(weight)
        val hasBmi = bmiVal > 0.0
        val bmiText = if (hasBmi) String.format(Locale.US, "%.1f", bmiVal) else "-/-"
        val bmiStatus = if (hasBmi) ownMember.bmiLabel(bmiVal) else "Chưa đo"
        val sys = latest?.systolic
        val dia = latest?.diastolic
        val pulse = latest?.pulse

        root.addView(
            MetricCardView.create(
                ctx,
                title = "Chỉ số BMI",
                value = bmiText,
                unit = if (hasBmi) "kg/m²" else "",
                status = bmiStatus,
                accentColor = when {
                    !hasBmi -> UiTheme.TEXT_MUTED
                    bmiVal in 18.5..24.9 -> UiTheme.GREEN
                    else -> UiTheme.ORANGE
                },
                badgeBgColor = when {
                    !hasBmi -> UiTheme.CHIP_BG
                    bmiVal in 18.5..24.9 -> UiTheme.GREEN_LIGHT
                    else -> UiTheme.ORANGE_LIGHT
                },
                trendNote = if (hasBmi) {
                    "Cân nặng gần nhất: $weight kg · Chiều cao: ${ownMember.height.toInt()} cm"
                } else {
                    "Chưa có chiều cao/cân nặng · Cập nhật ở Hồ sơ hoặc Ghi chỉ số"
                },
                sparkPoints = if (hasBmi) {
                    memberMeasurements.take(7).reversed().map { ownMember.calcBmi(it.weight).toFloat() }
                        .filter { it > 0f }
                } else emptyList()
            )
        )

        root.addView(
            MetricCardView.create(
                ctx,
                title = "Huyết áp",
                value = if (sys != null && dia != null) "$sys/$dia" else "-/-",
                unit = if (sys != null && dia != null) "mmHg" else "",
                status = when {
                    sys == null || dia == null -> "Chưa đo"
                    sys >= 140 || dia >= 90 -> "Cao"
                    else -> "Tốt"
                },
                accentColor = when {
                    sys == null || dia == null -> UiTheme.TEXT_MUTED
                    sys >= 140 || dia >= 90 -> UiTheme.RED
                    else -> UiTheme.BLUE
                },
                badgeBgColor = when {
                    sys == null || dia == null -> UiTheme.CHIP_BG
                    sys >= 140 || dia >= 90 -> UiTheme.RED_LIGHT
                    else -> UiTheme.BLUE_LIGHT
                },
                trendNote = if (latest != null) "Đo ${latest.formattedDate()} (${latest.source})" else "Chưa có lượt đo huyết áp",
                sparkPoints = memberMeasurements.take(7).reversed().map { it.systolic.toFloat() }
            )
        )

        root.addView(
            MetricCardView.create(
                ctx,
                title = "Nhịp tim",
                value = pulse?.toString() ?: "-/-",
                unit = if (pulse != null) "bpm" else "",
                status = when {
                    pulse == null -> "Chưa đo"
                    pulse in 60..100 -> "Bình thường"
                    else -> "Ngoài ngưỡng"
                },
                accentColor = when {
                    pulse == null -> UiTheme.TEXT_MUTED
                    pulse in 60..100 -> UiTheme.PURPLE
                    else -> UiTheme.RED
                },
                badgeBgColor = when {
                    pulse == null -> UiTheme.CHIP_BG
                    pulse in 60..100 -> UiTheme.PURPLE_LIGHT
                    else -> UiTheme.RED_LIGHT
                },
                trendNote = if (pulse != null) "Nhịp tim lúc nghỉ ngơi (ngưỡng 60 - 100 bpm)" else "Chưa có lượt đo nhịp tim",
                sparkPoints = memberMeasurements.take(7).reversed().map { it.pulse.toFloat() }
            )
        )

        // 3. Cảnh báo gần nhất của bản thân
        val alerts = memberMeasurements.filter { it.isAlert() }
        val alertCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        val alertHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Cảnh báo gần đây").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = "Xem tất cả →"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.BLUE)
                isClickable = true
                setOnClickListener { onNavigate(AppScreen.ALERTS) }
            })
        }
        alertCard.addView(alertHead)

        if (alerts.isNotEmpty()) {
            val topAlert = alerts.first()
            alertCard.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    "⚠ Tôi: Huyết áp ${topAlert.systolic}/${topAlert.diastolic} mmHg · Nhịp tim ${topAlert.pulse} bpm (${topAlert.formattedDate()})",
                    UiTheme.ORANGE_LIGHT,
                    UiTheme.ORANGE,
                    UiTheme.ORANGE_BORDER
                )
            )
        } else {
            alertCard.addView(TextView(ctx).apply {
                text = "Không có chỉ số vượt ngưỡng."
                textSize = 13f
                setTextColor(UiTheme.TEXT_MUTED)
            })
        }
        root.addView(alertCard)

        // 4. Biểu đồ xu hướng 7 ngày gần đây
        val chartCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        val chartHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Xu hướng BMI (7 ngày)", "Chấm xanh lá là dữ liệu từ IoT").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = "Chi tiết →"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.BLUE)
                isClickable = true
                setOnClickListener { onNavigate(AppScreen.CHARTS) }
            })
        }
        chartCard.addView(chartHead)
        chartCard.addView(HealthChartView(ctx).apply {
            setData("BMI", 7, memberMeasurements, ownMember.height, now)
        })
        root.addView(chartCard)

        // 5. Thẻ Thiết bị IoT
        root.addView(DeviceCardView.create(ctx, connection, onOpenDeviceModal))

        // 6. Lịch sử đo gần đây của bản thân (3 dòng mới nhất)
        val histCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        val histHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Lịch sử đo gần đây").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = "Xem tất cả →"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.BLUE)
                isClickable = true
                setOnClickListener { onNavigate(AppScreen.HISTORY) }
            })
        }
        histCard.addView(histHead)

        val recent = memberMeasurements.take(3)
        if (recent.isEmpty()) {
            histCard.addView(TextView(ctx).apply {
                text = "Chưa có dữ liệu. Hãy bấm 'Đo / Ghi chỉ số sức khỏe ngay' để lưu lần đo đầu tiên."
                textSize = 13f
                setTextColor(UiTheme.TEXT_MUTED)
            })
        } else {
            recent.forEachIndexed { idx, r ->
                if (idx > 0) histCard.addView(UiTheme.createDivider(ctx))
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 6))

                    val left = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = "Tôi · ${r.weight} kg · ${r.pulse} bpm"
                            textSize = 13.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "${r.formattedDate()} ${r.formattedTime()} · Huyết áp ${r.systolic}/${r.diastolic} mmHg"
                            textSize = 11.5f
                            setTextColor(UiTheme.TEXT_SECONDARY)
                        })
                    }
                    addView(left)
                    val isIot = r.source.contains("IoT", true)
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

        if (isAdmin && visibleMembers.size > 1) {
            root.addView(
                UiTheme.createSecondaryButton(ctx, "Quản lý hồ sơ gia đình (${visibleMembers.size} thành viên)") {
                    onNavigate(AppScreen.MEMBERS)
                }
            )
        }

        return root
    }
}
