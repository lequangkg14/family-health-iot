package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.quang.familyhealth.R
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.model.SavedCredential
import com.quang.familyhealth.network.ServerSyncClient
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Đăng nhập & Đăng ký tài khoản mới.
 * - Đăng ký: cho phép chọn vai trò ADMIN (tạo gia đình riêng có mã FAM-XXXX) hoặc USER (thành viên).
 * - Hỗ trợ cấu hình IP Server Python + SQLite để đồng bộ nhiều điện thoại qua Wi-Fi / LAN.
 */
object LoginScreen {

    fun build(
        ctx: Context,
        isRegisterMode: Boolean,
        selectedRegisterRole: Role,
        rememberCredentials: Boolean,
        savedCredentials: List<SavedCredential>,
        loginEmail: String?,
        serverHost: String,
        serverStatusText: String?,
        errorMessage: String?,
        noticeMessage: String?,
        onToggleMode: () -> Unit,
        onChangeRegisterRole: (Role) -> Unit,
        onToggleRememberCredentials: (Boolean) -> Unit,
        onRemoveSavedCredential: (String) -> Unit,
        onSaveServerHost: (String) -> Unit,
        onForgotPassword: (String) -> Unit,
        onSignIn: (email: String, password: String, remember: Boolean) -> Unit,
        onRegister: (name: String, email: String, password: String, role: Role, familyCode: String,
                     remember: Boolean, onError: (String) -> Unit) -> Unit,
        onResetDemo: () -> Unit
    ): View {
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(UiTheme.BG_PAGE)
            isFillViewport = true
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = UiTheme.dp(ctx, 20)
            setPadding(pad, UiTheme.dp(ctx, 22), pad, UiTheme.dp(ctx, 24))
        }

