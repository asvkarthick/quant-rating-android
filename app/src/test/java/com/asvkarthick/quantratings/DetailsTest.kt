package com.asvkarthick.quantratings

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The *expected.txt files were produced by running the website's own app.js on the same data. */
class DetailsTest {
    private fun res(path: String) = javaClass.classLoader!!.getResourceAsStream(path)!!.use { String(it.readBytes()) }
    private fun plain(v: Double) = if (v.isNaN()) "" else if (v == Math.rint(v)) v.toLong().toString() else v.toString()

    @Test fun earningsMatchTheWebsite() {
        val c = PriceChart.parse(res("charts/URI.js"))
        val e = c.details.earnings!!
        val n = e.next!!
        val out = ArrayList<String>()
        out.add(listOf("us/URI.js", n.daysFrom("2026-12-30"), n.dateText, n.timingText + " Estimated date", e.summary).joinToString("|"))
        n.rows(c.currency).mapTo(out) { "  n|${it.first}|${it.second}" }
        e.quarters.asReversed().mapTo(out) { "  q|" + EarningsTable.cells(it, c.currency).joinToString("|") }
        assertEquals(res("charts/URI-earnings-expected.txt").trimEnd().lines(), out)
        assertEquals(EarningsTable.headers.size, EarningsTable.cells(e.quarters[0], "USD").size)
    }

    @Test fun historyMatchesTheWebsite() {
        val out = ArrayList<String>()
        for (t in listOf("SPY", "URI")) {
            val h = RatingHistory.parse(res("hist/$t.js"))
            for (r in HistoryRange.values()) out.add("$t.js|${r.label}|" + h.days(r).joinToString(" ") { d ->
                listOf(d.date, plain(d.score), d.rating, d.grades.joinToString(","),
                    when (d.event) { RatingDay.Event.FIRST -> "First"; RatingDay.Event.UPGRADE -> "Upgrade"; RatingDay.Event.DOWNGRADE -> "Downgrade"; else -> "" },
                    d.grades.indices.joinToString("") { if (d.gradeChanged(it)) "1" else "0" },
                    if (d.scoreChange.isNaN()) "" else String.format(java.util.Locale.US, "%.2f", d.scoreChange).replace("-0.00", "0.00")).joinToString(";")
            })
        }
        assertEquals(res("hist/expected.txt").trimEnd().lines().sorted(), out.sorted())
        val h = RatingHistory.parse(res("hist/URI.js"))
        assertEquals("since Dec 11, 2026 (8 rating days) · score 4.82 to 4.89 · 0 upgrades, 0 downgrades · 8 of 8 dates", h.summary(h.days(HistoryRange.ALL)))
        assertTrue(RatingHistory.parse(res("hist/SPY.js")).summary(RatingHistory.parse(res("hist/SPY.js")).days(HistoryRange.ALL)).contains("1 upgrade,"))
    }

    @Test fun historyWithGaps() {
        val h = RatingHistory.parse("""x["us:A"]={"dates":["2026-01-02","2026-12-01","2026-12-29"],"sc":[2.0,null,null],"r":["Sell",null,"Not Rated"],"g":["B,C",null,"NA,C"],"factors":["value","growth"]};""")
        val all = h.days(HistoryRange.ALL)
        assertEquals(2, all.size)
        assertTrue(all[1].score.isNaN() && all[1].scoreChange.isNaN() && all[1].gradeChanged(0) && !all[1].gradeChanged(1))
        assertEquals(1, h.days(HistoryRange.M1).size)
        assertTrue(RatingHistory.parse("""x["us:A"]={"dates":[],"sc":[],"r":[]};""").days(HistoryRange.ALL).isEmpty())
        try { RatingHistory.parse("<html>404</html>"); fail() } catch (e: org.json.JSONException) { }
    }

    @Test fun statisticsAndOddData() {
        val d = PriceChart.parse(res("charts/URI.js")).details
        assertEquals(listOf("Trading", "Volatility", "Valuation", "Dividends", "Analysts"), d.sections.map { it.title })
        assertTrue(d.sections.all { it.rows.isNotEmpty() } && d.dividends.isNotEmpty() && d.volatility!!.values.size > 2)
        val empty = StockDetails.parse(JSONObject("{}"))
        assertTrue(empty.sections.isEmpty() && empty.earnings == null && empty.volatility == null)
        val odd = StockDetails.parse(JSONObject("""{"stats":[{"h":"X","rows":[["a",null],5]}],"divs":[["2026-01-02",0.1234],["bad",1]],"earn":{"next":null,"q":[{"p":"Sep '26","e":-1.5,"a":-1.2,"s":null}],"sum":{}},"vol":{}}"""))
        assertEquals("a" to Format.NONE, odd.sections[0].rows.single())
        assertEquals("$0.1234", Format.dividend(odd.dividends.single().amount, "USD"))
        assertEquals("No estimates to compare", odd.earnings!!.summary)
        assertEquals(listOf("Sep '26", "–", "–", "-$1.50", "-$1.20", "–", "–", "–"), EarningsTable.cells(odd.earnings!!.quarters[0], "USD"))
        assertEquals("₹2.50 Cr", Format.large(2.5e7, "INR"))
        assertEquals("82nd 11th", Format.ordinal(82.4) + " " + Format.ordinal(11.0))
    }
}
