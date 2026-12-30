package com.asvkarthick.quantratings

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONObject.number(key: String): Double = if (isNull(key)) Double.NaN else optDouble(key)
internal fun JSONObject.string(key: String): String = if (isNull(key)) "" else optString(key)

/** One block of the key statistics, such as "Valuation". The website's nightly job writes the text. */
class StatSection(val title: String, val rows: List<Pair<String, String>>)

class Volatility(val regime: String, val percentile: Double, val oneYear: Double,
                 val dates: List<String>, val values: DoubleArray)

class Dividend(val date: String, val amount: Double)

/** The next earnings report and what analysts expect. */
class NextReport(val date: String, val endDate: String, private val timing: String, val estimated: Boolean?,
                 val eps: Double, private val low: Double, private val high: Double, private val analysts: Double,
                 private val yearAgo: Double, private val revenue: Double, private val revenueYearAgo: Double) {
    fun daysFrom(today: String) = Iso.daysBetween(today, date)
    val dateText: String get() = Iso.weekday(date) + ", " + Iso.day(date) + if (endDate.isEmpty()) "" else " – " + Iso.day(endDate)
    val timingText: String get() = when (timing) {
        "BMO" -> "before market open"
        "AMC" -> "after market close"
        "DMH" -> "during market hours"
        else -> "time not announced"
    }

    fun rows(cur: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add("Consensus EPS" to Format.money(eps, cur) +
            if (low.isNaN()) "" else " (${Format.money(low, cur)} – ${Format.money(high, cur)})")
        if (!analysts.isNaN()) out.add("Analysts" to Format.fixed(analysts, 0))
        if (!yearAgo.isNaN()) {
            val growth = if (eps.isNaN() || yearAgo == 0.0) Double.NaN
                else (eps / abs(yearAgo) - 1) * 100 * if (yearAgo < 0) -1 else 1
            out.add("Year-ago EPS" to Format.money(yearAgo, cur) + if (growth.isNaN()) "" else " (${Format.change(growth)} expected)")
        }
        if (!revenue.isNaN()) {
            val growth = if (revenueYearAgo.isNaN() || revenueYearAgo == 0.0) Double.NaN else (revenue / revenueYearAgo - 1) * 100
            out.add("Revenue estimate" to Format.large(revenue, cur) + if (growth.isNaN()) "" else " (${Format.change(growth)} YoY)")
        }
        return out
    }
}

/** One reported quarter. result is "beat", "miss", "inline" or "". */
class Quarter(val period: String, val date: String, val timing: String, val estimate: Double, val actual: Double,
              val surprise: Double, val result: String, val move: Double, val moveVsNormal: Double)

class Earnings(val next: NextReport?, val quarters: List<Quarter>, private val sum: JSONObject, val onlyFourQuarters: Boolean) {
    /** "Beat 4 of 8 · missed 4 · avg surprise +2.3% ..." */
    val summary: String get() {
        val n = sum.optInt("n")
        var s = if (n == 0) "No estimates to compare" else {
            val inline = sum.optInt("inline")
            val streak = sum.optInt("streak")
            "Beat ${sum.optInt("beats")} of $n · missed ${sum.optInt("misses")}" + (if (inline > 0) " · in line $inline" else "") +
                " · avg surprise ${Format.change(sum.number("avg_surprise_pct"))}" + if (streak > 0) " · beat streak $streak" else ""
        }
        val moves = sum.optInt("n_moves")
        if (moves > 0) {
            val normal = sum.number("avg_move_sigma")
            s += " · avg move after earnings ±${Format.fixed(sum.number("avg_abs_move") * 100, 1)}%" +
                (if (normal.isNaN()) "" else " (${Format.fixed(normal, 1)}× a normal day)") + ", up ${sum.optInt("up_moves")} of $moves"
        }
        return s
    }
}

/** Everything in the chart file besides the prices: key statistics, dividends, volatility and earnings. */
class StockDetails(val sections: List<StatSection>, val volatility: Volatility?, val dividends: List<Dividend>, val earnings: Earnings?) {
    companion object {
        /** Never throws: a missing or odd part is left out, so the price chart still works. */
        fun parse(j: JSONObject): StockDetails {
            val sections = j.optJSONArray("stats").objects().map { s ->
                val rows = s.optJSONArray("rows") ?: JSONArray()
                StatSection(s.string("h"), (0 until rows.length()).mapNotNull { rows.optJSONArray(it) }
                    .map { it.optString(0) to if (it.isNull(1)) Format.NONE else it.optString(1) })
            }
            val vol = j.optJSONObject("vol")?.let { v ->
                val d = v.optJSONObject("series")?.optJSONArray("d") ?: JSONArray()
                val y = v.optJSONObject("series")?.optJSONArray("v") ?: JSONArray()
                val ok = (0 until minOf(d.length(), y.length())).filter { !y.optDouble(it).isNaN() }
                Volatility(v.string("regime"), v.number("pct"), v.number("hv1y"), ok.map(d::optString), ok.map { y.optDouble(it) }.toDoubleArray())
            }
            val divs = j.optJSONArray("divs") ?: JSONArray()
            val dividends = (0 until divs.length()).mapNotNull { divs.optJSONArray(it) }
                .map { Dividend(it.optString(0), it.optDouble(1)) }.filter { it.date.length == 10 && !it.amount.isNaN() }
            return StockDetails(sections, vol, dividends, j.optJSONObject("earn")?.let(::earnings))
        }

        private fun earnings(e: JSONObject): Earnings {
            val next = e.optJSONObject("next")?.takeIf { it.string("d").length == 10 }?.let { n ->
                NextReport(n.string("d"), n.string("e"), n.string("tm"), if (n.isNull("est")) null else n.optBoolean("est"),
                    n.number("eps"), n.number("lo"), n.number("hi"), n.number("na"), n.number("ya"), n.number("rev"), n.number("rya"))
            }
            val quarters = e.optJSONArray("q").objects().map { q ->
                Quarter(q.string("p"), q.string("d"), q.string("tm"), q.number("e"), q.number("a"), q.number("s"), q.string("r"), q.number("mv"), q.number("x"))
            }
            val src = e.optJSONArray("src")
            return Earnings(next, quarters, e.optJSONObject("sum") ?: JSONObject(), src?.length() == 1 && src.optString(0) == "earnings_history")
        }
    }
}

/** Text of the reported-quarters table, in the website's column order. */
object EarningsTable {
    val headers = listOf("Quarter", "Reported", "Time", "Estimate", "Actual", "Surprise", "Price move", "vs normal day")
    fun cells(q: Quarter, cur: String) = listOf(q.period, if (q.date.length == 10) Iso.shortDay(q.date) else Format.NONE,
        q.timing.ifEmpty { Format.NONE }, Format.money(q.estimate, cur), Format.money(q.actual, cur),
        Format.change(q.surprise) + if (q.result.isEmpty()) "" else " " + q.result,
        Format.change(q.move * 100), if (q.moveVsNormal.isNaN()) Format.NONE else Format.fixed(q.moveVsNormal, 1) + "×")
}
