package com.asvkarthick.quantratings

import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import java.util.Locale

/** The price card: latest price, change, range buttons and the chart. */
class ChartCard(private val kit: Kit, savedRange: String?) {
    var range: Range? = Range.values().firstOrNull { it.name == savedRange }; private set
    private var chart: PriceChart? = null

    private val price = kit.text("", 26f, R.color.ink, bold = true)
    private val change = kit.text("", 14f, R.color.muted)
    private val foot = kit.text("", 12f, R.color.muted)
    private val message = kit.text(LOADING, 13f, R.color.muted)
    private val plot = PriceChartView(kit.activity)
    private val buttons = Choices(kit, Range.values().toList(), { it.label }) { range = it; draw() }
    private val body = kit.column().apply {
        visibility = View.GONE
        addView(price)
        addView(change)
        addView(buttons.view, kit.fill().apply { topMargin = kit.dp(4); bottomMargin = kit.dp(4) })
        addView(plot, LinearLayout.LayoutParams(MATCH_PARENT, kit.dp(230)))
        addView(foot)
    }
    val view = kit.card().apply {
        addView(body)
        addView(message)
    }

    init { plot.onSelect = ::headline }

    fun show(newChart: PriceChart?, note: String?, finished: Boolean) {
        if (newChart != null) { chart = newChart; draw() }
        message.text = note ?: if (chart == null && !finished) LOADING else ""
        message.visibility = if (message.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun draw() {
        val c = chart ?: return
        val r = range?.takeIf(c::has) ?: listOf(Range.D1, Range.Y1, Range.ALL).firstOrNull(c::has) ?: return
        body.visibility = View.VISIBLE
        val s = c.series(r)
        plot.series = s
        buttons.select(r, c::has)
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
        change.setTextColor(kit.color(if (diff >= 0) R.color.up else R.color.down))
    }

    private companion object { const val LOADING = "Loading prices, statistics and earnings…" }
}
