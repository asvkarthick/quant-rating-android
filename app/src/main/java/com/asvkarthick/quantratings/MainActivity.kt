package com.asvkarthick.quantratings

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var root: View
    private val rows = RowAdapter()
    private val onChange: () -> Unit = { render() }
    private val ratings = listOf("All ratings", "Strong Buy", "Buy", "Hold", "Sell", "Strong Sell", "Not Rated")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        root = window.decorView.byId(R.id.root)
        root.padForSystemBars()

        root.byId<View>(R.id.refresh).setOnClickListener { app.refresh(force = true) }

        val markets = root.byId<RadioGroup>(R.id.markets)
        markets.check(if (app.market == "in") R.id.market_in else R.id.market_us)
        markets.setOnCheckedChangeListener { _, id ->
            app.market = if (id == R.id.market_in) "in" else "us"
            app.prefs().edit().putString("market", app.market).apply()
            render(toTop = true)
        }
        val tabs = root.byId<RadioGroup>(R.id.tabs)
        tabs.check(app.tab)
        tabs.setOnCheckedChangeListener { _, id -> app.tab = id; render(toTop = true) }

        val search = root.byId<EditText>(R.id.search)
        search.setText(app.search)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (s.toString() != app.search) { app.search = s.toString(); render(toTop = true) }
            }
        })
        choices(R.id.rating, ratings, ratings.indexOf(app.rating).coerceAtLeast(0)) { app.rating = if (it == 0) null else ratings[it] }
        choices(R.id.sort, Sort.values().map { it.label }, app.sort.ordinal) { app.sort = Sort.values()[it] }

        val list = root.byId<ListView>(R.id.list)
        list.emptyView = root.byId(R.id.empty)
        list.adapter = rows
        list.setOnItemClickListener { _, _, position, _ ->
            val ticker = when (val r = rows.items[position]) { is Item -> r.ticker; is Signal -> r.ticker; else -> null }
            if (ticker != null && app.data[app.market]?.find(ticker) != null)
                startActivity(Intent(this, DetailActivity::class.java).putExtra("market", app.market).putExtra("ticker", ticker))
        }
    }

    override fun onStart() {
        super.onStart()
        app.listen(onChange)
        app.refresh(force = false)                           // pull from GitHub on every open
    }

    override fun onStop() {
        app.unlisten(onChange)
        super.onStop()
    }

    private fun choices(id: Int, labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val s = root.byId<Spinner>(id)
        s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
            .apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        s.setSelection(selected)
        var last = selected
        s.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != last) { last = position; onPick(position); render(toTop = true) }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun render(toTop: Boolean = false) {
        val d = app.data[app.market]
        val signals = app.tab == R.id.tab_signals
        val watch = app.watchlist()

        root.byId<TextView>(R.id.status).text = when {
            d != null -> "Ratings as of ${Dates.day(d.meta.asOf)}" +
                if (app.busy) " · checking…" else app.checkedAt?.let { " · checked ${Dates.time(it)}" } ?: ""
            app.busy -> "Downloading ratings…"
            else -> ""
        }
        root.byId<View>(R.id.progress).visibility = if (app.busy) View.VISIBLE else View.INVISIBLE
        root.byId<View>(R.id.refresh).isEnabled = !app.busy

        val age = d?.let { Dates.ageDays(it.meta.asOf) } ?: 0
        val notes = listOfNotNull(
            app.error?.let { if (d != null) "$it Showing saved ratings." else it },
            if (age > Config.STALE_DAYS) "These ratings are $age days old. The nightly job may have stopped." else null)
        root.byId<TextView>(R.id.notice).apply {
            text = notes.joinToString("\n")
            visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
        }
        root.byId<View>(R.id.filters).visibility = if (signals) View.GONE else View.VISIBLE

        rows.watch = watch
        rows.items = when {
            d == null -> emptyList()
            signals -> d.signals
            else -> when (app.tab) {
                R.id.tab_etfs -> d.etfs
                R.id.tab_watchlist -> (d.stocks + d.etfs).filter { it.ticker in watch }
                else -> d.stocks
            }.query(app.search, app.rating, app.sort)
        }
        rows.notifyDataSetChanged()
        if (toTop) root.byId<ListView>(R.id.list).setSelection(0)

        root.byId<TextView>(R.id.empty).text = when {
            d == null && (app.busy || !app.loaded) -> "Getting the latest ratings from GitHub"
            d == null -> "No ratings saved yet. Connect to the internet and tap Refresh."
            signals -> "No signals for this market yet."
            app.tab == R.id.tab_watchlist && watch.isEmpty() -> "Open a stock and tap Add to watchlist."
            else -> "Nothing matches. Change the search or the rating filter."
        }
    }

    private inner class RowAdapter : BaseAdapter() {
        var items: List<Any> = emptyList()
        var watch: Set<String> = emptySet()
        override fun getCount() = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.row, parent, false)
            val ticker = v.byId<TextView>(R.id.ticker)
            val name = v.byId<TextView>(R.id.name)
            val detail = v.byId<TextView>(R.id.detail)
            val value = v.byId<TextView>(R.id.value)
            val pill = v.byId<TextView>(R.id.pill)
            when (val r = items[position]) {
                is Item -> {
                    ticker.text = if (r.ticker in watch) "${r.ticker} ★" else r.ticker
                    name.text = r.name
                    detail.text = gradeLine(r)
                    pill.showPill(r.rating)
                    value.text = "${Format.score(r.score)} · ${Format.price(r.price, r.currency)}"
                }
                is Signal -> {
                    ticker.text = r.ticker
                    name.text = "${Dates.day(r.date)} · ${r.name}"
                    detail.text = r.reason
                    pill.showPill(r.action)
                    value.text = Format.price(r.price, if (app.market == "in") "INR" else "USD")
                }
            }
            return v
        }
    }
}
