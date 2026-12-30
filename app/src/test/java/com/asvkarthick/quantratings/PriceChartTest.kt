package com.asvkarthick.quantratings

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.util.Locale

class PriceChartTest {
    private fun res(path: String) = javaClass.classLoader!!.getResourceAsStream("charts/$path")!!.use { String(it.readBytes()) }

    /** URI-expected.txt was produced by running the website's own app.js on URI.js (demo prices, real earnings). */
    @Test fun matchesTheWebsite() {
        val c = PriceChart.parse(res("URI.js"))
        val lines = res("URI-expected.txt").trim().lines()
        assertEquals(Range.values().size, lines.size)
        for ((r, line) in Range.values().zip(lines)) assertEquals(line, describe("URI.js", c, r))
    }

    @Test fun missingPartsAreHandled() {
        val c = PriceChart.parse("""window.QR_CHART["X"]={"cur":"INR","daily":{"s":"2026-12-24","g":[0,4,1],"c":[10,null,12.5]},"monthly":null,"intraday":null,"earn":null};""")
        assertFalse(c.has(Range.D1) || c.has(Range.ALL))
        val s = c.series(Range.Y1)
        assertArrayEquals(doubleArrayOf(10.0, 12.5), s.values, 0.0)
        assertEquals("Dec 29, 2026", s.lastLabel)
        try { PriceChart.parse("<html>404</html>"); fail() } catch (e: org.json.JSONException) { }
    }

    @Test fun storeDownloadsOnceAndSurvivesErrors() {
        val dir = Files.createTempDirectory("charts").toFile()
        var body = res("URI.js"); var code = 200; val urls = ArrayList<String>()
        val store = SiteFiles(dir, "http://x", Http { url, etag ->
            urls.add(url)
            if (code != 200) HttpReply(code, null, ByteArray(0))
            else if (etag == "" + body.hashCode()) HttpReply(304, null, ByteArray(0))
            else HttpReply(200, "" + body.hashCode(), body.toByteArray())
        }, PriceChart::parse)
        assertNull(store.saved("in", "M&M.NS"))
        assertNotNull(store.update("in", "M&M.NS"))
        assertEquals("http://x/in/M_M.NS.js", urls[0])
        assertNull("unchanged", store.update("in", "M&M.NS"))
        body = "<html>oops</html>"
        try { store.update("in", "M&M.NS"); fail() } catch (e: org.json.JSONException) { }
        code = 404
        try { store.update("in", "M&M.NS"); fail() } catch (e: HttpError) { assertEquals(404, e.code) }
        assertNotNull("saved chart is kept", store.saved("in", "M&M.NS"))
        dir.deleteRecursively()
    }

    companion object {
        private fun plain(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else v.toString()
        fun describe(name: String, c: PriceChart, r: Range): String {
            val s = c.series(r)
            return listOf(name, r.label, s.values.size, String.format(Locale.US, "%.3f", s.values.sum()), plain(s.last), plain(s.base),
                s.baseLabel, s.labels[0], s.labels[s.labels.size / 2], s.lastLabel,
                s.marks.joinToString(" ") { "${it.index}${it.result}" }).joinToString("|")
        }
    }
}
