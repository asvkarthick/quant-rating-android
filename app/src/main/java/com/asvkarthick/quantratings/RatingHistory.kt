package com.asvkarthick.quantratings

import org.json.JSONArray
import org.json.JSONObject

enum class HistoryRange(val label: String, val days: Int) { M1("1M", 31), M3("3M", 92), M6("6M", 183), Y1("1Y", 366), ALL("All", 0) }

/** One saved rating day, compared with the saved day before it. */
class RatingDay(val date: String, val score: Double, val rating: String, val grades: List<String>, val before: RatingDay?) {
    enum class Event { FIRST, UPGRADE, DOWNGRADE, NONE }

    val event: Event = when {
        before == null -> Event.FIRST
        before.rating == rating -> Event.NONE
        rank(rating) > rank(before.rating) -> Event.UPGRADE
        else -> Event.DOWNGRADE
    }
    val scoreChange: Double get() = if (before == null) Double.NaN else score - before.score
    fun gradeChanged(i: Int) = before != null && grades[i] != before.grades.getOrNull(i)
    val anyChange: Boolean get() = event != Event.NONE || grades.indices.any(::gradeChanged)

    private fun rank(r: String) = listOf("Strong Sell", "Sell", "Hold", "Buy", "Strong Buy").indexOf(r)
}

/** The website's rating history file, data/hist/<us, us_etf, in or in_etf>/<ticker>.js. */
class RatingHistory private constructor(val factors: List<String>, private val all: List<RatingDay>) {
    /** Oldest first. */
    fun days(range: HistoryRange): List<RatingDay> {
        val last = all.lastOrNull() ?: return emptyList()
        if (range == HistoryRange.ALL) return all
        val from = Iso.addDays(lastSiteDate.ifEmpty { last.date }, -range.days)
        return all.filter { it.date >= from }
    }
    private var lastSiteDate = ""

    /** "since Dec 11, 2026 (8 rating days) · score 4.82 to 4.89 · 0 upgrades, 0 downgrades · 8 of 8 dates" */
    fun summary(shown: List<RatingDay>): String {
        val last = shown.last()
        val same = shown.takeLastWhile { it.rating == last.rating }
        val ups = shown.count { it.event == RatingDay.Event.UPGRADE }
        val downs = shown.count { it.event == RatingDay.Event.DOWNGRADE }
        fun many(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"
        return "since ${Iso.day(same[0].date)} (${many(same.size, "rating day")}) · score ${Format.score(shown[0].score)} to " +
            "${Format.score(last.score)} · ${many(ups, "upgrade")}, ${many(downs, "downgrade")} · ${shown.size} of ${all.size} dates"
    }

    companion object {
        /** Reads window.QR_HIST["us:URI"]={...}; Throws JSONException when the file is not a history. */
        fun parse(js: String): RatingHistory {
            val j = JSONObject(js.substring(js.indexOf("]=") + 2))
            val dates = j.getJSONArray("dates")
            val scores = j.getJSONArray("sc")
            val ratings = j.getJSONArray("r")
            val grades = j.optJSONArray("g") ?: JSONArray()
            val f = j.optJSONArray("factors") ?: JSONArray()
            val factors = (0 until f.length()).map(f::getString)
            val out = ArrayList<RatingDay>()
            for (i in 0 until dates.length()) {
                if (scores.isNull(i) && ratings.isNull(i)) continue
                val g = if (grades.isNull(i)) emptyList() else grades.getString(i).split(",")
                out.add(RatingDay(dates.getString(i), if (scores.isNull(i)) Double.NaN else scores.getDouble(i),
                    if (ratings.isNull(i)) "Not Rated" else ratings.getString(i),
                    factors.indices.map { g.getOrNull(it) ?: "NA" }, out.lastOrNull()))
            }
            return RatingHistory(factors, out).apply { if (dates.length() > 0) lastSiteDate = dates.getString(dates.length() - 1) }
        }
    }
}
