package com.asvkarthick.quantratings

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

enum class Range(val label: String) {
    D1("1D"), D5("5D"), M1("1M"), M6("6M"), YTD("YTD"), Y1("1Y"), Y5("5Y"), ALL("All")
}

/** An earnings report shown as an "E" on the chart. result is "beat", "miss" or something else. */
class EarningsMark(val index: Int, val result: String)

/** The points of one range, ready to draw. base is the dashed line the change is measured from. */
class ChartSeries(val range: Range, val values: DoubleArray, val labels: List<String>, val base: Double,
                  val baseLabel: String, val lastLabel: String, val marks: List<EarningsMark>) {
    val last: Double get() = values.last()
    val note: String get() = when (range) {
        Range.D1, Range.D5 -> "5-minute prices, exchange time"
        Range.ALL -> "monthly closes"
        else -> "daily closes"
    }
}

/**
 * The chart file the website uses, data/charts/<market>/<ticker>.js (written by quantrating/charts.py).
 * series() follows the website's app.js, so both show the same prices and changes.
 */
class PriceChart private constructor(val currency: String, private val days: List<Day>, private val dates: List<String>,
                                     private val closes: DoubleArray, private val months: List<String>,
                                     private val monthly: DoubleArray, private val earnings: List<Pair<String, String>>) {
    private class Day(val date: String, val previousClose: Double, val minutes: List<Int>, val prices: DoubleArray)

    fun has(r: Range): Boolean = when (r) {
        Range.D1, Range.D5 -> days.isNotEmpty()
        Range.ALL -> monthly.size > 1
        else -> closes.isNotEmpty()
    }

    fun series(r: Range): ChartSeries {
        if (r == Range.D1 || r == Range.D5) {
            val part = days.takeLast(if (r == Range.D1) 1 else 5)
            val labels = part.flatMap { d -> d.minutes.map { (if (r == Range.D5) monthDay(d.date) + " " else "") + clock(it) } }
            val last = if (r == Range.D1) day(part[0].date) + " " + clock(part[0].minutes.last()) else labels.last()
            return ChartSeries(r, part.flatMap { it.prices.asList() }.toDoubleArray(), labels, part[0].previousClose,
                "Prev close", last, emptyList())
        }
        if (r == Range.ALL) {
            val labels = months.map(::month)
            return ChartSeries(r, monthly, labels, monthly[0], "Start", labels.last(), emptyList())
        }
        val lastDate = dates.last()
        val from = when (r) {
            Range.M1 -> addDays(lastDate, -31)
            Range.M6 -> addDays(lastDate, -183)
            Range.Y1 -> addDays(lastDate, -366)
            Range.YTD -> lastDate.take(4)                   // "2026" sorts before "2026-01-02"
            else -> ""
        }
        val start = dates.indexOfFirst { it >= from }
        val shown = dates.subList(start, dates.size)
        val marks = earnings.filter { it.first >= shown.first() && it.first <= shown.last() }
            .map { (d, result) -> EarningsMark(shown.indexOfFirst { it >= d }, result) }
        return ChartSeries(r, closes.copyOfRange(start, closes.size), shown.map(::day),
            if (start > 0) closes[start - 1] else closes[0],
            if (r == Range.YTD) "Prev year close" else "Start", day(lastDate), marks)
    }

    companion object {
        /** Reads window.QR_CHART["URI"]={...}; Throws JSONException when the file is not a chart. */
        fun parse(js: String): PriceChart {
            val j = JSONObject(js.substring(js.indexOf("]=") + 2))
            val days = j.optJSONObject("intraday")?.optJSONArray("days").objects().map { d ->
                val p = d.getJSONArray("c")
                val ok = (0 until p.length()).filter { !p.isNull(it) }
                Day(d.getString("d"), d.getDouble("pc"), ok.map { d.getJSONArray("m").getInt(it) }, ok.map(p::getDouble).toDoubleArray())
            }.filter { it.prices.isNotEmpty() }

            val daily = j.getJSONObject("daily")
            val gaps = daily.getJSONArray("g")
            val c = daily.getJSONArray("c")
            val dates = ArrayList<String>()
            val closes = ArrayList<Double>()
            val cal = calendar(daily.getString("s"))
            for (i in 0 until c.length()) {
                cal.add(Calendar.DATE, gaps.getInt(i))
                if (!c.isNull(i)) { dates.add(iso(cal)); closes.add(c.getDouble(i)) }
            }

            val m = j.optJSONObject("monthly")
            val md = m?.optJSONArray("d") ?: JSONArray()
            val mc = m?.optJSONArray("c") ?: JSONArray()
            val okMonths = (0 until mc.length()).filter { !mc.isNull(it) }

            val earnings = j.optJSONObject("earn")?.optJSONArray("q").objects()
                .filter { !it.isNull("d") && it.has("d") }.map { it.getString("d") to it.optString("r") }
            return PriceChart(j.optString("cur", "USD"), days, dates, closes.toDoubleArray(),
                okMonths.map(md::getString), okMonths.map(mc::getDouble).toDoubleArray(), earnings)
        }

        /** Distance between grid lines: 1, 2 or 5 times a power of ten. */
        fun niceStep(span: Double): Double {
            val raw = span / 4
            val mag = 10.0.pow(floor(log10(raw)))
            val f = raw / mag
            return (if (f < 1.5) 1.0 else if (f < 3) 2.0 else if (f < 7) 5.0 else 10.0) * mag
        }

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

        private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        private fun monthDay(d: String) = MONTHS[d.substring(5, 7).toInt() - 1] + " " + d.substring(8, 10).toInt()
        private fun day(d: String) = monthDay(d) + ", " + d.take(4)
        private fun month(d: String) = MONTHS[d.substring(5, 7).toInt() - 1] + " " + d.take(4)
        private fun clock(m: Int) = String.format(Locale.US, "%02d:%02d", m / 60, m % 60)

        private fun calendar(iso: String) = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(iso.take(4).toInt(), iso.substring(5, 7).toInt() - 1, iso.substring(8, 10).toInt())
        }
        private fun iso(c: Calendar) = String.format(Locale.US, "%04d-%02d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DATE))
        private fun addDays(d: String, n: Int) = iso(calendar(d).apply { add(Calendar.DATE, n) })
    }
}
