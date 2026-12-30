package com.asvkarthick.quantratings

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.roundToInt

/** One stock or ETF: rating, factor grades, and the numbers behind them. */
class DetailActivity : Activity() {
    private lateinit var root: View
    private lateinit var content: LinearLayout
    private lateinit var ticker: String
    private lateinit var market: String
    private var shown: MarketData? = null
    private lateinit var chart: ChartCard
    private val onChange: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ticker = intent.getStringExtra("ticker") ?: ""
        market = intent.getStringExtra("market") ?: "us"
        setContentView(R.layout.activity_detail)
        root = window.decorView.byId(R.id.root)
        root.padForSystemBars()
        content = root.byId(R.id.content)
        chart = ChartCard(this, savedInstanceState?.getString("range"))
        root.byId<View>(R.id.back).setOnClickListener { finish() }
        root.byId<View>(R.id.star).setOnClickListener { app.toggleWatch(ticker) }
    }

    override fun onStart() { super.onStart(); app.listen(onChange); app.refresh(force = false); loadChart() }
    override fun onStop() { app.unlisten(onChange); super.onStop() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("range", chart.range?.name)
    }

    private fun loadChart() = app.loadChart(market, ticker) { newChart, message, finished ->
        if (!isDestroyed) chart.show(newChart, message, finished)
    }

    private fun render() {
        root.byId<Button>(R.id.star).text = if (ticker in app.watchlist()) "★ In watchlist" else "☆ Add to watchlist"
        val d = app.data[market]
        if (d === shown && content.childCount > 0) return     // only the button changed
        shown = d
        content.removeAllViews()
        val item = d?.find(ticker)
        if (d == null || item == null) {
            content.addView(text(if (app.loaded) "$ticker is not in the latest ratings." else "Loading…", 15f, R.color.muted))
            return
        }
        content.addView(text(item.ticker, 28f, R.color.ink, bold = true))
        content.addView(text(item.name, 16f, R.color.ink))
        val industry = d.text(RATINGS, ticker, "industry")
        content.addView(text(listOf(item.group, industry).filter { it.isNotEmpty() }.joinToString(" · "), 13f, R.color.muted))

        content.addView(chart.view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })

        val top = card()
        val line = LinearLayout(this).apply { setGravity(Gravity.CENTER_VERTICAL) }
        line.addView(text(Format.score(item.score), 34f, R.color.ink, bold = true))
        line.addView(text(item.rating, 13f, R.color.ink, bold = true).apply {
            setBackgroundResource(R.drawable.pill)
            showPill(item.rating)
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(12) })
        top.addView(line)
        top.addView(text("Score from 1 to 5", 12f, R.color.muted))
        if (d.text(RATINGS, ticker, "capped") == "True")
            top.addView(text("Held at Hold because of: ${d.text(RATINGS, ticker, "cap_reason")}", 13f, R.color.bad))
        pair(top, "Price when rated", Format.price(item.price, item.currency))
        pair(top, if (item.etf) "Fund size" else "Market value", Format.big(item.size, item.currency))
        val next = d.text(RATINGS, ticker, "next_earnings")
        if (next.isNotEmpty())
            pair(top, "Next earnings", Dates.day(next) + if (d.text(RATINGS, ticker, "earn_date_est") == "True") " (estimated)" else "")

        val metricFile = if (item.etf) "etf_metrics.csv" else "latest_metrics.csv"
        for ((key, label) in if (item.etf) Factors.etf else Factors.stock) {
            val c = card()
            val pct = item.factorPct[key] ?: Double.NaN
            val grade = item.grades[key] ?: "NA"
            pair(c, label.first, if (grade == "NA") "Not graded" else grade, big = true, color = gradeColor(grade))
            if (pct.isFinite()) {
                c.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = pct.roundToInt()
                    progressTintList = ColorStateList.valueOf(gradeColor(grade))
                }, LinearLayout.LayoutParams(MATCH_PARENT, dp(16)))
                c.addView(text("Percentile ${pct.roundToInt()} of 100 among " + if (item.etf) "ETFs" else "peers", 12f, R.color.muted))
            }
            for (m in if (item.etf) etfMetrics.getValue(key) else Cfg.factors.getValue(key).map { it.first }) {
                val p = if (item.etf) Double.NaN else d.number("latest_percentiles.csv", ticker, m)
                val value = Format.metric(m, d.number(metricFile, ticker, m))
                pair(c, Format.metrics[m]?.label ?: m, value + if (p.isFinite()) "  (${p.roundToInt()})" else "")
            }
            if (!item.etf) c.addView(text("In brackets: percentile, 100 is best", 12f, R.color.muted))
        }
        if (!item.etf) {
            val c = card()
            pair(c, "Volatility", d.text(RATINGS, ticker, "vol_regime").ifEmpty { Format.NONE }, big = true)
            for (m in listOf("vol_1y", "max_dd_1y", "beta_1y"))
                pair(c, Format.metrics.getValue(m).label, Format.metric(m, d.number(RATINGS, ticker, m)))
        }
        content.addView(text("Ratings as of ${Dates.day(d.meta.asOf)}. The chart can be newer. " +
            "Educational model, not investment advice. App version $version.", 12f, R.color.muted).apply { setPadding(0, dp(16), 0, 0) })
    }

    private val version: String get() = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

    // ---- small view helpers ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(getColor(color))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.card)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        content.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
    }

    private fun pair(parent: LinearLayout, label: String, value: String, big: Boolean = false, color: Int? = null) {
        val row = LinearLayout(this).apply { setPadding(0, dp(4), 0, dp(4)) }
        val size = if (big) 17f else 14f
        row.addView(text(label, size, if (big) R.color.ink else R.color.muted, big), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(text(value, size, R.color.ink, big).apply { if (color != null) setTextColor(color); setPadding(dp(8), 0, 0, 0) })
        parent.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private companion object {
        const val RATINGS = "latest_ratings.csv"
        val etfMetrics = mapOf(
            "momentum" to listOf("ret_1m", "ret_3m", "ret_6m", "ret_12m", "px_vs_sma50", "px_vs_sma200"),
            "holdings" to listOf("holdings_score"), "risk" to listOf("vol_1y", "max_dd_1y", "beta_3y"),
            "expenses" to listOf("expense_ratio"), "dividends" to listOf("div_yield"), "liquidity" to emptyList())
    }
}
