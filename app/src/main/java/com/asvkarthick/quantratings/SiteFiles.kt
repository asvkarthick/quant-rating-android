package com.asvkarthick.quantratings

import java.io.File
import java.io.IOException

/**
 * One kind of per-stock file from the website: price charts or rating histories.
 * Each file is downloaded when its stock is opened, and a copy is kept for offline use.
 */
class SiteFiles<T : Any>(private val root: File, private val baseUrl: String, private val http: Http = WebHttp,
                         private val parse: (String) -> T) {
    fun saved(folder: String, ticker: String): T? {
        val f = file(folder, ticker)
        return if (!f.exists()) null else try { parse(f.readText()) } catch (e: Exception) {
            f.delete()                                       // damaged copy: download it again
            null
        }
    }

    /** The newest version, or null when the saved copy is still current. */
    fun update(folder: String, ticker: String): T? {
        val f = file(folder, ticker)
        val tag = File(f.path + ".etag")
        val r = http.get("$baseUrl/$folder/${f.name}", if (f.exists() && tag.exists()) tag.readText() else null)
        if (r.code == 304) return null
        if (r.code != 200) throw HttpError(r.code, "$folder/${f.name}")
        val value = parse(String(r.body))                    // never save something that cannot be read
        f.parentFile?.mkdirs()
        tag.delete()
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(r.body)
        if (!tmp.renameTo(f)) throw IOException("Could not save ${f.name}")
        r.etag?.let(tag::writeText)
        return value
    }

    private fun file(folder: String, ticker: String) = File(File(root, folder), safeName(ticker) + ".js")

    companion object {
        /** Same rule as safe_name() in quantrating/charts.py: M&M.NS -> M_M.NS */
        fun safeName(ticker: String) = ticker.replace(Regex("[^A-Za-z0-9.\\-]"), "_")
    }
}
