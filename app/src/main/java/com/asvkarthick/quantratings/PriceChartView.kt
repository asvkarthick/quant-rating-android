package com.asvkarthick.quantratings

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws a ChartSeries like the website: green above the dashed line, red below. Slide sideways to read a point. */
class PriceChartView(context: Context) : View(context) {
    var series: ChartSeries? = null
        set(value) { field = value; selected = -1; invalidate() }

    /** Called with a point number while sliding, and with -1 when the finger is lifted. */
    var onSelect: (Int) -> Unit = {}

    private var selected = -1
    private val up = context.getColor(R.color.up)
    private val down = context.getColor(R.color.down)
    private val muted = context.getColor(R.color.muted)
    private val line = context.getColor(R.color.line)
    private val card = context.getColor(R.color.card)
    private val tagInk = context.getColor(R.color.tag_ink)

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(11f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val dash = DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f)

    private var plotLeft = 0f
    private var plotRight = 1f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = series ?: return
        val n = s.values.size
        var lo = min(s.values.minOrNull() ?: return, s.base)
        var hi = max(s.values.maxOrNull() ?: return, s.base)
        val room = ((hi - lo) * 0.06).let { if (it > 0) it else hi * 0.01 }
        lo -= room
        hi += room

        val step = PriceChart.niceStep(hi - lo)
        val lineHeight = text.textSize
        val tagHeight = lineHeight + dp(7f)
        val tagWidth = max(text.measureText(number(hi)), text.measureText(number(lo))) + dp(12f)
        val left = dp(2f)
        val right = width - tagWidth - dp(2f)
        val top = tagHeight / 2 + dp(2f)
        val bottom = height - lineHeight - dp(10f)
        plotLeft = left
        plotRight = right
        fun x(i: Int) = left + (right - left) * (if (n < 2) 0f else i / (n - 1f))
        fun y(v: Double) = top + (bottom - top) * (1 - ((v - lo) / (hi - lo)).toFloat())
        val yBase = y(s.base)
        val yLast = y(s.last)

        // Price tags must not cover each other: move the last-price tag away from the dashed-line tag.
        var lastTag = yLast
        if (abs(yLast - yBase) < tagHeight + dp(1f)) {
            val away = tagHeight + dp(1f)
            lastTag = if (yLast <= yBase) yBase - away else yBase + away
            if (lastTag - tagHeight / 2 < 0) lastTag = yBase + away
            if (lastTag + tagHeight / 2 > height) lastTag = yBase - away
        }

        // Grid and price scale
        text.color = muted
        text.textAlign = Paint.Align.LEFT
        stroke.pathEffect = null
        stroke.color = line
        stroke.strokeWidth = dp(1f)
        var g = ceil(lo / step) * step
        while (g <= hi) {
            canvas.drawLine(left, y(g), right, y(g), stroke)
            if (abs(y(g) - yBase) > tagHeight && abs(y(g) - lastTag) > tagHeight)
                canvas.drawText(number(g), right + dp(7f), y(g) + lineHeight * 0.36f, text)
            g += step
        }

        // Dates or times: skip any label that would touch the one before it
        var free = 0f
        for (part in 0..3) {
            val i = (part * 0.25 * (n - 1)).roundToInt()
            val label = s.labels[i]
            val w = text.measureText(label)
            val from = if (part == 0) left else x(i) - w / 2
            if (part > 0 && from < free || from + w > width) continue
            canvas.drawText(label, from, height - dp(3f), text)
            free = from + w + dp(8f)
        }

        // Line and shading, once clipped above the dashed line and once below
        val path = Path()
        for (i in 0 until n) if (i == 0) path.moveTo(x(i), y(s.values[i])) else path.lineTo(x(i), y(s.values[i]))
        val area = Path(path)
        area.lineTo(x(n - 1), yBase)
        area.lineTo(x(0), yBase)
        area.close()
        for (above in listOf(true, false)) {
            val color = if (above) up else down
            val edge = if (above) top else bottom
            canvas.save()
            canvas.clipRect(0f, if (above) 0f else yBase, width.toFloat(), if (above) yBase else height.toFloat())
            if (abs(edge - yBase) >= 1f) {
                fill.shader = LinearGradient(0f, edge, 0f, yBase, alpha(color, 90), alpha(color, 10), Shader.TileMode.CLAMP)
                canvas.drawPath(area, fill)
                fill.shader = null
            }
            stroke.color = color
            stroke.strokeWidth = dp(1.8f)
            canvas.drawPath(path, stroke)
            canvas.restore()
        }

        // Dashed line, drawn as a path because old versions ignore dashes in drawLine
        stroke.color = muted
        stroke.strokeWidth = dp(1f)
        stroke.pathEffect = dash
        canvas.drawPath(Path().apply { moveTo(left, yBase); lineTo(right, yBase) }, stroke)
        stroke.pathEffect = null

        // Earnings reports
        text.textAlign = Paint.Align.CENTER
        for (m in s.marks) {
            val color = when (m.result) { "beat" -> up; "miss" -> down; else -> muted }
            val r = lineHeight * 0.72f
            val cy = bottom - r - dp(1f)
            fill.color = card
            canvas.drawCircle(x(m.index), cy, r, fill)
            stroke.color = color
            stroke.strokeWidth = dp(1.4f)
            canvas.drawCircle(x(m.index), cy, r, stroke)
            text.color = color
            canvas.drawText("E", x(m.index), cy + lineHeight * 0.36f, text)
        }

        // Tags and the last point
        val lastColor = if (s.last >= s.base) up else down
        fun tag(cy: Float, color: Int, ink: Int, label: String) {
            fill.color = color
            canvas.drawRoundRect(RectF(right + dp(2f), cy - tagHeight / 2, width.toFloat(), cy + tagHeight / 2), dp(4f), dp(4f), fill)
            text.color = ink
            canvas.drawText(label, right + dp(2f) + (width - right - dp(2f)) / 2, cy + lineHeight * 0.36f, text)
        }
        tag(yBase, BASE_TAG, 0xFFFFFFFF.toInt(), number(s.base))
        tag(lastTag, lastColor, tagInk, number(s.last))
        fill.color = lastColor
        canvas.drawCircle(x(n - 1), yLast, dp(3.5f), fill)

        // Point under the finger
        if (selected in 0 until n) {
            stroke.color = muted
            stroke.strokeWidth = dp(1f)
            canvas.drawLine(x(selected), top, x(selected), bottom, stroke)
            fill.color = card
            canvas.drawCircle(x(selected), y(s.values[selected]), dp(6f), fill)
            fill.color = if (s.values[selected] >= s.base) up else down
            canvas.drawCircle(x(selected), y(s.values[selected]), dp(4f), fill)
        }
    }

    private var downX = 0f
    private var downY = 0f
    private var sliding = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; sliding = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (!sliding && dx > slop && dx > abs(event.y - downY)) {
                    sliding = true                           // sideways: keep the page from scrolling
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (sliding) select(indexAt(event.x))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { sliding = false; select(-1) }
        }
        return true
    }

    private fun indexAt(px: Float): Int {
        val n = series?.values?.size ?: return -1
        return ((px - plotLeft) / (plotRight - plotLeft) * (n - 1)).roundToInt().coerceIn(0, n - 1)
    }

    private fun select(i: Int) {
        if (i == selected) return
        selected = i
        invalidate()
        onSelect(i)
    }

    private fun number(v: Double) = String.format(Locale.US, "%,.2f", v)
    private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

    private companion object { const val BASE_TAG = 0xFF3D4650.toInt() }
}
