package com.asvkarthick.quantratings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.max

/** The score over time on coloured rating bands. Triangles mark upgrades and downgrades. */
class RatingHistoryView(context: Context) : ScrubView(context) {
    var days: List<RatingDay> = emptyList()
        set(value) { field = value; selected = -1; invalidate() }
    override val pointCount: Int get() = days.size

    private val ink = context.getColor(R.color.ink)
    private val muted = context.getColor(R.color.muted)
    private val card = context.getColor(R.color.card)
    private val up = context.getColor(R.color.up)
    private val down = context.getColor(R.color.down)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = days.size
        if (n == 0) return
        text.textSize = sp(11f)
        val h = text.textSize
        val left = BANDS.map { text.measureText(it.name) }.fold(0f, ::max) + dp(8f)
        val right = width - text.measureText("5") - dp(10f)
        val top = h * 0.6f + dp(2f)
        val bottom = height - h - dp(12f)
        val edge = dp(8f)                                    // keeps the first and last dot off the border
        plotLeft = left + edge
        plotRight = right - edge
        fun x(i: Int) = if (n < 2) (plotLeft + plotRight) / 2 else plotLeft + (plotRight - plotLeft) * i / (n - 1f)
        fun y(v: Double) = top + (bottom - top) * (1 - ((v - 1) / 4).toFloat())

        for (b in BANDS) {
            fill.color = alpha(b.color, 36)
            canvas.drawRect(left, y(b.high), right, y(b.low), fill)
            text.color = muted
            text.textAlign = Paint.Align.RIGHT
            canvas.drawText(b.name, left - dp(6f), (y(b.high) + y(b.low)) / 2 + h * 0.36f, text)
        }
        text.textAlign = Paint.Align.LEFT
        for (v in 1..5) canvas.drawText("$v", right + dp(6f), y(v.toDouble()) + h * 0.36f, text)

        text.color = muted
        canvas.drawText(Iso.day(days[0].date), left, height - dp(3f), text)
        if (n > 1) {
            text.textAlign = Paint.Align.RIGHT
            canvas.drawText(Iso.day(days[n - 1].date), right, height - dp(3f), text)
        }

        val path = Path()
        var pen = false
        for ((i, d) in days.withIndex()) {
            if (d.score.isNaN()) { pen = false; continue }
            if (pen) path.lineTo(x(i), y(d.score)) else path.moveTo(x(i), y(d.score))
            pen = true
        }
        stroke.color = ink
        stroke.strokeWidth = dp(1.6f)
        canvas.drawPath(path, stroke)
        val r = dp(if (n > 60) 2f else 3.6f)
        for ((i, d) in days.withIndex()) {
            if (d.score.isNaN()) continue
            fill.color = colorOf(d.rating)
            canvas.drawCircle(x(i), y(d.score), r, fill)
            if (d.event == RatingDay.Event.UPGRADE) triangle(canvas, x(i), y(d.score) + dp(7f), dp(8f), up)
            if (d.event == RatingDay.Event.DOWNGRADE) triangle(canvas, x(i), y(d.score) - dp(7f), -dp(8f), down)
        }

        if (selected in 0 until n) {
            stroke.color = muted
            stroke.strokeWidth = dp(1f)
            canvas.drawLine(x(selected), top, x(selected), bottom, stroke)
            val d = days[selected]
            if (!d.score.isNaN()) {
                fill.color = card
                canvas.drawCircle(x(selected), y(d.score), dp(6.5f), fill)
                fill.color = colorOf(d.rating)
                canvas.drawCircle(x(selected), y(d.score), dp(4.5f), fill)
            }
        }
    }

    /** Points towards (px, tip); height is negative for a triangle that points down. */
    private fun triangle(canvas: Canvas, px: Float, tip: Float, height: Float, color: Int) {
        fill.color = color
        canvas.drawPath(Path().apply {
            moveTo(px, tip)
            lineTo(px + dp(5f), tip + height)
            lineTo(px - dp(5f), tip + height)
            close()
        }, fill)
    }

    private class Band(val name: String, val low: Double, val high: Double) { val color = colorOf(name) }

    companion object {
        private val BANDS = listOf(Band("Strong Buy", 4.5, 5.0), Band("Buy", 3.5, 4.5), Band("Hold", 2.5, 3.5),
            Band("Sell", 1.5, 2.5), Band("Strong Sell", 1.0, 1.5))
        fun colorOf(rating: String) = Color.parseColor(when (rating) {
            "Strong Buy" -> "#0B8A5A"
            "Buy" -> "#4F9D74"
            "Hold" -> "#C9971A"
            "Sell" -> "#D9682B"
            "Strong Sell" -> "#D33A2C"
            else -> "#9AA5B1"
        })
    }
}
