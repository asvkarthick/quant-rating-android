package com.asvkarthick.quantratings

import android.content.res.ColorStateList
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import kotlin.math.roundToInt

/** Factor tiles: grade, bar and percentile, three in a row. */
fun factorTiles(kit: Kit, item: Item): View = kit.column().apply {
    val factors = (if (item.etf) Factors.etf else Factors.stock).entries.toList()
    for (group in factors.chunked(3)) {
        val row = LinearLayout(kit.activity)
        for (i in 0..2) {
            val f = group.getOrNull(i)
            val tile = if (f == null) View(kit.activity) else kit.column().apply {
                setBackgroundResource(R.drawable.card)
                setGravity(Gravity.CENTER_HORIZONTAL)
                setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(8))
                val pct = item.factorPct[f.key] ?: Double.NaN
                addView(kit.text(f.value.first, 12f, R.color.muted).apply { setGravity(Gravity.CENTER) })
                addView(kit.chip(item.grades[f.key] ?: "NA", 16f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = kit.dp(4) })
                addView(ProgressBar(kit.activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = if (pct.isNaN()) 0 else pct.roundToInt()
                    progressTintList = ColorStateList.valueOf(kit.color(R.color.accent))
                }, LinearLayout.LayoutParams(MATCH_PARENT, kit.dp(16)))
                addView(kit.text(if (pct.isNaN()) Format.NONE else "${pct.roundToInt()} pct", 12f, R.color.ink).apply { setGravity(Gravity.CENTER) })
            }
            row.addView(tile, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) marginStart = kit.dp(8) })
        }
        addView(row, kit.fill().apply { topMargin = kit.dp(8) })
    }
}

/** Key statistics: one card per section, as the nightly job wrote them, plus recent dividends. */
fun statisticsCards(kit: Kit, d: StockDetails, currency: String): View = kit.column().apply {
    fun add(card: View) = addView(card, kit.fill().apply { topMargin = kit.dp(12) })
    addView(kit.heading("Key statistics").apply { setPadding(0, kit.dp(16), 0, 0) })
    for (s in d.sections) {
        val card = kit.card()
        val vol = d.volatility?.takeIf { s.title == "Volatility" }
        card.addView(kit.text(s.title, 15f, R.color.ink, bold = true))
        if (vol != null && vol.regime.isNotEmpty())
            kit.pair(card, "Compared with its own past", vol.regime + if (vol.percentile.isNaN()) "" else " · ${Format.ordinal(vol.percentile)} pct")
        for ((label, value) in s.rows) kit.pair(card, label, value)
        if (vol != null && vol.values.size > 2) {
            card.addView(kit.text("20-day volatility, last 12 months", 12f, R.color.muted).apply { setPadding(0, kit.dp(6), 0, kit.dp(2)) })
            card.addView(VolatilityView(kit.activity).apply {
                data = vol
                contentDescription = "20-day volatility over the last 12 months, now ${Format.percent(vol.values.last())}"
            }, LinearLayout.LayoutParams(MATCH_PARENT, kit.dp(96)))
        }
        add(card)
    }
    if (d.dividends.isNotEmpty()) {
        val card = kit.card()
        card.addView(kit.text("Recent dividends", 15f, R.color.ink, bold = true))
        for (v in d.dividends.asReversed().take(8)) kit.pair(card, Iso.day(v.date), Format.dividend(v.amount, currency))
        add(card)
    }
}

