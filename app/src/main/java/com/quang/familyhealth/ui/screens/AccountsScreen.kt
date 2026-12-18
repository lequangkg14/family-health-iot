package com.quang.familyhealth.ui.screens

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.FamilyRequest
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Quản lý Tài khoản & Phân quyền gia đình (chỉ dành cho Admin - Nguyễn Đình Vũ).
 * - Hiển thị Mã gia đình (FAM-XXXX) của Admin.
 * - Gửi lời mời bằng Email tới User & Duyệt yêu cầu User xin vào bằng mã FAM.
 * - Tạo tài khoản User trực tiếp, sửa tên/email/đặt lại mật khẩu, gửi OTP Gmail,
 *   đổi vai trò (Admin ↔ User), khóa/mở khóa, cho rời gia đình và xóa vĩnh viễn tài khoản.
 */
object AccountsScreen {

    fun build(
        ctx: Context,
        currentAccount: Account,
        accounts: List<Account>,
        members: List<Member>,
        pendingRequests: List<FamilyRequest>,
        onInviteByEmail: (email: String) -> Unit,
        onRespondRequest: (requestId: Long, accept: Boolean) -> Unit,
        onCreateUserAccount: (name: String, email: String, password: String, role: Role) -> Unit,
        onEditUserAccount: (accountId: String, newName: String, newEmail: String, newPassword: String?) -> Unit,
        onSendResetOtpForUser: (email: String) -> Unit,
        onChangeRole: (accountId: String, newRole: Role) -> Unit,
        onToggleActive: (accountId: String, newActive: Boolean) -> Unit,
        onRemoveFromFamily: (accountId: String) -> Unit,
        onDeleteUserAccount: (accountId: String) -> Unit,
        onToast: (String) -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        val memberMap = members.associateBy { it.id }

        // 1. Thẻ Mã gia đình & Mời thành viên User qua Email
        val familyCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        familyCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Gia đình của bạn (${currentAccount.familyCode})",
                "Chia sẻ mã này cho User nhập xin gia nhập, hoặc nhập Email của User để gửi lời mời."
            )
        )
        val codeRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.roundedBg(UiTheme.BLUE_LIGHT, 10, UiTheme.BLUE_BORDER, 1, ctx)
            setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 10)) }
            addView(TextView(ctx).apply {
                text = "Mã gia đình: ${currentAccount.familyCode}"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.BLUE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(UiTheme.createSecondaryButton(ctx, "Sao chép") {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("FamilyCode", currentAccount.familyCode))
                onToast("Đã sao chép mã ${currentAccount.familyCode}.")
            })
        }
        familyCard.addView(codeRow)

        val (invBox, etInviteEmail) = UiTheme.createLabeledInput(
            ctx,
            label = "Mời tài khoản User vào gia đình bằng Email",
            hint = "VD: thanhvien@gmail.com",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        )
        familyCard.addView(invBox)
        familyCard.addView(UiTheme.createPrimaryButton(ctx, "Gửi lời mời vào gia đình") {
            onInviteByEmail(etInviteEmail.text.toString())
        })
        root.addView(familyCard)

        // 2. Danh sách Yêu cầu xin gia nhập (từ User) & Lời mời đang chờ User xác nhận
        if (pendingRequests.isNotEmpty()) {
            val reqCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
            reqCard.addView(UiTheme.createSectionHeader(ctx, "Yêu cầu & Lời mời chờ xác nhận (${pendingRequests.size})"))
            pendingRequests.forEachIndexed { idx, req ->
                if (idx > 0) reqCard.addView(UiTheme.createDivider(ctx))
                if (req.direction == "USER_JOIN") {
                    reqCard.addView(TextView(ctx).apply {
                        text = "${req.userName} (${req.userEmail}) muốn gia nhập gia đình bằng mã ${req.familyCode}."
                        textSize = 13.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(UiTheme.TEXT_PRIMARY)
                        setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 8))
                    })
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(UiTheme.createPrimaryButton(ctx, "Duyệt vào gia đình") {
                            onRespondRequest(req.id, true)
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                            }
                        })
                        addView(
                            UiTheme.createSecondaryButton(
                                ctx, "Từ chối",
                                textColor = UiTheme.RED, borderColor = UiTheme.RED_BORDER, bgColor = UiTheme.RED_LIGHT
                            ) { onRespondRequest(req.id, false) }
                        )
                    }
                    reqCard.addView(row)
                } else {
                    reqCard.addView(TextView(ctx).apply {
                        text = "⏳ Đã gửi lời mời tới ${req.userName} (${req.userEmail}) — đang chờ người nhận bấm Chấp nhận."
                        textSize = 13f
                        setTextColor(UiTheme.TEXT_SECONDARY)
                        setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 4))
                    })
                }
            }
            root.addView(reqCard)
        }

        fun showCreateDialog() {
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = UiTheme.dp(ctx, 18)
                setPadding(p, UiTheme.dp(ctx, 12), p, UiTheme.dp(ctx, 8))
            }
            box.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    "Tạo nhanh tài khoản thuộc gia đình ${currentAccount.familyCode}. Người dùng mới có thể đăng nhập ngay bằng email và mật khẩu này.",
                    UiTheme.BLUE_LIGHT,
                    UiTheme.BLUE,
                    UiTheme.BLUE_BORDER
                )
            )
            val (nBox, etName) = UiTheme.createLabeledInput(ctx, "Họ và tên", "VD: Ông Nội / Chị Hai")
            val (eBox, etEmail) = UiTheme.createLabeledInput(
                ctx, "Email đăng nhập (Gmail)", "thanhvien@gmail.com",
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
            val (pBox, etPass) = UiTheme.createPasswordInput(ctx, "Mật khẩu ban đầu", "Ít nhất 6 ký tự")
            box.addView(nBox)
            box.addView(eBox)
            box.addView(pBox)

            var chosenRole = Role.USER
            box.addView(TextView(ctx).apply {
                text = "Vai trò"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_SECONDARY)
                setPadding(0, 0, 0, UiTheme.dp(ctx, 6))
            })
            val roleRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
            }
            val tabUser = TextView(ctx)
            val tabAdmin = TextView(ctx)
            fun refreshRoleTabs() {
                fun style(tv: TextView, label: String, role: Role) {
                    val active = chosenRole == role
                    tv.text = label
                    tv.textSize = 12.5f
                    tv.gravity = Gravity.CENTER
                    tv.setTypeface(null, Typeface.BOLD)
                    tv.setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                    tv.background = UiTheme.roundedBg(
                        if (active) (if (role == Role.ADMIN) UiTheme.PURPLE else UiTheme.BLUE) else UiTheme.CHIP_BG,
                        9, if (active) null else UiTheme.BORDER, 1, ctx
                    )
                    tv.setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8))
                }
                style(tabUser, "User (Thành viên)", Role.USER)
                style(tabAdmin, "Admin (Quản trị)", Role.ADMIN)
            }
            tabUser.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
            }
            tabAdmin.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            tabUser.setOnClickListener { chosenRole = Role.USER; refreshRoleTabs() }
            tabAdmin.setOnClickListener { chosenRole = Role.ADMIN; refreshRoleTabs() }
            refreshRoleTabs()
            roleRow.addView(tabUser)
            roleRow.addView(tabAdmin)
            box.addView(roleRow)

            val errorBox = UiTheme.createNoticeBox(ctx, "", UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER).apply {
                visibility = View.GONE
            }
            box.addView(errorBox)

            val dlg = UiTheme.createAlertDialogBuilder(ctx)
                .setTitle("Tạo tài khoản mới")
                .setView(ScrollView(ctx).apply { addView(box) })
                .setPositiveButton("Tạo tài khoản", null)
                .setNegativeButton("Hủy", null)
                .create()
            dlg.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dlg.show()
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = etName.text.toString().trim()
                val m = etEmail.text.toString().trim()
                val p = etPass.text.toString()
                val err = when {
                    n.isEmpty() -> "Vui lòng nhập họ và tên."
                    !m.contains("@") || !m.contains(".") -> "Vui lòng nhập email hợp lệ."
                    p.length < 6 || p.isBlank() -> "Mật khẩu phải có ít nhất 6 ký tự."
                    else -> null
                }
                if (err != null) {
                    errorBox.text = err
                    errorBox.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                dlg.dismiss()
                onCreateUserAccount(n, m, p, chosenRole)
            }
        }

        fun showEditDialog(acc: Account) {
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = UiTheme.dp(ctx, 18)
                setPadding(p, UiTheme.dp(ctx, 12), p, UiTheme.dp(ctx, 8))
            }
            box.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    "Cập nhật thông tin tài khoản ${acc.name} (${acc.email}). Để trống ô mật khẩu nếu muốn giữ mật khẩu hiện tại.",
                    UiTheme.BLUE_LIGHT,
                    UiTheme.BLUE,
                    UiTheme.BLUE_BORDER
                )
            )
            val (nBox, etName) = UiTheme.createLabeledInput(ctx, "Họ và tên", "Nhập họ và tên", acc.name)
            val (eBox, etEmail) = UiTheme.createLabeledInput(
                ctx, "Email đăng nhập", "thanhvien@gmail.com", acc.email,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
            val (pBox, etPass) = UiTheme.createPasswordInput(
                ctx, "Mật khẩu mới (không bắt buộc)", "Để trống nếu giữ nguyên"
            )
            box.addView(nBox)
            box.addView(eBox)
            box.addView(pBox)
            box.addView(
                UiTheme.createSecondaryButton(
                    ctx,
                    "Gửi mã đặt lại mật khẩu về Gmail này",
                    textColor = UiTheme.BLUE,
                    borderColor = UiTheme.BLUE_BORDER,
                    bgColor = UiTheme.BLUE_LIGHT
                ) {
                    val targetMail = etEmail.text.toString().trim()
                    if (!targetMail.contains("@")) {
                        onToast("Vui lòng nhập email hợp lệ.")
                    } else {
                        onSendResetOtpForUser(targetMail)
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
                }
            )
            val errorBox = UiTheme.createNoticeBox(ctx, "", UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER).apply {
                visibility = View.GONE
            }
            box.addView(errorBox)

            val dlg = UiTheme.createAlertDialogBuilder(ctx)
                .setTitle("Chỉnh sửa tài khoản User")
                .setView(ScrollView(ctx).apply { addView(box) })
                .setPositiveButton("Lưu thay đổi", null)
                .setNegativeButton("Hủy", null)
                .create()
            dlg.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dlg.show()
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = etName.text.toString().trim()
                val m = etEmail.text.toString().trim()
                val p = etPass.text.toString()
                val err = when {
                    n.isEmpty() -> "Họ và tên không được để trống."
                    !m.contains("@") || !m.contains(".") -> "Vui lòng nhập email hợp lệ."
                    p.isNotBlank() && p.length < 6 -> "Mật khẩu mới phải có ít nhất 6 ký tự."
                    else -> null
                }
                if (err != null) {
                    errorBox.text = err
                    errorBox.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                dlg.dismiss()
                onEditUserAccount(acc.id, n, m, p.ifBlank { null })
            }
        }

        // 3. Danh sách tài khoản trong gia đình + tìm kiếm / lọc + CRUD tài khoản User
        val activeCount = accounts.count { it.active }
        val lockedCount = accounts.size - activeCount
        val headerCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        headerCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Tài khoản trong gia đình (${accounts.size})",
                "Đang hoạt động: $activeCount · Đã khóa: $lockedCount"
            )
        )
        headerCard.addView(
            UiTheme.createPrimaryButton(ctx, "+ Tạo tài khoản User mới") { showCreateDialog() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 10)) }
            }
        )

        var searchText = ""
        var statusFilter = "ALL"
        val listContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val filterRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

        fun renderAccountsList() {
            listContainer.removeAllViews()
            val q = searchText.trim().lowercase()
            val filtered = accounts.filter { acc ->
                val matchStatus = when (statusFilter) {
                    "ACTIVE" -> acc.active
                    "LOCKED" -> !acc.active
                    else -> true
                }
                val matchQuery = q.isEmpty() ||
                    acc.name.lowercase().contains(q) ||
                    acc.email.lowercase().contains(q)
                matchStatus && matchQuery
            }

            if (filtered.isEmpty()) {
                val emptyCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
                emptyCard.addView(TextView(ctx).apply {
                    text = "Không tìm thấy tài khoản nào phù hợp."
                    textSize = 13.5f
                    setTextColor(UiTheme.TEXT_MUTED)
                })
                listContainer.addView(emptyCard)
                return
            }

            for (acc in filtered) {
                val isSelf = acc.id == currentAccount.id
                val linkedMember = memberMap[acc.memberId]
                val card = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 10)

                val topRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(AvatarView.create(ctx, acc.name, linkedMember?.avatar ?: 0, 40, linkedMember?.avatarBase64).apply {
                        (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 10), 0)
                    })
                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = if (isSelf) "${acc.name} (Bạn)" else acc.name
                            textSize = 14.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "${acc.email} · Hồ sơ: ${linkedMember?.name ?: "—"}"
                            textSize = 12f
                            setTextColor(UiTheme.TEXT_SECONDARY)
                        })
                    }
                    addView(col)
                    addView(
                        UiTheme.createBadge(
                            ctx,
                            if (acc.role == Role.ADMIN) "ADMIN" else "USER",
                            if (acc.role == Role.ADMIN) UiTheme.PURPLE_LIGHT else UiTheme.BLUE_LIGHT,
                            if (acc.role == Role.ADMIN) UiTheme.PURPLE else UiTheme.BLUE
                        )
                    )
                }
                card.addView(topRow)
                card.addView(UiTheme.createDivider(ctx))

                val ctrlRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    val nextRole = if (acc.role == Role.ADMIN) Role.USER else Role.ADMIN
                    val roleBtn = UiTheme.createSecondaryButton(
                        ctx,
                        if (isSelf) "Vai trò: ${acc.role.displayName}" else "Đổi sang ${nextRole.displayName}",
                        textColor = if (isSelf) UiTheme.TEXT_MUTED else UiTheme.TEXT_PRIMARY
                    ) {
                        if (!isSelf) onChangeRole(acc.id, nextRole)
                    }.apply {
                        isEnabled = !isSelf
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            setMargins(0, 0, UiTheme.dp(ctx, 10), 0)
                        }
                    }
                    addView(roleBtn)

                    val statusSwitch = Switch(ctx).apply {
                        text = if (acc.active) "Hoạt động " else "Đã khóa "
                        textSize = 12.5f
                        setTextColor(if (acc.active) UiTheme.GREEN else UiTheme.RED)
                        isChecked = acc.active
                        isEnabled = !isSelf
                        setOnCheckedChangeListener { _, checked ->
                            if (!isSelf) onToggleActive(acc.id, checked)
                        }
                    }
                    addView(statusSwitch)
                }
                card.addView(ctrlRow)

                if (!isSelf) {
                    val actRow = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, UiTheme.dp(ctx, 10), 0, 0)
                        addView(
                            UiTheme.createSecondaryButton(
                                ctx,
                                "Sửa / Đổi MK",
                                textColor = UiTheme.BLUE,
                                borderColor = UiTheme.BLUE_BORDER,
                                bgColor = UiTheme.BLUE_LIGHT
                            ) { showEditDialog(acc) }.apply {
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply {
                                    setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                                }
                            }
                        )
                        addView(
                            UiTheme.createSecondaryButton(
                                ctx,
                                "Rời GĐ",
                                textColor = UiTheme.ORANGE,
                                borderColor = UiTheme.ORANGE_BORDER,
                                bgColor = UiTheme.ORANGE_LIGHT
                            ) { onRemoveFromFamily(acc.id) }.apply {
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f).apply {
                                    setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                                }
                            }
                        )
                        addView(
                            UiTheme.createSecondaryButton(
                                ctx,
                                "Xóa TK",
                                textColor = UiTheme.RED,
                                borderColor = UiTheme.RED_BORDER,
                                bgColor = UiTheme.RED_LIGHT
                            ) { onDeleteUserAccount(acc.id) }.apply {
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
                            }
                        )
                    }
                    card.addView(actRow)
                }

                listContainer.addView(card)
            }
        }

        val searchInput = EditText(ctx).apply {
            hint = "Tìm tài khoản theo tên hoặc email..."
            textSize = 13.5f
            setTextColor(UiTheme.TEXT_PRIMARY)
            setHintTextColor(UiTheme.TEXT_MUTED)
            background = UiTheme.roundedBg(UiTheme.SURFACE_SUBTLE, 9, UiTheme.BORDER, 1, ctx)
            setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchText = s?.toString().orEmpty()
                    renderAccountsList()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        headerCard.addView(searchInput)

        fun renderFilterChips() {
            filterRow.removeAllViews()
            val specs = listOf(
                Triple("ALL", "Tất cả (${accounts.size})", 6),
                Triple("ACTIVE", "Hoạt động ($activeCount)", 6),
                Triple("LOCKED", "Đã khóa ($lockedCount)", 0)
            )
            for ((key, label, marginEnd) in specs) {
                val active = statusFilter == key
                filterRow.addView(TextView(ctx).apply {
                    text = label
                    textSize = 11.5f
                    gravity = Gravity.CENTER
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                    background = UiTheme.roundedBg(
                        if (active) UiTheme.BLUE else UiTheme.CHIP_BG,
                        50, if (active) null else UiTheme.BORDER, 1, ctx
                    )
                    setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 6))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(0, 0, UiTheme.dp(ctx, marginEnd), 0)
                    }
                    isClickable = true
                    setOnClickListener {
                        statusFilter = key
                        renderFilterChips()
                        renderAccountsList()
                    }
                })
            }
        }
        renderFilterChips()
        headerCard.addView(filterRow)
        root.addView(headerCard)

        renderAccountsList()
        root.addView(listContainer)

        return root
    }
}
