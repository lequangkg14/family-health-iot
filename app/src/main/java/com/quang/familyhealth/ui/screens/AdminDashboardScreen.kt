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
import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.AppScreen
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Tổng quan quản trị (chỉ dành cho vai trò Admin).
 * Hiển thị 4 thẻ thống kê, danh sách sức khỏe từng thành viên và lối tắt Quản trị nhanh.
 */
object AdminDashboardScreen {

    fun build(
        ctx: Context,
        ownMemberId: Long = -1L,
        members: List<Member>,
        measurements: List<Measurement>,
        accounts: List<Account>,
        devices: List<Device>,
        now: Long,
        onOpenDeviceModal: () -> Unit,
        onSelectMemberCharts: (Long) -> Unit,
        onNavigate: (AppScreen) -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Banner nổi bật + nút Ghi chỉ số sức khỏe giống bên thành viên
        val banner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#3B84FF"), Color.parseColor("#2463EB"))
            ).apply {
                cornerRadius = UiTheme.dp(ctx, 16).toFloat()
            }
            val p = UiTheme.dp(ctx, 16)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 12)) }

            addView(TextView(ctx).apply {
                text = "QUẢN TRỊ SỨC KHỎE GIA ĐÌNH"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#D8E8FF"))
                setPadding(0, 0, 0, UiTheme.dp(ctx, 8))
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
                setOnClickListener { onNavigate(AppScreen.RECORD) }
            })
        }
        root.addView(banner)

        val onlineCount = devices.count { it.isOnline(now) }

        // Lưới 2x2 hiển thị 4 chỉ số thống kê tổng quan
        fun statCard(value: String, label: String, accent: Int, bg: Int, target: AppScreen? = null): LinearLayout {
            return UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 10).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 10))
                }
                if (target != null) {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onNavigate(target) }
                }
                addView(UiTheme.createBadge(ctx, label, bg, accent))
                addView(TextView(ctx).apply {
                    text = value
                    textSize = 24f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    setPadding(0, UiTheme.dp(ctx, 8), 0, 0)
                })
            }
        }

        val row1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statCard("${members.size}", "Thành viên", UiTheme.BLUE, UiTheme.BLUE_LIGHT, AppScreen.MEMBERS))
            addView(statCard("${measurements.size}", "Lượt đo", UiTheme.GREEN, UiTheme.GREEN_LIGHT, AppScreen.HISTORY))
        }
        val row2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statCard("${accounts.size}", "Tài khoản", UiTheme.PURPLE, UiTheme.PURPLE_LIGHT, AppScreen.ACCOUNTS))
            addView(statCard("$onlineCount/${devices.size}", "Thiết bị online", UiTheme.ORANGE, UiTheme.ORANGE_LIGHT))
        }
        root.addView(row1)
        root.addView(row2)

        // Lối tắt Quản trị nhanh
        val quickCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        quickCard.addView(UiTheme.createSectionHeader(ctx, "Quản trị nhanh", "Truy cập nhanh các chức năng dành cho Admin"))

        fun quickRow(title: String, sub: String, badge: String, bg: Int, fg: Int, target: AppScreen): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 10), 0, UiTheme.dp(ctx, 10))
                isClickable = true
                isFocusable = true
                setOnClickListener { onNavigate(target) }

                addView(UiTheme.createBadge(ctx, badge, bg, fg).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, UiTheme.dp(ctx, 12), 0) }
                })

                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(ctx).apply {
                        text = title
                        textSize = 14f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(UiTheme.TEXT_PRIMARY)
                    })
                    addView(TextView(ctx).apply {
                        text = sub
                        textSize = 12f
                        setTextColor(UiTheme.TEXT_SECONDARY)
                    })
                }
                addView(col)
                addView(TextView(ctx).apply {
                    text = "›"
                    textSize = 20f
                    setTextColor(UiTheme.TEXT_MUTED)
                })
            }
        }

        val activeAccs = accounts.count { it.active }
        val alertCount = measurements.count { it.isAlert() }
        quickCard.addView(quickRow("Quản lý tài khoản User & phân quyền", "$activeAccs tài khoản đang hoạt động", "RBAC", UiTheme.PURPLE_LIGHT, UiTheme.PURPLE, AppScreen.ACCOUNTS))
        quickCard.addView(UiTheme.createDivider(ctx))
        quickCard.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 10), 0, UiTheme.dp(ctx, 10))
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpenDeviceModal() }
            addView(UiTheme.createBadge(ctx, "ESP32", UiTheme.BLUE_LIGHT, UiTheme.BLUE).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, UiTheme.dp(ctx, 12), 0) }
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(ctx).apply {
                    text = "Kết nối thiết bị IoT (ESP32)"
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                })
                addView(TextView(ctx).apply {
                    text = "Chạm để kết nối trực tiếp ESP32 cho gia đình"
                    textSize = 12f
                    setTextColor(UiTheme.TEXT_SECONDARY)
                })
            }
            addView(col)
            addView(TextView(ctx).apply {
                text = "›"
                textSize = 20f
                setTextColor(UiTheme.TEXT_MUTED)
            })
        })
        quickCard.addView(UiTheme.createDivider(ctx))
        quickCard.addView(quickRow("Thông báo & Cảnh báo", "$alertCount chỉ số vượt ngưỡng cần chú ý", "!", UiTheme.ORANGE_LIGHT, UiTheme.ORANGE, AppScreen.ALERTS))
        quickCard.addView(UiTheme.createDivider(ctx))
        quickCard.addView(quickRow("Tổng quan sức khỏe", "Xem thẻ BMI, huyết áp, nhịp tim chi tiết", "HOME", UiTheme.BLUE_LIGHT, UiTheme.BLUE, AppScreen.HOME))
        quickCard.addView(UiTheme.createDivider(ctx))
        quickCard.addView(quickRow("Lịch sử đo gia đình", "Xem và xuất dữ liệu CSV toàn gia đình", "CSV", UiTheme.GREEN_LIGHT, UiTheme.GREEN, AppScreen.HISTORY))
        root.addView(quickCard)

        // Danh sách sức khỏe từng thành viên
        val membersCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Sức khỏe gia đình", "Cập nhật gần nhất của từng thành viên").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = "Quản lý →"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.BLUE)
                isClickable = true
                setOnClickListener { onNavigate(AppScreen.MEMBERS) }
            })
        }
        membersCard.addView(head)

        members.forEachIndexed { idx, m ->
            if (idx > 0) membersCard.addView(UiTheme.createDivider(ctx))
            val rec = measurements.firstOrNull { it.memberId == m.id }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                isClickable = true
                isFocusable = true
                setOnClickListener { onSelectMemberCharts(m.id) }

                addView(AvatarView.create(ctx, m.name, m.avatar, 36, m.avatarBase64).apply {
                    (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 10), 0)
                })
                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(ctx).apply {
                        text = if (m.id == ownMemberId) "Tôi" else m.name
                        textSize = 14f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(UiTheme.TEXT_PRIMARY)
                    })
                    addView(TextView(ctx).apply {
                        text = if (rec != null) "Đo ngày ${rec.formattedDate()}" else "Chưa có dữ liệu"
                        textSize = 11.5f
                        setTextColor(UiTheme.TEXT_MUTED)
                    })
                }
                addView(col)
                addView(TextView(ctx).apply {
                    text = if (rec != null) "${rec.systolic}/${rec.diastolic} mmHg" else "-/-"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (rec?.isAlert() == true) UiTheme.RED else UiTheme.TEXT_PRIMARY)
                })
            }
            membersCard.addView(row)
        }
        root.addView(membersCard)

        return root
    }
}
