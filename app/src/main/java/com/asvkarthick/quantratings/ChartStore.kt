package com.asvkarthick.quantratings

import java.io.File
import java.io.IOException

/** Downloads one stock's chart file from the website when it is opened, and keeps a copy for offline use. */
class ChartStore(private val root: File, private val baseUrl: String, private val http: Http = WebHttp) {
    fun saved(market: String, ticker: String): PriceChart? {
        val f = file(market, ticker)
        return if (!f.exists()) null else try { PriceChart.parse(f.readText()) } catch (e: Exception) {
            f.delete()                                       // damaged copy: download it again
            null
        }
    }

    /** The newest chart, or null when the saved copy is still current. */
    fun update(market: String, ticker: String): PriceChart? {
        val f = file(market, ticker)
        val tag = File(f.path + ".etag")
        val r = http.get("$baseUrl/$market/${f.name}", if (f.exists() && tag.exists()) tag.readText() else null)
        if (r.code == 304) return null
        if (r.code != 200) throw HttpError(r.code, "$market/${f.name}")
        val chart = PriceChart.parse(String(r.body))         // never save something that is not a chart
        f.parentFile?.mkdirs()
        tag.delete()
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(r.body)
        if (!tmp.renameTo(f)) throw IOException("Could not save the chart")
        r.etag?.let(tag::writeText)
        return chart
    }

    private fun file(market: String, ticker: String) = File(File(root, market), safeName(ticker) + ".js")

    companion object {
        /** Same rule as safe_name() in quantrating/charts.py: M&M.NS -> M_M.NS */
        fun safeName(ticker: String) = ticker.replace(Regex("[^A-Za-z0-9.\\-]"), "_")
    }
}
