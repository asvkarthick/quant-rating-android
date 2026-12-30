package com.asvkarthick.quantratings

/** The factors shown for a stock or an ETF, in display order: CSV name to (long label, short label). */
object Factors {
    val stock = linkedMapOf("value" to ("Value" to "Val"), "growth" to ("Growth" to "Gro"),
        "profitability" to ("Profitability" to "Pro"), "momentum" to ("Momentum" to "Mom"),
        "revisions" to ("EPS revisions" to "Rev"))
    val etf = linkedMapOf("momentum" to ("Momentum" to "Mom"), "holdings" to ("Holdings" to "Hold"),
        "risk" to ("Risk" to "Risk"), "expenses" to ("Expenses" to "Exp"),
        "dividends" to ("Dividends" to "Div"), "liquidity" to ("Liquidity" to "Liq"))
}

/** One line of the stock or ETF list. */
class Item(val market: String, val etf: Boolean, val ticker: String, val name: String, val group: String,
           val price: Double, val currency: String, val size: Double, val score: Double, val rating: String,
           val factorPct: Map<String, Double>, val grades: Map<String, String>)

/** One BUY, SELL or REVIEW event from signals.csv. */
class Signal(val date: String, val action: String, val ticker: String, val name: String, val price: Double,
             val rating: String, val reason: String)

/** Header values from meta.json. */
class Meta(val asOf: String, val generated: String, val universe: Int) {
    companion object {
        // meta.json is one flat object, so two small patterns are enough (and run in plain JVM tests)
        private fun text(json: String, key: String) =
            Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1) ?: ""
        private fun int(json: String, key: String) =
            Regex("\"$key\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toInt() ?: 0
        fun parse(json: String) = Meta(text(json, "as_of"), text(json, "generated"), int(json, "n_universe"))
    }
}

/** Everything the app shows for one market. Immutable, so any thread may read it. */
class MarketData(val market: String, val meta: Meta, private val files: Map<String, Csv>) {
    val stocks: List<Item> = items("latest_ratings.csv", false)
    val etfs: List<Item> = items("etf_ratings.csv", true)
    val signals: List<Signal> = files["signals.csv"]?.let { c ->
        c.rows.map { Signal(c.text(it, "date"), c.text(it, "action"), c.text(it, "ticker"), c.text(it, "name"),
            c.number(it, "price"), c.text(it, "quant_rating"), c.text(it, "reason")) }.sortedByDescending { it.date }
    } ?: emptyList()

    private val byTicker = (etfs + stocks).associateBy { it.ticker }      // a stock wins a name clash
    private val rowIndex = files.mapValues { (_, c) -> c.rows.associateBy { it[0] } }

    fun find(ticker: String): Item? = byTicker[ticker]

    /** A value from any file of this market; "" or NaN when it is not there. */
    fun text(file: String, ticker: String, column: String): String =
        rowIndex[file]?.get(ticker)?.let { files.getValue(file).text(it, column) } ?: ""
    fun number(file: String, ticker: String, column: String): Double =
        rowIndex[file]?.get(ticker)?.let { files.getValue(file).number(it, column) } ?: Double.NaN

    private fun items(file: String, etf: Boolean): List<Item> {
        val c = files[file] ?: return emptyList()
        val names = (if (etf) Factors.etf else Factors.stock).keys
        val home = if (market == "in") "INR" else "USD"
        return c.rows.map { r ->
            Item(market, etf, r[0], c.text(r, "name"), c.text(r, if (etf) "category" else "sector"),
                c.number(r, "price"), c.text(r, "currency").ifEmpty { home },
                c.number(r, if (etf) "aum" else "market_cap"), c.number(r, "quant_score"),
                c.text(r, "quant_rating").ifEmpty { "Not Rated" },
                names.associateWith { c.number(r, it) },
                names.associateWith { c.text(r, it + "_grade").ifEmpty { "NA" } })
        }
    }
}

enum class Sort(val label: String) {
    TOP("Highest score"), LOW("Lowest score"), MOMENTUM("Momentum"), SIZE("Largest"), NAME("A to Z")
}

/** Search, filter and sort. Stocks without a value always go last. */
fun List<Item>.query(search: String, rating: String?, sort: Sort): List<Item> {
    val q = search.trim()
    val hits = filter {
        (rating == null || it.rating == rating) &&
            (q.isEmpty() || it.ticker.contains(q, true) || it.name.contains(q, true) || it.group.contains(q, true))
    }
    fun down(key: (Item) -> Double) =
        hits.sortedWith(compareByDescending<Item> { val v = key(it); if (v.isNaN()) Double.NEGATIVE_INFINITY else v }.thenBy { it.ticker })
    return when (sort) {
        Sort.TOP -> down { it.score }
        Sort.LOW -> down { -it.score }
        Sort.MOMENTUM -> down { it.factorPct["momentum"] ?: Double.NaN }
        Sort.SIZE -> down { it.size }
        Sort.NAME -> hits.sortedBy { it.ticker }
    }
}