        // Logo ứng dụng căn giữa + tiêu đề gọn giống giao diện Facebook
        val brandBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, UiTheme.dp(ctx, 26), 0, UiTheme.dp(ctx, 20))

            val logoSize = UiTheme.dp(ctx, 72)
            addView(ImageView(ctx).apply {
                setImageResource(R.mipmap.ic_launcher_round)
                scaleType = ImageView.ScaleType.FIT_CENTER
                elevation = UiTheme.dp(ctx, 4).toFloat()
                layoutParams = LinearLayout.LayoutParams(logoSize, logoSize)
            })

            addView(TextView(ctx).apply {
                text = if (isRegisterMode) "Tạo tài khoản mới" else "Sức khỏe Gia đình"
                textSize = 20f
                gravity = Gravity.CENTER_HORIZONTAL
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_PRIMARY)
                setPadding(0, UiTheme.dp(ctx, 12), 0, 0)
            })
        }
        root.addView(brandBox)

        // Form Đăng nhập / Đăng ký nổi bật ở trung tâm
        val formCard = UiTheme.createCard(ctx, paddingDp = 20, bottomMarginDp = 12).apply {
            elevation = UiTheme.dp(ctx, 4).toFloat()
        }

        val (nameBox, etName) = UiTheme.createLabeledInput(
            ctx,
            label = "Họ và tên",
            hint = "Nhập họ và tên của bạn"
        )
        val (codeBox, etCode) = UiTheme.createLabeledInput(
            ctx,
            label = "Mã gia đình (nếu có)",
            hint = "VD: FAM-2026",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        )
        var roleChoice = selectedRegisterRole
        val submit = TextView(ctx)
        val registerError = UiTheme.createNoticeBox(ctx, "", UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER)
            .apply { visibility = View.GONE }
        if (isRegisterMode) {
            formCard.addView(nameBox)

            // Bộ chọn vai trò khi đăng ký: User hay Admin
            formCard.addView(TextView(ctx).apply {
                text = "Vai trò tài khoản"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_SECONDARY)
                setPadding(0, 0, 0, UiTheme.dp(ctx, 6))
            })
            val roleRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, UiTheme.dp(ctx, 12))
            }
            fun roleTab(label: String, marginEndDp: Int): TextView {
                return TextView(ctx).apply {
                    text = label
                    textSize = 12.5f
                    gravity = Gravity.CENTER
                    setTypeface(null, Typeface.BOLD)
                    setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 9))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(0, 0, UiTheme.dp(ctx, marginEndDp), 0)
                    }
                    isClickable = true
                }
            }
            val userTab = roleTab("User (Thành viên)", 6)
            val adminTab = roleTab("Admin (Chủ gia đình)", 0)
            roleRow.addView(userTab)
            roleRow.addView(adminTab)
            formCard.addView(roleRow)
            formCard.addView(codeBox)
            codeBox.addView(TextView(ctx).apply {
                text = "Nhập mã để gửi yêu cầu cho chủ gia đình duyệt. Bạn cũng có thể để trống và tham gia sau."
                textSize = 12f
                setTextColor(UiTheme.TEXT_SECONDARY)
                setPadding(0, UiTheme.dp(ctx, 4), 0, 0)
            })
            fun selectRole(role: Role) {
                roleChoice = role
                onChangeRegisterRole(role)
                registerError.visibility = View.GONE
                codeBox.visibility = if (role == Role.USER) View.VISIBLE else View.GONE
                submit.text = if (role == Role.ADMIN) "Đăng ký Admin & Tạo gia đình" else "Đăng ký tài khoản User"
                fun style(tab: TextView, active: Boolean, color: Int) {
                    tab.isSelected = active
                    tab.setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                    tab.background = UiTheme.roundedBg(
                        if (active) color else UiTheme.CHIP_BG, 9, if (active) null else UiTheme.BORDER, 1, ctx
                    )
                }
                style(userTab, role == Role.USER, UiTheme.BLUE)
                style(adminTab, role == Role.ADMIN, UiTheme.PURPLE)
            }
            userTab.setOnClickListener { selectRole(Role.USER) }
            adminTab.setOnClickListener { selectRole(Role.ADMIN) }
            selectRole(roleChoice)
        }

        val lastSaved = savedCredentials.firstOrNull()
        val (emailBox, etEmail) = UiTheme.createLabeledInput(
            ctx,
            label = "Email",
            hint = "ban@example.com",
            initialValue = if (!isRegisterMode) (loginEmail ?: lastSaved?.email.orEmpty()) else "",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        )
        formCard.addView(emailBox)

        val (passBox, etPass) = UiTheme.createPasswordInput(ctx, "Mật khẩu", "Ít nhất 6 ký tự")
        formCard.addView(passBox)

        // Không đưa mật khẩu đã lưu vào ô có nút Hiện, kể cả khi đăng nhập nhanh.
        if (!isRegisterMode) {
            formCard.addView(TextView(ctx).apply {
                text = "Quên mật khẩu?"
                textSize = 14f
                setTextColor(UiTheme.BLUE)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 10))
                isFocusable = true
                setOnClickListener { onForgotPassword(etEmail.text.toString().trim()) }
            })
        }

        val rememberCheck = CheckBox(ctx).apply {
            text = "Ghi nhớ tài khoản & mật khẩu đăng nhập"
            textSize = 13f
            setTextColor(UiTheme.TEXT_SECONDARY)
            isChecked = rememberCredentials
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8))
        }
        formCard.addView(rememberCheck)
        var useSaved = !isRegisterMode && loginEmail == null && rememberCredentials && lastSaved != null
        fun updateSavedHint() {
            etPass.hint = if (useSaved) "Đã lưu trên máy" else "Ít nhất 6 ký tự"
        }
        updateSavedHint()
        fun stopUsingSaved() {
            if (!useSaved) return
            useSaved = false
            updateSavedHint()
        }
        etEmail.doAfterTextChanged { stopUsingSaved() }
        // Đổi chế độ Hiện/Ẩn cũng có thể kích hoạt TextWatcher khi ô vẫn trống.
        etPass.doAfterTextChanged { if (!it.isNullOrEmpty()) stopUsingSaved() }
        rememberCheck.setOnCheckedChangeListener { _, checked ->
            if (!checked) useSaved = false
            updateSavedHint()
            onToggleRememberCredentials(checked)
        }

        if (!noticeMessage.isNullOrEmpty()) {
            formCard.addView(
                UiTheme.createNoticeBox(ctx, "✓ $noticeMessage", UiTheme.GREEN_LIGHT, UiTheme.GREEN, UiTheme.GREEN_BORDER)
            )
        }
        if (!errorMessage.isNullOrEmpty()) {
            formCard.addView(
                UiTheme.createNoticeBox(ctx, "⚠ $errorMessage", UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER)
            )
        }

        if (isRegisterMode) formCard.addView(registerError)
        formCard.addView(
            submit.apply {
                if (!isRegisterMode) text = "Đăng nhập"
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = UiTheme.roundedBg(Color.parseColor("#1877F2"), 24, null, 0, ctx)
                elevation = UiTheme.dp(ctx, 3).toFloat()
                setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 12)) }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val mail = etEmail.text.toString()
                    val pw = etPass.text.toString()
                    val remember = rememberCheck.isChecked
                    if (isRegisterMode) {
                        val code = if (roleChoice == Role.USER) etCode.text.toString().trim() else ""
                        isEnabled = false
                        onRegister(etName.text.toString(), mail, pw, roleChoice, code, remember) { message ->
                            isEnabled = true
                            registerError.text = message
                            registerError.visibility = View.VISIBLE
                        }
                    } else {
                        onSignIn(mail, if (useSaved) lastSaved!!.password else pw, remember)
                    }
                }
            }
        )

        formCard.addView(TextView(ctx).apply {
            text = if (isRegisterMode) "Đã có tài khoản? Đăng nhập" else "Tạo tài khoản mới"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiTheme.BLUE)
            gravity = Gravity.CENTER
            background = UiTheme.roundedBg(UiTheme.CARD_BG, 24, UiTheme.BLUE, 1, ctx)
            setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onToggleMode() }
        })
        root.addView(formCard)

        // Đẩy nhóm tài khoản gần đây và cấu hình xuống dưới
        root.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 30))
        })

        // Khung tài khoản đã từng đăng nhập trên máy (chạm 1 lần để điền & đăng nhập lại ngay)
        if (!isRegisterMode && savedCredentials.isNotEmpty()) {
            val savedCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
            savedCard.addView(TextView(ctx).apply {
                text = "TÀI KHOẢN ĐÃ ĐĂNG NHẬP GẦN ĐÂY"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_MUTED)
                setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
            })
            for (cred in savedCredentials) {
                val isAdminCred = cred.role == Role.ADMIN
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.roundedBg(UiTheme.SURFACE_SUBTLE, 10, UiTheme.BORDER, 1, ctx)
                    val p = UiTheme.dp(ctx, 11)
                    setPadding(p, p, UiTheme.dp(ctx, 6), p)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        etEmail.setText(cred.email)
                        etPass.text.clear()
                        rememberCheck.isChecked = true
                        onSignIn(cred.email, cred.password, true)
                    }

                    addView(
                        UiTheme.createBadge(
                            ctx,
                            if (isAdminCred) "Admin" else "User",
                            if (isAdminCred) UiTheme.PURPLE_LIGHT else UiTheme.BLUE_LIGHT,
                            if (isAdminCred) UiTheme.PURPLE else UiTheme.BLUE
                        ).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { setMargins(0, 0, UiTheme.dp(ctx, 10), 0) }
                        }
                    )

                    val txtCol = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = cred.name
                            textSize = 13.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "${cred.email} · Đã nhớ mật khẩu"
                            textSize = 11.5f
                            setTextColor(UiTheme.TEXT_MUTED)
                        })
                    }
                    addView(txtCol)

                    addView(TextView(ctx).apply {
                        text = "✕"
                        textSize = 14f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(UiTheme.TEXT_MUTED)
                        gravity = Gravity.CENTER
                        setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 6))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onRemoveSavedCredential(cred.email) }
                    })
                }
                savedCard.addView(row)
            }
            root.addView(savedCard)
        }

        // Khung đồng bộ Cloud thu gọn (chỉ hiện chữ Cấu hình đồng bộ)
        val serverCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
        val configBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (serverStatusText?.startsWith("⚠") == true) View.VISIBLE else View.GONE
            setPadding(0, UiTheme.dp(ctx, 10), 0, 0)
        }
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setOnClickListener {
                configBox.visibility = if (configBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            addView(TextView(ctx).apply {
                text = "Cấu hình đồng bộ"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_PRIMARY)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = "⚙"
                textSize = 16f
                setTextColor(UiTheme.TEXT_SECONDARY)
            })
        }
        serverCard.addView(headerRow)

        val (srvBox, etServer) = UiTheme.createLabeledInput(
            ctx,
            label = "Địa chỉ Cloud / Server đồng bộ",
            hint = "VD: cloud://fh-nhom32-2026 hoặc link Firebase / IP LAN",
            initialValue = serverHost
        )
        configBox.addView(srvBox)
        val srvBtns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        srvBtns.addView(UiTheme.createPrimaryButton(ctx, "Kết nối") {
            onSaveServerHost(ServerSyncClient.normalizeBaseUrl(etServer.text.toString()))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, UiTheme.dp(ctx, 5), 0)
            }
        })
        srvBtns.addView(UiTheme.createSecondaryButton(ctx, "Cloud Mặc định") {
            etServer.setText(ServerSyncClient.DEFAULT_CLOUD_HOST)
            onSaveServerHost(ServerSyncClient.DEFAULT_CLOUD_HOST)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply {
                setMargins(0, 0, UiTheme.dp(ctx, 5), 0)
            }
        })
        srvBtns.addView(UiTheme.createSecondaryButton(ctx, "Offline") {
            etServer.setText("")
            onSaveServerHost("")
        })
        configBox.addView(srvBtns)
        serverCard.addView(configBox)
        root.addView(serverCard)

        scroll.addView(root)
        return scroll
    }
}
