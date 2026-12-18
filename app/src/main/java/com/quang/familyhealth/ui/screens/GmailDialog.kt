package com.quang.familyhealth.ui.screens

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.quang.familyhealth.ui.components.UiTheme

object GmailDialog {
    fun open(
        ctx: Context,
        email: String,
        hasRelay: Boolean,
        enabled: Boolean,
        isAdmin: Boolean,
        status: String,
        notifications: Boolean,
        disconnectAccount: () -> Unit,
        disconnectRelay: () -> Unit,
        verify: (String, (String?) -> Unit) -> Unit
    ) {
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiTheme.dp(ctx, 20)
            setPadding(p, p / 2, p, p)
        }
        val scroll = ScrollView(ctx).apply { addView(content) }
        content.addView(UiTheme.createSectionHeader(ctx, email, status))
        content.addView(UiTheme.createNoticeBox(ctx, if (notifications)
            "Chỉ cần cấu hình Google Apps Script 1 lần duy nhất. Khi có chỉ số vượt ngưỡng, thư sẽ ghi rõ từng trường hợp cảnh báo (huyết áp cao/thấp, nhịp tim nhanh/chậm, BMI) kèm hướng dẫn xử lý."
            else "Hãy bật Thông báo cảnh báo sức khỏe trong Cá nhân để nhận thư.",
            UiTheme.BLUE_LIGHT, UiTheme.BLUE, UiTheme.BLUE_BORDER))
        val (box, code) = UiTheme.createPasswordInput(ctx, "Mã kết nối Gmail",
            if (hasRelay) "Đã lưu mã trạm chung (để trống để giữ nguyên)" else "Dán mã kết nối")
        code.isSaveEnabled = false
        content.addView(box)
        val guide = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        content.addView(UiTheme.createSecondaryButton(ctx, "Hướng dẫn kết nối Gmail") {
            guide.visibility = if (guide.visibility == View.GONE) View.VISIBLE else View.GONE
        })
        guide.addView(UiTheme.createSectionHeader(ctx, "Thiết lập 1 lần duy nhất trên Google Apps Script",
            "1. Mở script.google.com bằng 1 Gmail dùng làm trạm gửi chung (chỉ cần làm 1 lần cho cả app). Tạo dự án mới và dán mã nguồn bên dưới.\n\n" +
            "2. Chọn Triển khai → Tùy chọn triển khai mới → Ứng dụng web. Chạy dưới tài khoản của bạn và cho phép bất kỳ ai truy cập.\n\n" +
            "3. Chạy hàm taoMaKetNoi. Nếu báo lỗi URL, sao chép URL ứng dụng web có đuôi /exec trong Quản lý bản triển khai. Vào Cài đặt dự án → Thuộc tính tập lệnh, thêm URL_WEB_APP với giá trị là URL vừa sao chép. Lưu và chạy lại hàm.\n\n" +
            "4. Trong Thuộc tính tập lệnh, sao chép giá trị MA_KET_NOI và dán vào ô trên. Từ giờ mọi tài khoản mới trên máy đều tự gửi được Gmail về địa chỉ đăng nhập của tài khoản đó."))
        guide.addView(UiTheme.createSecondaryButton(ctx, "Sao chép mã nguồn Apps Script") {
            val source = ctx.assets.open("GmailAlerts.gs").bufferedReader().use { it.readText() }
            ctx.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("GmailAlerts.gs", source))
            Toast.makeText(ctx, "Đã sao chép mã nguồn.", Toast.LENGTH_SHORT).show()
        })
        content.addView(guide)
        val error = UiTheme.createNoticeBox(ctx, "", UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER)
        error.visibility = View.GONE
        content.addView(error)
        val builder = UiTheme.createAlertDialogBuilder(ctx).setTitle("Cảnh báo qua Gmail")
            .setView(scroll).setNegativeButton("Đóng", null)
        if (notifications) {
            val posLabel = when {
                enabled -> "Gửi thử"
                hasRelay -> "Bật lại và gửi thử"
                else -> "Gửi thử và bật"
            }
            builder.setPositiveButton(posLabel, null)
        }
        if (enabled) builder.setNeutralButton("Tắt nhận thư") { _, _ -> disconnectAccount() }
        val dialog = builder.create()
        if (hasRelay && isAdmin) {
            content.addView(
                UiTheme.createSecondaryButton(
                    ctx,
                    "Xóa mã trạm Gmail chung",
                    textColor = UiTheme.RED,
                    borderColor = UiTheme.RED_BORDER,
                    bgColor = UiTheme.RED_LIGHT
                ) {
                    dialog.dismiss()
                    disconnectRelay()
                }.apply {
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, UiTheme.dp(ctx, 10), 0, 0) }
                }
            )
        }
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        val submit = dialog.getButton(AlertDialog.BUTTON_POSITIVE) ?: return
        submit.setOnClickListener {
            val label = submit.text
            fun busy(value: Boolean) {
                dialog.setCancelable(!value)
                code.isEnabled = !value
                submit.isEnabled = !value
                submit.text = if (value) "Đang gửi…" else label
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = !value
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = !value
            }
            busy(true)
            error.visibility = View.GONE
            verify(code.text.toString()) { message ->
                if (message == null) dialog.dismiss() else {
                    busy(false)
                    error.text = message
                    error.visibility = View.VISIBLE
                    scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
        }
    }
}
