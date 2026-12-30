package com.asvkarthick.quantratings

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.View
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Estimated against reported earnings per share for each quarter, and the estimate for the next one. */
class EpsChartView(context: Context) : View(context) {
    private var quarters: List<Quarter> = emptyList()
    private var next: NextReport? = null
    private var currency = "USD"

    fun show(e: Earnings, cur: String) {
        quarters = e.quarters
        next = e.next?.takeIf { !it.eps.isNaN() }
        currency = cur
        invalidate()
    }

    private val muted = context.getColor(R.color.muted)
    private val line = context.getColor(R.color.line)
    private val card = context.getColor(R.color.card)
    private val up = context.getColor(R.color.up)
    private val down = context.getColor(R.color.down)
    private val mark = context.getColor(R.color.mark)
    private val density = resources.displayMetrics
    private fun dp(v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, density)
    private fun sp(v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, density)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val coming = next
        val slots = quarters.size + if (coming != null) 1 else 0
        val values = quarters.flatMap { listOf(it.estimate, it.actual) }.filter { !it.isNaN() } + listOfNotNull(coming?.eps)
        if (values.isEmpty()) return
        var lo = values.minOrNull() ?: return
        var hi = values.maxOrNull() ?: return
        val room = ((hi - lo) * 0.15).let { if (it > 0) it else if (hi != 0.0) abs(hi) * 0.1 else 0.1 }
        lo -= room
        hi += room
        val step = PriceChart.niceStep(hi - lo)
        val first = ceil(lo / step).toLong()
        val grid = generateSequence(first) { it + 1 }.map { it * step }.takeWhile { it <= hi }.toList()

        text.textSize = sp(11f)
        val h = text.textSize
        val left = grid.map { text.measureText(Format.money(it, currency)) }.fold(0f, ::max) + dp(6f)
        val right = width.toFloat()
        val dot = dp(5.5f)
        val top = h + dot + dp(9f)
        val bottom = height - 2 * h - dp(12f)
        val slot = (right - left) / slots
        fun x(i: Int) = left + slot * (i + 0.5f)
        fun y(v: Double) = top + (bottom - top) * (1 - ((v - lo) / (hi - lo)).toFloat())

        text.color = muted
        text.textAlign = Paint.Align.RIGHT
        stroke.pathEffect = null
        stroke.strokeWidth = dp(1f)
        for (g in grid) {
            stroke.color = if (g == 0.0 && lo < 0) muted else line
            canvas.drawLine(left, y(g), right, y(g), stroke)
            canvas.drawText(Format.money(g, currency), left - dp(6f), y(g) + h * 0.36f, text)
        }
        text.textAlign = Paint.Align.CENTER

        // Surprise labels lose their decimals, then disappear, when the columns are too narrow for them.
        val wide = sp(10f)
        text.textSize = wide
        val labels = listOf(1, 0).map { digits -> quarters.map { if (it.surprise.isNaN()) "" else (if (it.surprise > 0) "+" else "") + Format.fixed(it.surprise, digits) + "%" } }
            .firstOrNull { all -> all.all { text.measureText(it) <= slot - dp(1f) } }

        for ((i, q) in quarters.withIndex()) {
            val color = when (q.result) { "beat" -> up; "miss" -> down; "inline" -> muted; else -> mark }
            if (!q.estimate.isNaN() && !q.actual.isNaN()) {
                stroke.color = alpha(color, 115)
                stroke.strokeWidth = dp(2f)
                canvas.drawLine(x(i), y(q.estimate), x(i), y(q.actual), stroke)
            }
            if (!q.estimate.isNaN()) ring(canvas, x(i), y(q.estimate), dot, muted)
            if (!q.actual.isNaN()) { fill.color = color; canvas.drawCircle(x(i), y(q.actual), dot, fill) }
            val label = labels?.get(i) ?: ""
            if (label.isNotEmpty()) {
                val above = min(if (q.estimate.isNaN()) bottom else y(q.estimate), if (q.actual.isNaN()) bottom else y(q.actual))
                text.textSize = wide
                text.color = color
                canvas.drawText(label, x(i), above - dot - dp(4f), text)
            }
            period(canvas, q.period, x(i), h, muted)
        }
        if (coming != null) {
            val i = quarters.size
            stroke.pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(2f)), 0f)
            ring(canvas, x(i), y(coming.eps), dot, mark)
            stroke.pathEffect = null
            period(canvas, "Next", x(i), h, mark)
        }
    }

    private fun ring(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        fill.color = card
        canvas.drawCircle(cx, cy, r, fill)
        stroke.color = color
        stroke.strokeWidth = dp(1.8f)
        canvas.drawCircle(cx, cy, r, stroke)
    }

    /** "Sep '26" on two lines. */
    private fun period(canvas: Canvas, label: String, cx: Float, h: Float, color: Int) {
        text.textSize = h
        text.color = color
        val parts = label.split(" ")
        canvas.drawText(parts[0], cx, height - h - dp(5f), text)
        if (parts.size > 1) canvas.drawText(parts[1], cx, height - dp(3f), text)
    }

    private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)
}
