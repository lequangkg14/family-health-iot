package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.Esp32Connection
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.DeviceCardView
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Cá nhân / Cài đặt (tinh gọn, tách rõ Admin và Thành viên).
 * - Hiển thị vai trò, mã gia đình, nút Rời khỏi gia đình (dành cho User đang ở trong gia đình).
 * - Chia rõ 2 nhóm: Tiện ích sức khỏe (chung) & Quản trị hệ thống (chỉ Admin).
 */
object SettingsScreen {

    fun build(
        ctx: Context,
        account: Account,
        member: Member,
        connection: Esp32Connection,
        notificationsEnabled: Boolean,
        gmailStatus: String,
        onGmail: () -> Unit,
        darkModeEnabled: Boolean,
        onEditProfile: () -> Unit,
        onManageAccount: () -> Unit,
        onLeaveFamily: () -> Unit,
        onToggleNotifications: (Boolean) -> Unit,
        onToggleDarkMode: (Boolean) -> Unit,
        onOpenDeviceModal: () -> Unit,
        onOpenHistory: () -> Unit,
        onOpenBmiCalculator: () -> Unit,
        onOpenAccounts: () -> Unit,
        onOpenThresholdSettings: () -> Unit,
        onOpenHealthGuide: () -> Unit,
        onOpenStorageBackup: () -> Unit,
        onExportCsv: () -> Unit,
        onOpenHelp: () -> Unit,
        onResetDemoData: () -> Unit,
        onSignOut: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val isAdmin = account.role == Role.ADMIN
        val inFamily = account.familyCode.startsWith("FAM-", ignoreCase = true)

        // 1. Thẻ thông tin tài khoản, vai trò & gia đình hiện tại
        val profileCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        val profRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(AvatarView.create(ctx, member.name, member.avatar, 50, member.avatarBase64).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 12), 0)
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(ctx).apply {
                    text = account.name
                    textSize = 17f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                })
                addView(TextView(ctx).apply {
                    text = account.email
                    textSize = 12.5f
                    setTextColor(UiTheme.TEXT_SECONDARY)
                })
                val badgeRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, UiTheme.dp(ctx, 6), 0, 0)
                    addView(
                        UiTheme.createBadge(
                            ctx,
                            if (isAdmin) "ADMIN · Chủ hộ" else "THÀNH VIÊN",
                            if (isAdmin) UiTheme.PURPLE_LIGHT else UiTheme.BLUE_LIGHT,
                            if (isAdmin) UiTheme.PURPLE else UiTheme.BLUE
                        )
                    )
                    if (inFamily) {
                        addView(
                            UiTheme.createBadge(ctx, account.familyCode, UiTheme.GREEN_LIGHT, UiTheme.GREEN).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { setMargins(UiTheme.dp(ctx, 6), 0, 0, 0) }
                            }
                        )
                    }
                }
                addView(badgeRow)
            }
            addView(col)
        }
        profileCard.addView(profRow)
        profileCard.addView(
            UiTheme.createSecondaryButton(ctx, "Chỉnh sửa hồ sơ cá nhân & ảnh đại diện") { onEditProfile() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, UiTheme.dp(ctx, 12), 0, 0) }
            }
        )

        profileCard.addView(
            UiTheme.createSecondaryButton(ctx, "Quản lý tài khoản", textColor = UiTheme.BLUE) { onManageAccount() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiTheme.dp(ctx, 8) }
            }
        )

        if (!isAdmin && inFamily) {
            profileCard.addView(
                UiTheme.createSecondaryButton(
                    ctx,
                    "Rời khỏi gia đình (${account.familyCode})",
                    textColor = UiTheme.ORANGE,
                    borderColor = UiTheme.ORANGE_BORDER,
                    bgColor = UiTheme.ORANGE_LIGHT
                ) { onLeaveFamily() }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, UiTheme.dp(ctx, 8), 0, 0) }
                }
            )
        }
        root.addView(profileCard)

        // 2. Thẻ thiết bị IoT (gọn)
        root.addView(DeviceCardView.create(ctx, connection, onOpenDeviceModal))

        fun menuRow(title: String, onClick: () -> Unit): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 11), 0, UiTheme.dp(ctx, 11))
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
                addView(TextView(ctx).apply {
                    text = title
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(ctx).apply {
                    text = "›"
                    textSize = 20f
                    setTextColor(UiTheme.TEXT_MUTED)
                })
            }
        }

        // 3. Nhóm Tiện ích sức khỏe (cả Admin & Thành viên)
        val healthCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        healthCard.addView(UiTheme.createSectionHeader(ctx, "Tiện ích sức khỏe"))
        healthCard.addView(menuRow("Lịch sử đo", onOpenHistory))
        healthCard.addView(UiTheme.createDivider(ctx))

        val notifRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 8))
            addView(TextView(ctx).apply {
                text = "Thông báo cảnh báo sức khỏe"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_PRIMARY)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Switch(ctx).apply {
                isChecked = notificationsEnabled
                setOnCheckedChangeListener { _, checked -> onToggleNotifications(checked) }
            })
        }
        healthCard.addView(notifRow)
        healthCard.addView(UiTheme.createDivider(ctx))
        healthCard.addView(menuRow("Cảnh báo qua Gmail", onGmail))
        healthCard.addView(TextView(ctx).apply {
            text = gmailStatus
            textSize = 13f
            setTextColor(UiTheme.TEXT_SECONDARY)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
        })
        healthCard.addView(UiTheme.createDivider(ctx))

        val darkModeRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 8))
            addView(TextView(ctx).apply {
                text = "Chế độ tối (Dark Mode)"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_PRIMARY)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Switch(ctx).apply {
                isChecked = darkModeEnabled
                setOnCheckedChangeListener { _, checked -> onToggleDarkMode(checked) }
            })
        }
        healthCard.addView(darkModeRow)
        healthCard.addView(UiTheme.createDivider(ctx))

        healthCard.addView(menuRow("Công cụ tính BMI & Cân nặng chuẩn", onOpenBmiCalculator))
        healthCard.addView(UiTheme.createDivider(ctx))
        healthCard.addView(menuRow("Cẩm nang & hướng dẫn đo", onOpenHealthGuide))
        healthCard.addView(UiTheme.createDivider(ctx))
        healthCard.addView(menuRow("Xuất lịch sử đo ra file CSV", onExportCsv))
        healthCard.addView(UiTheme.createDivider(ctx))
        healthCard.addView(menuRow("Trợ giúp & quyền riêng tư", onOpenHelp))
        root.addView(healthCard)

        // 4. Nhóm Quản trị hệ thống (CHỈ hiển thị với ADMIN để phân quyền rõ ràng)
        if (isAdmin) {
            val adminCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
            adminCard.addView(UiTheme.createSectionHeader(ctx, "Quản trị hệ thống (Chỉ Admin)"))
            adminCard.addView(menuRow("Quản lý tài khoản User & phân quyền", onOpenAccounts))
            adminCard.addView(UiTheme.createDivider(ctx))
            adminCard.addView(menuRow("Cài đặt ngưỡng cảnh báo an toàn", onOpenThresholdSettings))
            adminCard.addView(UiTheme.createDivider(ctx))
            adminCard.addView(menuRow("Lưu trữ & đồng bộ Cloud 24/7", onOpenStorageBackup))
            adminCard.addView(UiTheme.createDivider(ctx))
            adminCard.addView(menuRow("Khôi phục dữ liệu mẫu", onResetDemoData))
            root.addView(adminCard)
        }

        // 5. Nút đăng xuất / đổi tài khoản
        root.addView(
            UiTheme.createSecondaryButton(
                ctx,
                "Đăng xuất / Chuyển tài khoản khác",
                textColor = UiTheme.RED,
                borderColor = UiTheme.RED_BORDER,
                bgColor = UiTheme.RED_LIGHT
            ) { onSignOut() }
        )

        return root
    }
}
