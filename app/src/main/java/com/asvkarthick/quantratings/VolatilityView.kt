package com.asvkarthick.quantratings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.max

/** Small line of the 20-day volatility over the last 12 months. The dashed line is the one-year level. */
class VolatilityView(context: Context) : ScrubView(context) {
    var data: Volatility? = null
        set(value) { field = value; selected = -1; invalidate() }
    override val pointCount: Int get() = data?.values?.size ?: 0

    private val muted = context.getColor(R.color.muted)
    private val ink = context.getColor(R.color.ink)
    private val mark = context.getColor(R.color.mark)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val v = data ?: return
        val n = v.values.size
        if (n < 2) return
        text.textSize = sp(11f)
        val h = text.textSize
        var lo = v.values.minOrNull() ?: return
        var hi = v.values.maxOrNull() ?: return
        if (hi - lo < 1e-6) { hi += 0.01; lo -= 0.01 }
        val i = if (selected in 0 until n) selected else n - 1    // the latest value, or the one under the finger
        val label = percent(v.values[i])
        val yearLabel = "1y " + percent(v.oneYear)
        plotLeft = dp(2f)
        plotRight = width - max(text.measureText(label), text.measureText("1y 100%")) - dp(10f)
        val top = h * 0.6f + dp(2f)
        val bottom = height - h - dp(10f)
        fun x(i: Int) = plotLeft + (plotRight - plotLeft) * i / (n - 1f)
        fun y(p: Double) = top + (bottom - top) * (1 - ((p - lo) / (hi - lo)).toFloat())

        text.color = muted
        text.textAlign = Paint.Align.LEFT
        if (v.oneYear > lo && v.oneYear < hi) {
            stroke.color = muted
            stroke.strokeWidth = dp(1f)
            stroke.pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f)
            canvas.drawPath(Path().apply { moveTo(plotLeft, y(v.oneYear)); lineTo(plotRight, y(v.oneYear)) }, stroke)
            stroke.pathEffect = null
            if (abs(y(v.oneYear) - y(v.values[i])) > h) canvas.drawText(yearLabel, plotRight + dp(7f), y(v.oneYear) + h * 0.36f, text)
        }
        canvas.drawText(if (i == n - 1) Iso.day(v.dates[0]) else Iso.day(v.dates[i]), plotLeft, height - dp(2f), text)
        text.textAlign = Paint.Align.RIGHT
        canvas.drawText(Iso.day(v.dates[n - 1]), plotRight, height - dp(2f), text)

        val path = Path()
        for (k in 0 until n) if (k == 0) path.moveTo(x(k), y(v.values[k])) else path.lineTo(x(k), y(v.values[k]))
        stroke.color = mark
        stroke.strokeWidth = dp(1.8f)
        canvas.drawPath(path, stroke)
        fill.color = mark
        canvas.drawCircle(x(i), y(v.values[i]), dp(3.5f), fill)
        text.textAlign = Paint.Align.LEFT
        text.color = ink
        canvas.drawText(label, plotRight + dp(7f), y(v.values[i]) + h * 0.36f, text)
    }

    private fun percent(v: Double) = if (v.isNaN()) Format.NONE else Format.fixed(v * 100, 0) + "%"
}
