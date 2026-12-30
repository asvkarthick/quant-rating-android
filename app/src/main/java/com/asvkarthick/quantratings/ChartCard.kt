package com.asvkarthick.quantratings

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt

/** The price card on the detail screen: latest price, change, range buttons and the chart. */
class ChartCard(private val activity: Activity, savedRange: String?) {
    var range: Range? = Range.values().firstOrNull { it.name == savedRange }; private set
    private var chart: PriceChart? = null

    private val price = text(26f, R.color.ink, bold = true)
    private val change = text(14f, R.color.muted)
    private val foot = text(12f, R.color.muted)
    private val message = text(13f, R.color.muted)
    private val plot = PriceChartView(activity)
    private val buttons = Range.values().map { r ->
        text(13f, R.color.ink, bold = true).apply {
            text = r.label
            gravity = Gravity.CENTER
            setOnClickListener { range = r; draw() }
        }
    }
    private val body = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        addView(price)
        addView(change)
        val row = LinearLayout(activity)
        for (b in buttons) row.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f))
        addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(4) })
        addView(plot, LinearLayout.LayoutParams(MATCH_PARENT, dp(230)))
        addView(foot)
    }
    val view = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.card)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        addView(body)
        addView(message)
    }

    init {
        message.text = "Loading the price chart…"
        plot.onSelect = ::headline
    }

    fun show(newChart: PriceChart?, note: String?, finished: Boolean) {
        if (newChart != null) { chart = newChart; draw() }
        message.text = note ?: if (chart == null && !finished) "Loading the price chart…" else ""
        message.visibility = if (message.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun draw() {
        val c = chart ?: return
        val r = range?.takeIf(c::has) ?: listOf(Range.D1, Range.Y1, Range.ALL).firstOrNull(c::has) ?: return
        body.visibility = View.VISIBLE
        val s = c.series(r)
        plot.series = s
        for ((i, b) in buttons.withIndex()) {
            val item = Range.values()[i]
            b.isEnabled = c.has(item)
            b.alpha = if (b.isEnabled) 1f else 0.35f
            b.isSelected = item == r
            b.setTextColor(activity.getColor(if (item == r) R.color.on_accent else R.color.ink))
            if (item == r) b.setBackgroundResource(R.drawable.range_on) else b.background = null
        }
        var note = "Dashed line: ${s.baseLabel} ${Format.price(s.base, c.currency)} · ${s.note}"
        if (s.marks.isNotEmpty()) note += " · E: earnings report, green beat, red miss"
        foot.text = note
        headline(-1)
        plot.contentDescription = "Price chart, ${r.label}. ${price.text}, ${change.text}"
    }

    /** Latest price, or the price at point i while a finger slides over the chart. */
    private fun headline(i: Int) {
        val c = chart ?: return
        val s = plot.series ?: return
        val v = if (i in s.values.indices) s.values[i] else s.last
        val diff = v - s.base
        price.text = Format.price(v, c.currency)
        change.text = String.format(Locale.US, "%+,.2f (%+.2f%%)", diff, if (s.base != 0.0) diff / s.base * 100 else 0.0) +
            " ${s.range.label} · " + if (i in s.labels.indices) s.labels[i] else s.lastLabel
        change.setTextColor(activity.getColor(if (diff >= 0) R.color.up else R.color.down))
    }

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).roundToInt()
    private fun text(size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        textSize = size
        setTextColor(activity.getColor(color))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
}
