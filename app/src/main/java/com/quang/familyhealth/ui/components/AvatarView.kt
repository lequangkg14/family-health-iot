package com.quang.familyhealth.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Thành phần hiển thị ảnh đại diện (Avatar) hình tròn:
 * - Nếu hồ sơ có ảnh [avatarBase64] chọn từ thư viện điện thoại -> vẽ ảnh tròn.
 * - Ngược lại -> hiển thị vòng tròn màu kèm chữ cái đầu tên thành viên.
 */
object AvatarView {
    private val PALETTE = listOf(
        Color.parseColor("#3B7FF1"),
        Color.parseColor("#27B885"),
        Color.parseColor("#F08A3C"),
        Color.parseColor("#8B5CF6")
    )

    private val bitmapCache = LinkedHashMap<Int, Bitmap>()

    private fun decodeCircularBitmap(base64: String): Bitmap? {
        val key = base64.hashCode()
        synchronized(bitmapCache) {
            bitmapCache[key]?.let { return it }
        }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val size = minOf(src.width, src.height)
            val x = (src.width - size) / 2
            val y = (src.height - size) / 2
            val square = if (src.width == src.height) src else Bitmap.createBitmap(src, x, y, size, size)

            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            val r = size / 2f
            canvas.drawCircle(r, r, r, paint)

            synchronized(bitmapCache) {
                if (bitmapCache.size > 32) {
                    val firstKey = bitmapCache.keys.firstOrNull()
                    if (firstKey != null) bitmapCache.remove(firstKey)
                }
                bitmapCache[key] = output
            }
            output
        } catch (_: Exception) {
            null
        }
    }

    fun create(
        ctx: Context,
        name: String,
        avatarIndex: Int,
        sizeDp: Int = 42,
        avatarBase64: String? = null
    ): View {
        val sizePx = UiTheme.dp(ctx, sizeDp)
        if (!avatarBase64.isNullOrBlank()) {
            val circleBmp = decodeCircularBitmap(avatarBase64)
            if (circleBmp != null) {
                return ImageView(ctx).apply {
                    setImageBitmap(circleBmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                }
            }
        }

        val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val color = PALETTE[(avatarIndex.coerceAtLeast(0)) % PALETTE.size]

        return TextView(ctx).apply {
            text = letter
            textSize = (sizeDp * 0.4f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        }
    }
}
