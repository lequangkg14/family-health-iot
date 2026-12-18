package com.quang.familyhealth.ui.components

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.Esp32Connection

/**
 * Thẻ trạng thái kết nối Thiết bị IoT (ESP32) hiển thị trên Trang chủ và Cài đặt.
 */
object DeviceCardView {

    fun create(
        ctx: Context,
        connection: Esp32Connection,
        onClick: () -> Unit
    ): LinearLayout {
        val online = connection.online
        val card = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Biểu tượng WiFi / IoT bên trái
        val iconBox = TextView(ctx).apply {
            text = "IoT"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (online) UiTheme.GREEN else UiTheme.BLUE)
            gravity = Gravity.CENTER
            background = UiTheme.roundedBg(
                if (online) UiTheme.GREEN_LIGHT else UiTheme.BLUE_LIGHT,
                12,
                null,
                0,
                ctx
            )
            val sz = UiTheme.dp(ctx, 42)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                setMargins(0, 0, UiTheme.dp(ctx, 12), 0)
            }
        }
        row.addView(iconBox)

        // Thông tin trạng thái
        val infoCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(ctx).apply {
                text = connection.name
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_PRIMARY)
            })

            val statusRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 3), 0, 0)

                val dot = View(ctx).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (online) UiTheme.GREEN else Color.parseColor("#B0B9C7"))
                    }
                    val dSz = UiTheme.dp(ctx, 8)
                    layoutParams = LinearLayout.LayoutParams(dSz, dSz).apply {
                        setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                    }
                }
                addView(dot)
                addView(TextView(ctx).apply {
                    text = connection.label
                    textSize = 12f
                    setTextColor(if (online) UiTheme.GREEN else UiTheme.TEXT_SECONDARY)
                })
            }
            addView(statusRow)
        }
        row.addView(infoCol)

        row.addView(TextView(ctx).apply {
            text = "›"
            textSize = 22f
            setTextColor(UiTheme.TEXT_MUTED)
        })

        card.addView(row)
        return card
    }
}
