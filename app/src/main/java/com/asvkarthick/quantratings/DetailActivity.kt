package com.asvkarthick.quantratings

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.roundToInt

/** One stock or ETF, in the website's order: price, rating, grades, statistics, earnings, history, metrics. */
class DetailActivity : Activity() {
    private lateinit var root: View
    private lateinit var content: LinearLayout
    private lateinit var ticker: String
    private lateinit var market: String
    private lateinit var kit: Kit
    private lateinit var chart: ChartCard
    private lateinit var history: HistoryCard
    private lateinit var statistics: FrameLayout             // filled when the chart file arrives
    private lateinit var earnings: FrameLayout
    private var shown: MarketData? = null
    private var asked = false
    private val onChange: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ticker = intent.getStringExtra("ticker") ?: ""
        market = intent.getStringExtra("market") ?: "us"
        setContentView(R.layout.activity_detail)
        root = window.decorView.byId(R.id.root)
        root.padForSystemBars()
        content = root.byId(R.id.content)
        kit = Kit(this)
        chart = ChartCard(kit, savedInstanceState?.getString("range"))
        history = HistoryCard(kit, savedInstanceState?.getString("history"), savedInstanceState?.getBoolean("changes") ?: false)
        statistics = FrameLayout(this)
        earnings = FrameLayout(this)
        root.byId<View>(R.id.back).setOnClickListener { finish() }
        root.byId<View>(R.id.star).setOnClickListener { app.toggleWatch(ticker) }
    }

    override fun onStart() {
        super.onStart()
        asked = false
        app.listen(onChange)
        app.refresh(force = false)
    }
    override fun onStop() { app.unlisten(onChange); super.onStop() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("range", chart.range?.name)
        outState.putString("history", history.range.name)
        outState.putBoolean("changes", history.changesOnly)
    }

    /** Asks the website for this stock's files, once each time the screen is opened. */
    private fun loadSiteFiles(etf: Boolean) {
        if (asked) return
        asked = true
        app.loadChart(market, ticker) { c, message, finished ->
            if (!isDestroyed) {
                chart.show(c, message, finished)
                if (c != null) showDetails(c)
            }
        }
        app.loadHistory(market, etf, ticker) { h, message, finished -> if (!isDestroyed) history.show(h, message, finished) }
    }

    private fun showDetails(c: PriceChart) {
        val d = c.details
        statistics.removeAllViews()
        if (d.sections.isNotEmpty()) statistics.addView(statisticsCards(kit, d, c.currency))
        earnings.removeAllViews()
        d.earnings?.let { earnings.addView(earningsCard(kit, it, c.currency, Iso.today())) }
        showJumps()
    }

    private fun render() {
        root.byId<Button>(R.id.star).text = if (ticker in app.watchlist()) "★ In watchlist" else "☆ Add to watchlist"
        val d = app.data[market]
        if (d === shown && content.childCount > 0) return     // only the button changed
        shown = d
        content.removeAllViews()
        jumps.clear()
        val item = d?.find(ticker)
        if (d == null || item == null) {
            content.addView(kit.text(if (app.loaded) "$ticker is not in the latest ratings." else "Loading…", 15f, R.color.muted))
            return
        }
        content.addView(kit.text(item.ticker, 28f, R.color.ink, bold = true))
        content.addView(kit.text(item.name, 16f, R.color.ink))
        val industry = d.text(RATINGS, ticker, "industry")
        content.addView(kit.text(listOf(item.group, industry).filter { it.isNotEmpty() }.joinToString(" · "), 13f, R.color.muted))

        section("Price", chart.view)
        section("Rating", ratingCard(d, item))
        add(factorTiles(kit, item), 4)
        section("Statistics", statistics, 0)
        section("Earnings", earnings)
        section("History", history.view)
        section("Metrics", metricCards(d, item), 0)
        content.addView(kit.text("Ratings as of ${Dates.day(d.meta.asOf)}. Prices, statistics and earnings can be newer. " +
            "Educational model, not investment advice. App version $version.", 12f, R.color.muted).apply { setPadding(0, kit.dp(16), 0, 0) })
        showJumps()
        loadSiteFiles(item.etf)
    }

    private fun ratingCard(d: MarketData, item: Item): View = kit.card().apply {
        val line = LinearLayout(this@DetailActivity).apply { setGravity(Gravity.CENTER_VERTICAL) }
        line.addView(kit.text(Format.score(item.score), 34f, R.color.ink, bold = true))
        line.addView(kit.pill(item.rating, 13f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = kit.dp(12) })
        addView(line)
        addView(kit.text("Score from 1 to 5", 12f, R.color.muted))
        if (d.text(RATINGS, ticker, "capped") == "True")
            addView(kit.text("Held at Hold because of: ${d.text(RATINGS, ticker, "cap_reason")}", 13f, R.color.bad))
        kit.pair(this, "Price when rated", Format.price(item.price, item.currency))
        if (item.etf) kit.pair(this, "Fund size", Format.big(item.size, item.currency))
    }

    /** The numbers behind each factor grade. */
    private fun metricCards(d: MarketData, item: Item): View = kit.column().apply {
        addView(kit.heading("Metrics").apply { setPadding(0, kit.dp(16), 0, 0) })
        if (!item.etf) addView(kit.text("In brackets: percentile, 100 is best", 12f, R.color.muted))
        val file = if (item.etf) "etf_metrics.csv" else "latest_metrics.csv"
        for ((key, label) in if (item.etf) Factors.etf else Factors.stock) {
            val metrics = if (item.etf) etfMetrics.getValue(key) else Cfg.factors.getValue(key).map { it.first }
            if (metrics.isEmpty()) continue
            val c = kit.card()
            val grade = item.grades[key] ?: "NA"
            kit.pair(c, label.first, if (grade == "NA") "Not graded" else grade, big = true, valueColor = gradeColor(grade))
            for (m in metrics) {
                val p = if (item.etf) Double.NaN else d.number("latest_percentiles.csv", ticker, m)
                kit.pair(c, Format.metrics[m]?.label ?: m, Format.metric(m, d.number(file, ticker, m)) + if (p.isFinite()) "  (${p.roundToInt()})" else "")
            }
            addView(c, kit.fill().apply { topMargin = kit.dp(12) })
        }
    }

    // ---- sections and the row of shortcuts to them ----
    private val jumps = LinkedHashMap<String, View>()

    private fun add(v: View, gap: Int = 12) = content.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = kit.dp(gap) })
    private fun section(name: String, v: View, gap: Int = 12) { add(v, gap); jumps[name] = v }

    private fun showJumps() {
        val bar = root.byId<LinearLayout>(R.id.jump)
        bar.removeAllViews()
        for ((name, v) in jumps) {
            if (v is FrameLayout && v.childCount == 0) continue      // nothing to show, such as earnings of an ETF
            bar.addView(kit.text(name, 14f, R.color.accent, bold = true).apply {
                setGravity(Gravity.CENTER)
                setPadding(kit.dp(10), 0, kit.dp(10), 0)
                setOnClickListener { root.byId<ScrollView>(R.id.scroll).smoothScrollTo(0, v.top) }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
        }
    }

    private val version: String get() = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

    private companion object {
        const val RATINGS = "latest_ratings.csv"
        val etfMetrics = mapOf(
            "momentum" to listOf("ret_1m", "ret_3m", "ret_6m", "ret_12m", "px_vs_sma50", "px_vs_sma200"),
            "holdings" to listOf("holdings_score"), "risk" to listOf("vol_1y", "max_dd_1y", "beta_3y"),
            "expenses" to listOf("expense_ratio"), "dividends" to listOf("div_yield"), "liquidity" to emptyList())
    }
}
