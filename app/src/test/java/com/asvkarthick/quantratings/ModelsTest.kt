package com.asvkarthick.quantratings

import org.junit.Assert.*
import org.junit.Test

class ModelsTest {
    private fun csv(path: String) = Csv.parse(javaClass.classLoader!!.getResourceAsStream(path)!!.use { String(it.readBytes()) })

    @Test fun csvHandlesQuotesAndGaps() {
        val c = Csv.parse("a,b,c\r\n1,\"x, \"\"y\"\"\",\n,inf,z")
        assertEquals("x, \"y\"", c.text(c.rows[0], "b"))
        assertTrue(c.number(c.rows[0], "c").isNaN())
        assertEquals(Double.POSITIVE_INFINITY, c.number(c.rows[1], "b"), 0.0)
        assertEquals("", c.text(c.rows[1], "missing"))
        assertTrue(Csv.parse("").rows.isEmpty())
    }

    @Test fun formatting() {
        assertEquals("$1,234.50", Format.price(1234.5, "USD"))
        assertEquals("₹99.00", Format.price(99.0, "INR"))
        assertEquals("$96.62B", Format.big(96623263744.0, "USD"))
        assertEquals("18.9x", Format.metric("pe_fwd", 18.870838))
        assertEquals("negative", Format.metric("pe_fwd", -4.0))
        assertEquals("+7.2%", Format.metric("ret_1m", 0.0719))
        assertEquals(Format.NONE, Format.metric("roe", Double.NaN))
        for (m in Cfg.factors.values.flatten()) assertTrue(m.first, m.first in Format.metrics)
    }

    @Test fun everyRowHasEveryColumn() {
        for (m in listOf("us", "in")) for (f in RatingsStore.REQUIRED) {
            val c = csv("$m/$f")
            assertTrue("$m/$f", c.rows.isNotEmpty() && c.rows.all { it.size == c.header.size })
        }
    }

    @Test fun searchFilterAndSort() {
        val d = MarketData("us", Meta("2026-12-28", "", 518), mapOf("latest_ratings.csv" to csv("us/latest_ratings.csv")))
        val top = d.stocks.query("", null, Sort.TOP)
        assertEquals(518, top.size)
        assertTrue(top.last().score.isNaN())                 // unrated stocks go last ...
        assertTrue(top.zipWithNext().all { (a, b) -> b.score.isNaN() || a.score >= b.score })
        val low = d.stocks.query("", null, Sort.LOW)
        assertTrue(low.last().score.isNaN() && low.first().score <= low[1].score)   // ... in both directions
        assertTrue(d.stocks.query(" marriott ", null, Sort.NAME).any { it.ticker == "MAR" })
        assertTrue(d.stocks.query("", "Strong Buy", Sort.SIZE).all { it.score >= 4.5 })
    }

    @Test fun kotlinScorerMatchesPublishedRatings() {
        for ((m, analysts) in listOf("us" to true, "in" to false)) {
            val c = csv("$m/latest_metrics.csv")
            val cols = Cfg.factors.values.flatten().map { it.first } + listOf("vol_1y", "market_cap", "n_analysts")
            val t = Table(c.rows.map { it[0] }, Array(c.rows.size) { c.text(c.rows[it], "sector") },
                Array(c.rows.size) { c.text(c.rows[it], "quote_type") },
                cols.associateWith { n -> DoubleArray(c.rows.size) { c.number(c.rows[it], n) } })
            val r = QuantScorer.score(t, analysts)
            val p = csv("$m/latest_ratings.csv")
            val by = p.rows.associateBy { it[0] }
            t.tickers.forEachIndexed { i, k ->
                assertEquals("$m $k", p.number(by.getValue(k), "quant_score"), r.score[i], 1e-9)
                assertEquals("$m $k", p.text(by.getValue(k), "quant_rating"), r.rating[i])
            }
        }
    }
}
