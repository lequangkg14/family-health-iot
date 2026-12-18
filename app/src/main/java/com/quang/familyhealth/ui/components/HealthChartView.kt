package com.quang.familyhealth.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import com.quang.familyhealth.model.Measurement
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Custom View vẽ đồ thị xu hướng sức khỏe (BMI, Huyết áp, Nhịp tim) trực tiếp bằng Android Canvas.
 * - Vùng màu xanh nhạt: Ngưỡng chỉ số bình thường theo chuẩn y tế.
 * - Trục ngang (X): Khoảng thời gian 7, 14 hoặc 30 ngày gần nhất.
 * - Trục dọc (Y): Giá trị chỉ số sức khỏe.
 * - Đường màu xanh dương vs xanh lá: Phân biệt nguồn Nhập tay / IoT hoặc Tâm thu / Tâm trương.
 */
class HealthChartView(context: Context) : View(context) {

    private data class ChartPoint(val t: Long, val v: Float)
    private data class ChartSeries(val color: Int, val points: List<ChartPoint>)

    private var metric: String = "BMI"
    private var days: Int = 7
    private var heightCm: Double = 165.0
    private var records: List<Measurement> = emptyList()
    private var now: Long = System.currentTimeMillis()

    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.GREEN_LIGHT
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.BORDER
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
    }
    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.TEXT_MUTED
        textSize = UiTheme.dp(context, 10).toFloat()
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiTheme.dp(context, 2).toFloat().coerceAtLeast(5f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dotFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dotStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.CARD_BG
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    fun setData(metric: String, days: Int, records: List<Measurement>, heightCm: Double, now: Long = System.currentTimeMillis()) {
        this.metric = metric
        this.days = days
        this.records = records
        this.heightCm = heightCm
        this.now = now
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = UiTheme.dp(context, 210)
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, desiredHeight)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        bandPaint.color = UiTheme.GREEN_LIGHT
        gridPaint.color = UiTheme.BORDER
        axisTextPaint.color = UiTheme.TEXT_MUTED
        dotStrokePaint.color = UiTheme.CARD_BG
        val padL = UiTheme.dp(context, 42).toFloat()
        val padR = UiTheme.dp(context, 14).toFloat()
        val padT = UiTheme.dp(context, 16).toFloat()
        val padB = UiTheme.dp(context, 28).toFloat()

        val chartW = (width - padL - padR).coerceAtLeast(10f)
        val chartH = (height - padT - padB).coerceAtLeast(10f)

        val start = now - days * 86_400_000L
        val inWindow = records
            .filter { it.timestamp in start..(now + 60_000L) }
            .sortedBy { it.timestamp }

        val hMeters = (heightCm / 100.0).coerceAtLeast(0.5)
        val series: List<ChartSeries> = when (metric) {
            "BMI" -> listOf(
                ChartSeries(
                    UiTheme.BLUE,
                    inWindow.map { ChartPoint(it.timestamp, (it.weight / (hMeters * hMeters)).toFloat()) }
                )
            )
            "Huyết áp" -> listOf(
                ChartSeries(UiTheme.BLUE, inWindow.map { ChartPoint(it.timestamp, it.systolic.toFloat()) }),
                ChartSeries(UiTheme.GREEN, inWindow.map { ChartPoint(it.timestamp, it.diastolic.toFloat()) })
            )
            else -> listOf(
                ChartSeries(
                    UiTheme.BLUE,
                    inWindow.map { ChartPoint(it.timestamp, it.pulse.toFloat()) }
                )
            )
        }

        val (bandLo, bandHi) = when (metric) {
            "BMI" -> 18.5f to 24.9f
            "Huyết áp" -> 90f to 139f
            else -> 60f to 100f
        }

        val allValues = series.flatMap { s -> s.points.map { it.v } }
        val hasData = allValues.isNotEmpty()
        var lo = if (hasData) min(allValues.min(), bandLo) else bandLo - 5f
        var hi = if (hasData) max(allValues.max(), bandHi) else bandHi + 5f
        val pad = ((hi - lo) * 0.12f).takeIf { it > 0.1f } ?: 1f
        lo = floor(lo - pad)
        hi = ceil(hi + pad)
        if (hi <= lo) hi = lo + 1f

        fun yPos(v: Float): Float {
            val clamped = v.coerceIn(lo, hi)
            return padT + ((hi - clamped) / (hi - lo)) * chartH
        }

        fun xPos(t: Long): Float {
            val span = (now - start).coerceAtLeast(1L).toFloat()
            return padL + ((t - start).toFloat() / span) * chartW
        }

        // 1. Vẽ vùng xanh an toàn
        canvas.drawRect(padL, yPos(bandHi), padL + chartW, yPos(bandLo), bandPaint)

        // 2. Vẽ các đường lưới ngang và nhãn giá trị trục Y
        val decimals = if (metric == "BMI") 1 else 0
        axisTextPaint.textAlign = Paint.Align.RIGHT
        for (i in 0..4) {
            val v = hi - (i * (hi - lo)) / 4f
            val y = padT + (i * chartH) / 4f
            canvas.drawLine(padL, y, padL + chartW, y, gridPaint)
            val label = if (decimals == 1) String.format(Locale.US, "%.1f", v) else v.toInt().toString()
            canvas.drawText(label, padL - UiTheme.dp(context, 6), y + UiTheme.dp(context, 3), axisTextPaint)
        }

        // 3. Vẽ nhãn ngày trục X
        val sdf = SimpleDateFormat("dd/MM", Locale.forLanguageTag("vi-VN"))
        axisTextPaint.textAlign = Paint.Align.CENTER
        val dateTicks = 4
        for (i in 0..dateTicks) {
            val t = start + ((now - start) * i) / dateTicks
            val x = padL + (chartW * i) / dateTicks
            canvas.drawText(sdf.format(Date(t)), x, height - UiTheme.dp(context, 6).toFloat(), axisTextPaint)
        }

        // 4. Vẽ đường nối và các điểm tròn dữ liệu
        for (s in series) {
            if (s.points.isEmpty()) continue
            if (s.points.size > 1) {
                linePaint.color = s.color
                val path = Path()
                s.points.forEachIndexed { idx, pt ->
                    val x = xPos(pt.t)
                    val y = yPos(pt.v)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, linePaint)
            }
            dotFillPaint.color = s.color
            for (pt in s.points) {
                val x = xPos(pt.t)
                val y = yPos(pt.v)
                canvas.drawCircle(x, y, UiTheme.dp(context, 4).toFloat(), dotFillPaint)
                canvas.drawCircle(x, y, UiTheme.dp(context, 4).toFloat(), dotStrokePaint)
            }
        }

        if (!hasData) {
            axisTextPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Chưa có số đo trong $days ngày qua", padL + chartW / 2f, padT + chartH / 2f, axisTextPaint)
        }
    }
}
