package com.quang.familyhealth.ui.components

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Hệ thống màu sắc và các hàm tạo thành phần giao diện chuẩn (Design System) bằng Kotlin thuần.
 * Hỗ trợ đầy đủ cả Giao diện Sáng (Light Mode) và Giao diện Tối (Dark Mode).
 */
object UiTheme {
    var isDarkMode: Boolean = false

    // Bảng màu chủ đạo (Medical Blue & Fresh Mint - Light / Dark)
    val BG_PAGE: Int get() = if (isDarkMode) Color.parseColor("#0F172A") else Color.parseColor("#F4F7FC")
    val CARD_BG: Int get() = if (isDarkMode) Color.parseColor("#1E293B") else Color.WHITE
    val SURFACE_SUBTLE: Int get() = if (isDarkMode) Color.parseColor("#162033") else Color.parseColor("#F8FAFE")
    val CHIP_BG: Int get() = if (isDarkMode) Color.parseColor("#273449") else Color.parseColor("#F1F5FB")
    val INPUT_BG: Int get() = if (isDarkMode) Color.parseColor("#162033") else Color.parseColor("#FCFDFE")
    val INPUT_READONLY_BG: Int get() = if (isDarkMode) Color.parseColor("#1A2438") else Color.parseColor("#F1F4FA")
    val BORDER: Int get() = if (isDarkMode) Color.parseColor("#334155") else Color.parseColor("#E3EAF5")
    val TEXT_PRIMARY: Int get() = if (isDarkMode) Color.parseColor("#F1F5F9") else Color.parseColor("#1B2A4A")
    val TEXT_SECONDARY: Int get() = if (isDarkMode) Color.parseColor("#94A3B8") else Color.parseColor("#6C7B92")
    val TEXT_MUTED: Int get() = if (isDarkMode) Color.parseColor("#64748B") else Color.parseColor("#93A1B7")

    val BLUE: Int get() = if (isDarkMode) Color.parseColor("#3B82F6") else Color.parseColor("#2768ED")
    val BLUE_LIGHT: Int get() = if (isDarkMode) Color.parseColor("#172A4E") else Color.parseColor("#EDF4FF")
    val BLUE_BORDER: Int get() = if (isDarkMode) Color.parseColor("#264980") else Color.parseColor("#CFE1FD")
    val GREEN: Int get() = if (isDarkMode) Color.parseColor("#22C58B") else Color.parseColor("#1F9D63")
    val GREEN_LIGHT: Int get() = if (isDarkMode) Color.parseColor("#123126") else Color.parseColor("#EAF8F0")
    val GREEN_BORDER: Int get() = if (isDarkMode) Color.parseColor("#1F5B42") else Color.parseColor("#BCE6CE")
    val ORANGE: Int get() = if (isDarkMode) Color.parseColor("#F59E42") else Color.parseColor("#E5882E")
    val ORANGE_LIGHT: Int get() = if (isDarkMode) Color.parseColor("#3A2514") else Color.parseColor("#FFF5EA")
    val ORANGE_BORDER: Int get() = if (isDarkMode) Color.parseColor("#6B4521") else Color.parseColor("#F5DAB8")
    val RED: Int get() = if (isDarkMode) Color.parseColor("#F25C66") else Color.parseColor("#D93F48")
    val RED_LIGHT: Int get() = if (isDarkMode) Color.parseColor("#3B1A20") else Color.parseColor("#FFEEEE")
    val RED_BORDER: Int get() = if (isDarkMode) Color.parseColor("#6E2B35") else Color.parseColor("#F5C6C8")
    val PURPLE: Int get() = if (isDarkMode) Color.parseColor("#9A7BFF") else Color.parseColor("#7C4DFF")
    val PURPLE_LIGHT: Int get() = if (isDarkMode) Color.parseColor("#2B1E4A") else Color.parseColor("#F2EEFF")

    fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density).toInt()

    fun roundedBg(fillColor: Int, radiusDp: Int, strokeColor: Int? = null, strokeWidthDp: Int = 1, ctx: Context): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(fillColor)
            if (strokeColor != null) {
                setStroke(dp(ctx, strokeWidthDp), strokeColor)
            }
        }
    }

    /** Tạo thẻ Card trắng bo góc có viền nhẹ và padding chuẩn. */
    fun createCard(ctx: Context, paddingDp: Int = 16, bottomMarginDp: Int = 12): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(CARD_BG, 14, BORDER, 1, ctx)
            val pad = dp(ctx, paddingDp)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(ctx, bottomMarginDp))
            }
        }
    }

    /** Tạo hộp thông báo trạng thái (xanh/đỏ/vàng nhạt). */
    fun createNoticeBox(ctx: Context, text: String, bgColor: Int, textColor: Int, borderColor: Int): TextView {
        return TextView(ctx).apply {
            this.text = text
            textSize = 13f
            setTextColor(textColor)
            background = roundedBg(bgColor, 10, borderColor, 1, ctx)
            val pH = dp(ctx, 12)
            val pV = dp(ctx, 10)
            setPadding(pH, pV, pH, pV)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(ctx, 6), 0, dp(ctx, 8))
            }
        }
    }

    /** Tạo nhãn trạng thái dạng viên thuốc (Pill Badge). */
    fun createBadge(ctx: Context, text: String, bgColor: Int, textColor: Int): TextView {
        return TextView(ctx).apply {
            this.text = text
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColor)
            background = roundedBg(bgColor, 50, null, 0, ctx)
            setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    /** Tạo nút bấm chính (màu xanh dương chủ đạo). */
    fun createPrimaryButton(ctx: Context, label: String, bgColor: Int = BLUE, onClick: () -> Unit): TextView {
        return TextView(ctx).apply {
            text = label
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBg(bgColor, 10, null, 0, ctx)
            setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    /** Tạo nút bấm phụ (nền trắng/xanh nhạt hoặc nền tối, có viền). */
    fun createSecondaryButton(
        ctx: Context,
        label: String,
        textColor: Int = TEXT_PRIMARY,
        borderColor: Int = BORDER,
        bgColor: Int = SURFACE_SUBTLE,
        onClick: () -> Unit
    ): TextView {
        return TextView(ctx).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = roundedBg(bgColor, 10, borderColor, 1, ctx)
            setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    /** Tạo ô nhập liệu bo góc kèm tiêu đề phía trên. */
    fun createLabeledInput(
        ctx: Context,
        label: String,
        hint: String = "",
        initialValue: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        readOnly: Boolean = false
    ): Pair<LinearLayout, EditText> {
        val wrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(ctx, 10))
            }
        }
        val tv = TextView(ctx).apply {
            text = label
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(TEXT_SECONDARY)
            setPadding(0, 0, 0, dp(ctx, 5))
        }
        val et = EditText(ctx).apply {
            this.hint = hint
            setText(initialValue)
            this.inputType = inputType
            textSize = 14f
            setTextColor(if (readOnly) TEXT_SECONDARY else TEXT_PRIMARY)
            setHintTextColor(TEXT_MUTED)
            background = roundedBg(
                if (readOnly) INPUT_READONLY_BG else INPUT_BG,
                9,
                BORDER,
                1,
                ctx
            )
            setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
            if (readOnly) {
                isFocusable = false
                isClickable = false
            }
        }
        wrapper.addView(tv)
        wrapper.addView(et)
        return wrapper to et
    }

    fun createPasswordInput(ctx: Context, label: String, hint: String): Pair<LinearLayout, EditText> {
        val (box, field) = createLabeledInput(
            ctx, label, hint, inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )
        box.removeView(field)
        field.setSingleLine(true)
        field.transformationMethod = PasswordTransformationMethod.getInstance()
        field.setPaddingRelative(dp(ctx, 12), dp(ctx, 12), dp(ctx, 68), dp(ctx, 12))
        val frame = FrameLayout(ctx)
        frame.addView(field, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(TextView(ctx).apply {
            text = "Hiện"
            contentDescription = "Hiện $label"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(BLUE)
            gravity = Gravity.CENTER
            isFocusable = true
            setOnClickListener {
                val start = field.selectionStart
                val end = field.selectionEnd
                val show = field.transformationMethod is PasswordTransformationMethod
                field.transformationMethod = if (show) null else PasswordTransformationMethod.getInstance()
                if (start >= 0 && end >= 0) field.setSelection(start, end)
                text = if (show) "Ẩn" else "Hiện"
                contentDescription = "$text $label"
            }
        }, FrameLayout.LayoutParams(dp(ctx, 64), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END))
        box.addView(frame)
        return box to field
    }

    /** Tạo tiêu đề phân mục nhỏ. */
    fun createSectionHeader(ctx: Context, title: String, subtitle: String? = null): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(ctx, 4), 0, dp(ctx, 10))
            addView(TextView(ctx).apply {
                text = title
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(TEXT_PRIMARY)
            })
            if (!subtitle.isNullOrEmpty()) {
                addView(TextView(ctx).apply {
                    text = subtitle
                    textSize = 12f
                    setTextColor(TEXT_SECONDARY)
                    setPadding(0, dp(ctx, 2), 0, 0)
                })
            }
        }
    }

    /** Tạo đường kẻ ngang mảnh phân cách các hàng. */
    fun createDivider(ctx: Context): View {
        return View(ctx).apply {
            setBackgroundColor(BORDER)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(ctx, 1)
            ).apply {
                setMargins(0, dp(ctx, 8), 0, dp(ctx, 8))
            }
        }
    }

    /** Tạo AlertDialog.Builder tự thích ứng Light / Dark Mode. */
    fun createAlertDialogBuilder(ctx: Context): AlertDialog.Builder {
        val theme = if (isDarkMode) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }
        return AlertDialog.Builder(ctx, theme)
    }

    /** Tạo ArrayAdapter cho Spinner tự thích ứng chữ & nền Light / Dark Mode. */
    fun createSpinnerAdapter(ctx: Context, items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_dropdown_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                (v as? TextView)?.setTextColor(TEXT_PRIMARY)
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent)
                (v as? TextView)?.apply {
                    setTextColor(TEXT_PRIMARY)
                    setBackgroundColor(CARD_BG)
                }
                return v
            }
        }
    }

    fun formatAgo(ts: Long?, now: Long = System.currentTimeMillis()): String {
        if (ts == null) return "Chưa có"
        val sec = ((now - ts) / 1000L).coerceAtLeast(0L)
        return when {
            sec < 10 -> "Vừa xong"
            sec < 60 -> "$sec giây trước"
            sec < 3600 -> "${sec / 60} phút trước"
            sec < 86400 -> "${sec / 3600} giờ trước"
            else -> "${sec / 86400} ngày trước"
        }
    }
}