/** Next report, results against estimates, and the reported quarters. */
fun earningsCard(kit: Kit, e: Earnings, currency: String, today: String): View = kit.card("Earnings").apply {
    val next = e.next
    if (next == null) addView(kit.text("Next report date not announced yet.", 14f, R.color.muted)) else {
        val days = next.daysFrom(today)
        val row = LinearLayout(kit.activity).apply { setGravity(Gravity.CENTER_VERTICAL) }
        row.addView(kit.column().apply {
            addView(kit.text(if (days < 0) Format.NONE else "$days", 30f, R.color.mark, bold = true).apply { setGravity(Gravity.CENTER) })
            addView(kit.text(if (days == 1) "day" else "days", 13f, R.color.muted).apply { setGravity(Gravity.CENTER) })
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = kit.dp(18) })
        row.addView(kit.column().apply {
            addView(kit.text("Next report", 13f, R.color.muted))
            addView(kit.text(next.dateText, 16f, R.color.ink, bold = true))
            addView(kit.text(next.timingText + when (next.estimated) { true -> " · estimated date"; false -> " · confirmed"; else -> "" }, 13f, R.color.muted))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(row, kit.fill().apply { bottomMargin = kit.dp(6) })
        for ((label, value) in next.rows(currency)) kit.pair(this, label, value)
    }
    if (e.quarters.isEmpty()) { addView(kit.text("No reported quarters found.", 14f, R.color.muted)); return@apply }

    addView(kit.text(e.summary, 13f, R.color.ink).apply { setPadding(0, kit.dp(10), 0, kit.dp(8)) })
    val legend = SpannableString("○ Estimate   ● Beat   ● Miss")
    legend.setSpan(ForegroundColorSpan(kit.color(R.color.up)), 13, 14, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    legend.setSpan(ForegroundColorSpan(kit.color(R.color.down)), 22, 23, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    addView(kit.text(legend, 12f, R.color.muted))
    addView(EpsChartView(kit.activity).apply {
        show(e, currency)
        contentDescription = "Earnings per share, estimate against actual. ${e.summary}"
    }, LinearLayout.LayoutParams(MATCH_PARENT, kit.dp(210)).apply { bottomMargin = kit.dp(8) })

    fun tone(v: Double) = if (v > 0) R.color.up else if (v < 0) R.color.down else R.color.ink
    addView(kit.table(listOf("Quarter", "Estimate", "Actual", "Surprise", "Price move"), e.quarters.asReversed().map { q ->
        val result = when (q.result) { "beat" -> R.color.up; "miss" -> R.color.down; else -> R.color.ink }
        val c = EarningsTable.cells(q, currency)
        listOf(kit.stack(kit.text(c[0], 13f, R.color.ink, bold = true), kit.text("${c[1]} ${c[2]}", 11f, R.color.muted), Gravity.START),
            kit.text(c[3], 13f, R.color.ink), kit.text(c[4], 13f, result, bold = true),
            kit.stack(kit.text(Format.change(q.surprise), 13f, result), kit.text(q.result, 11f, result, bold = true), Gravity.END),
            kit.stack(kit.text(c[6], 13f, tone(q.move)), kit.text(if (q.moveVsNormal.isNaN()) "" else "${c[7]} normal", 11f, R.color.muted), Gravity.END))
    }))
    addView(kit.text("Price move: last close before the report to the first close after it. \"Normal\" is the typical daily move in the 60 days before. " +
        "BMO: before the market opens. AMC: after it closes. DMH: during trading." +
        if (e.onlyFourQuarters) " Yahoo only has the last 4 quarters for this stock." else "", 12f, R.color.muted))
}

/** Rating history: chart with rating bands, and a table of every saved day. */
class HistoryCard(private val kit: Kit, savedRange: String?, private var onlyChanges: Boolean) {
    var range: HistoryRange = HistoryRange.values().firstOrNull { it.name == savedRange } ?: HistoryRange.ALL; private set
    val changesOnly: Boolean get() = onlyChanges
    private var history: RatingHistory? = null
    private var limit = PAGE

    private val message = kit.text(LOADING, 13f, R.color.muted)
    private val buttons = Choices(kit, HistoryRange.values().toList(), { it.label }) { range = it; limit = PAGE; draw() }
    private val headline = LinearLayout(kit.activity).apply { setGravity(Gravity.CENTER_VERTICAL) }
    private val summary = kit.text("", 13f, R.color.ink)
    private val plot = RatingHistoryView(kit.activity)
    private val box = CheckBox(kit.activity).apply {
        text = "Only dates where the rating or a grade changed"
        textSize = 13f
        setTextColor(kit.color(R.color.ink))
        isChecked = onlyChanges
        minHeight = kit.dp(48)
        setOnCheckedChangeListener { _, on -> onlyChanges = on; limit = PAGE; draw() }
    }
    private val table = kit.column()
    private val body = kit.column().apply {
        visibility = View.GONE
        addView(buttons.view)
        addView(headline)
        addView(summary, kit.fill().apply { topMargin = kit.dp(4); bottomMargin = kit.dp(6) })
        addView(plot, LinearLayout.LayoutParams(MATCH_PARENT, kit.dp(200)))
        addView(box)
        addView(table)
    }
    val view = kit.card("Quant rating history").apply {
        addView(body)
        addView(message)
    }

    init { plot.onSelect = ::point }

    fun show(new: RatingHistory?, note: String?, finished: Boolean) {
        if (new != null) { history = new; draw() }
        message.text = note ?: if (history == null && !finished) LOADING else ""
        message.visibility = if (message.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun draw() {
        val h = history ?: return
        val days = h.days(range)
        body.visibility = View.VISIBLE
        buttons.select(range)
        plot.days = days
        table.removeAllViews()
        if (days.isEmpty()) {
            headline.removeAllViews()
            summary.text = "No rating history in this range."
            return
        }
        point(-1)
        plot.contentDescription = "Quant score history. ${days.last().rating} ${summary.text}"

        val rows = days.asReversed().filter { !onlyChanges || it.anyChange }
        if (rows.isEmpty()) { table.addView(kit.text("No changes in this range.", 13f, R.color.muted)); return }
        val short = h.factors.map { (Factors.stock[it] ?: Factors.etf[it])?.second ?: it }
        table.addView(kit.table(listOf("Date and rating", "Score") + short,
            rows.take(limit).map { cells(it, short) }, gap = 6))
        table.addView(kit.text("A blue outline marks a grade that changed since the date before.", 12f, R.color.muted))
        if (rows.size > limit) table.addView(kit.text("Show older dates (${rows.size - limit} more)", 14f, R.color.accent, bold = true).apply {
            setGravity(Gravity.CENTER)
            minHeight = kit.dp(48)
            setOnClickListener { limit += PAGE; draw() }
        }, kit.fill())
    }

    private fun cells(d: RatingDay, short: List<String>): List<View> {
        val change = d.scoreChange
        val tone = if (change >= 0.005) R.color.up else if (change <= -0.005) R.color.down else R.color.muted
        val left = kit.stack(kit.text(Iso.day(d.date), 13f, R.color.ink), kit.pill(d.rating, 11f), Gravity.START)
        val event = when (d.event) {
            RatingDay.Event.UPGRADE -> kit.text("▲ from ${d.before?.rating}", 11f, R.color.up, bold = true)
            RatingDay.Event.DOWNGRADE -> kit.text("▼ from ${d.before?.rating}", 11f, R.color.down, bold = true)
            RatingDay.Event.FIRST -> kit.text("first rating", 11f, R.color.muted)
            RatingDay.Event.NONE -> null
        }
        if (event != null) left.addView(event, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        val difference = if (change.isNaN()) "" else (if (change >= 0.005) "+" else "") + Format.score(change).replace("-0.00", "0.00")
        return listOf(left, kit.stack(kit.text(Format.score(d.score), 14f, R.color.ink, bold = true), kit.text(difference, 12f, tone), Gravity.END)) +
            d.grades.mapIndexed { i, g ->
                kit.chip(g, 12f, d.gradeChanged(i)).apply {
                    contentDescription = "${short[i]} $g" + if (d.gradeChanged(i)) ", was ${d.before?.grades?.getOrNull(i)}" else ""
                }
            }
    }

    /** The summary, or one day while a finger slides over the chart. */
    private fun point(i: Int) {
        val h = history ?: return
        val days = plot.days
        val d = days.getOrNull(i) ?: days.last()
        headline.removeAllViews()
        headline.addView(kit.pill(d.rating, 13f))
        headline.addView(kit.text(Format.score(d.score), 18f, R.color.ink, bold = true).apply { setPadding(kit.dp(10), 0, 0, 0) })
        summary.text = if (i !in days.indices) h.summary(days) else Iso.day(d.date) + " · " +
            h.factors.mapIndexed { k, f -> ((Factors.stock[f] ?: Factors.etf[f])?.second ?: f) + " " + d.grades[k] }.joinToString("  ")
    }

    private companion object {
        const val PAGE = 30
        const val LOADING = "Loading the rating history…"
    }
}
