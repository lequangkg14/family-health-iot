package com.quang.familyhealth.ui.screens

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.quang.familyhealth.data.LocalRepository.AccountEdit
import com.quang.familyhealth.ui.components.UiTheme

object AccountDialogs {
    private enum class Action(val title: String, val button: String) {
        EMAIL("Chỉnh sửa email", "Lưu email"),
        PASSWORD("Đổi mật khẩu", "Đổi mật khẩu"),
        RESET("Quên mật khẩu?", "Đặt lại mật khẩu")
    }

    private fun column(ctx: Context) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        val p = UiTheme.dp(ctx, 20)
        setPadding(p, UiTheme.dp(ctx, 12), p, UiTheme.dp(ctx, 8))
    }

    fun open(
        ctx: Context,
        email: String,
        fromLogin: Boolean,
        sendResetOtp: (String, (String?) -> Unit) -> Unit = { _, done -> done("Chưa cấu hình gửi mã Gmail.") },
        submit: (AccountEdit, (String?) -> Unit) -> Unit
    ) {
        if (fromLogin) {
            form(ctx, Action.RESET, email, true, sendResetOtp, submit)
            return
        }
        val menu = column(ctx)
        val dialog = UiTheme.createAlertDialogBuilder(ctx)
            .setTitle("Quản lý tài khoản")
            .setView(ScrollView(ctx).apply { addView(menu) })
            .setNegativeButton("Đóng", null)
            .create()
        menu.addView(UiTheme.createSectionHeader(ctx, email, "Thay đổi thông tin đăng nhập ứng dụng Sức khỏe Gia đình."))
        for (action in Action.entries) {
            menu.addView(UiTheme.createSecondaryButton(ctx, action.title) {
                dialog.dismiss()
                form(ctx, action, email, false, sendResetOtp, submit)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = UiTheme.dp(ctx, 8) }
            })
        }
        dialog.show()
    }

    private fun form(
        ctx: Context,
        action: Action,
        email: String,
        fromLogin: Boolean,
        sendResetOtp: (String, (String?) -> Unit) -> Unit,
        submit: (AccountEdit, (String?) -> Unit) -> Unit
    ) {
        val box = column(ctx)
        val scroll = ScrollView(ctx).apply { addView(box) }
        val info = when (action) {
            Action.EMAIL -> "Email đăng nhập hiện tại là $email. Sau khi lưu, hãy dùng email mới để đăng nhập."
            Action.PASSWORD -> "Đổi mật khẩu đăng nhập cho $email."
            Action.RESET -> "Nhập email tài khoản rồi bấm Gửi mã về Gmail. Nhập mã 6 số nhận được trong Gmail (hiệu lực 10 phút) để đặt lại mật khẩu mới."
        }
        box.addView(UiTheme.createNoticeBox(ctx, info, UiTheme.BLUE_LIGHT, UiTheme.BLUE, UiTheme.BLUE_BORDER))

        val error = UiTheme.createNoticeBox(ctx, "", UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER).apply {
            visibility = View.GONE
        }
        fun showError(message: String) {
            error.text = message
            error.visibility = View.VISIBLE
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }

        fun input(pair: Pair<LinearLayout, EditText>): EditText {
            box.addView(pair.first)
            return pair.second
        }
        val mail = if (action == Action.EMAIL || action == Action.RESET) {
            input(UiTheme.createLabeledInput(
                ctx, if (action == Action.EMAIL) "Email mới" else "Email đăng nhập", "ban@example.com",
                if (action == Action.RESET) email else "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                readOnly = action == Action.RESET && !fromLogin
            ))
        } else null

        var btnSendOtp: TextView? = null
        if (action == Action.RESET) {
            val sentNotice = UiTheme.createNoticeBox(
                ctx, "", UiTheme.GREEN_LIGHT, UiTheme.GREEN, UiTheme.GREEN_BORDER
            ).apply { visibility = View.GONE }
            btnSendOtp = UiTheme.createSecondaryButton(
                ctx,
                "Gửi mã xác nhận về Gmail",
                textColor = UiTheme.BLUE,
                borderColor = UiTheme.BLUE_BORDER,
                bgColor = UiTheme.BLUE_LIGHT
            ) {
                val target = mail?.text?.toString()?.trim().orEmpty()
                if (target.isBlank()) {
                    showError("Vui lòng nhập email đăng nhập trước khi gửi mã.")
                    return@createSecondaryButton
                }
                error.visibility = View.GONE
                sentNotice.visibility = View.GONE
                btnSendOtp?.isEnabled = false
                btnSendOtp?.text = "Đang gửi mã về Gmail…"
                sendResetOtp(target) { err ->
                    btnSendOtp?.isEnabled = true
                    if (err == null) {
                        btnSendOtp?.text = "Gửi lại mã về Gmail"
                        sentNotice.text = "✓ Đã gửi mã 6 số về $target. Hãy kiểm tra hộp thư đến (hoặc Thư rác)."
                        sentNotice.visibility = View.VISIBLE
                    } else {
                        btnSendOtp?.text = "Gửi mã xác nhận về Gmail"
                        showError(err)
                    }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
            }
            box.addView(btnSendOtp)
            box.addView(sentNotice)
        }

        val proof = if (action == Action.RESET) {
            input(UiTheme.createLabeledInput(
                ctx, "Mã xác nhận từ Gmail (6 số)", "Nhập mã 6 số từ Gmail",
                inputType = InputType.TYPE_CLASS_TEXT
            ))
        } else {
            input(UiTheme.createPasswordInput(ctx, "Mật khẩu hiện tại", "Nhập mật khẩu hiện tại"))
        }
        val replace = action == Action.PASSWORD || action == Action.RESET
        val password = if (replace) input(UiTheme.createPasswordInput(ctx, "Mật khẩu mới", "Ít nhất 6 ký tự")) else null
        val confirmation = if (replace) input(UiTheme.createPasswordInput(ctx, "Xác nhận mật khẩu mới", "Nhập lại mật khẩu mới")) else null
        box.addView(error)

        val dialog = UiTheme.createAlertDialogBuilder(ctx)
            .setTitle(action.title)
            .setView(scroll)
            .setPositiveButton(action.button, null)
            .setNegativeButton("Hủy", null)
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        fun busy(working: Boolean) {
            dialog.setCancelable(!working)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = !working
            save.isEnabled = !working
            save.text = if (working) "Đang lưu…" else action.button
            btnSendOtp?.isEnabled = !working
            box.isEnabled = !working
            listOfNotNull(mail, proof, password, confirmation).forEach { it.isEnabled = !working }
        }
        save.setOnClickListener {
            val address = mail?.text?.toString()?.trim().orEmpty()
            val secret = proof.text.toString()
            val next = password?.text?.toString().orEmpty()
            if (mail != null && address.isBlank()) return@setOnClickListener showError("Vui lòng nhập email.")
            if (secret.isBlank()) return@setOnClickListener showError(
                if (action == Action.RESET) "Vui lòng nhập mã xác nhận đã gửi về Gmail." else "Vui lòng nhập mật khẩu hiện tại."
            )
            if (replace && next != confirmation?.text?.toString()) {
                return@setOnClickListener showError("Mật khẩu xác nhận không khớp.")
            }
            if (replace && (next.length < 6 || next.isBlank())) {
                return@setOnClickListener showError("Mật khẩu mới phải có ít nhất 6 ký tự.")
            }
            val edit = when (action) {
                Action.EMAIL -> AccountEdit.Email(address, secret)
                Action.PASSWORD -> AccountEdit.Password(secret, next)
                Action.RESET -> AccountEdit.Reset(address, secret, next)
            }
            error.visibility = View.GONE
            busy(true)
            submit(edit) { message ->
                if (message == null) dialog.dismiss() else {
                    busy(false)
                    showError(message)
                }
            }
        }
    }
}
