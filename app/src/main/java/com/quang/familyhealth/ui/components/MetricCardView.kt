package com.quang.familyhealth.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Thẻ hiển thị từng chỉ số sức khỏe (BMI, Huyết áp, Nhịp tim) kèm biểu đồ đường thu nhỏ (Sparkline).
 */
object MetricCardView {

    fun create(
        ctx: Context,
        title: String,
        value: String,
        unit: String,
        status: String,
        accentColor: Int,
        badgeBgColor: Int,
        trendNote: String,
        sparkPoints: List<Float>
    ): LinearLayout {
        val card = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 10)

        // Hàng 1: Tiêu đề bên trái + Nhãn trạng thái bên phải
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(ctx).apply {
                text = title
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiTheme.TEXT_SECONDARY)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(UiTheme.createBadge(ctx, status, badgeBgColor, accentColor))
        }
        card.addView(topRow)

        // Hàng 2: Giá trị lớn + Đơn vị + Đường Sparkline
        val midRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 6))

            val valBox = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(ctx).apply {
                    text = value
                    textSize = 26f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                })
                addView(TextView(ctx).apply {
                    text = " $unit"
                    textSize = 12f
                    setTextColor(UiTheme.TEXT_MUTED)
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 4))
                })
            }
            addView(valBox)
            addView(SparklineView(ctx, sparkPoints, accentColor).apply {
                layoutParams = LinearLayout.LayoutParams(UiTheme.dp(ctx, 90), UiTheme.dp(ctx, 30))
            })
        }
        card.addView(midRow)

        // Hàng 3: Ghi chú xu hướng
        card.addView(TextView(ctx).apply {
            text = "✓ $trendNote"
            textSize = 11.5f
            setTextColor(UiTheme.TEXT_MUTED)
        })

        return card
    }

    /** Vẽ đường xu hướng mini bằng Canvas thuần Kotlin. */
    private class SparklineView(
        ctx: Context,
        private val points: List<Float>,
        private val strokeColor: Int
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (points.size < 2) return
            val min = points.minOrNull() ?: 0f
            val max = points.maxOrNull() ?: 1f
            val range = (max - min).takeIf { it > 0.001f } ?: 1f
            val pad = 6f
            val w = width - pad * 2
            val h = height - pad * 2
            val path = Path()
            points.forEachIndexed { idx, v ->
                val x = pad + (idx.toFloat() / (points.size - 1)) * w
                val y = pad + (1f - (v - min) / range) * h
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, paint)
        }
    }
}
