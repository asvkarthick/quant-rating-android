package com.asvkarthick.quantratings

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import java.util.zip.GZIPInputStream

class HttpReply(val code: Int, val etag: String?, val body: ByteArray)

/** Small seam so the tests can run without a network. */
fun interface Http { fun get(url: String, etag: String?): HttpReply }

class HttpError(val code: Int, file: String) : IOException("HTTP $code for $file")

object WebHttp : Http {
    override fun get(url: String, etag: String?): HttpReply {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.useCaches = false
        c.setRequestProperty("Accept-Encoding", "gzip")
        if (etag != null) c.setRequestProperty("If-None-Match", etag)
        try {
            val code = c.responseCode
            if (code != 200) return HttpReply(code, null, ByteArray(0))
            val body = (if (c.contentEncoding == "gzip") GZIPInputStream(c.inputStream) else c.inputStream)
                .use { it.readBytes() }
            return HttpReply(200, c.getHeaderField("ETag"), body)
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Keeps the last good copy of each market on the phone and updates it from GitHub.
 * A market's files are replaced together or not at all, so ratings and metrics always match.
 * Call refresh() and load() on a background thread, one at a time.
 */
class RatingsStore(private val root: File, private val baseUrl: String, private val http: Http = WebHttp) {
    enum class Outcome { UPDATED, UNCHANGED, NOT_READY }

    fun refresh(market: String): Outcome {
        val cur = current(market)
        val tags = Properties()
        val tagFile = File(cur, TAGS)
        if (tagFile.exists()) tagFile.inputStream().use(tags::load)
        val oldMeta = File(cur, META).takeIf { it.exists() }?.readText()?.let(Meta::parse)

        // 1. The tiny meta.json tells us whether anything changed.
        val metaReply = http.get("$baseUrl/$market/$META", tags.getProperty(META).takeIf { oldMeta != null })
        if (metaReply.code == 304) return Outcome.UNCHANGED
        if (metaReply.code != 200) throw HttpError(metaReply.code, "$market/$META")
        val meta = Meta.parse(String(metaReply.body))
        if (meta.asOf.isEmpty()) throw IOException("$market/$META has no as_of date")

        // 2. Download the other files next to the current ones.
        val next = File(root, "$market.new")
        next.deleteRecursively()
        if (!next.mkdirs()) throw IOException("No storage space for ratings")
        try {
            val newTags = Properties()
            fun save(name: String, r: HttpReply) {
                File(next, name).writeBytes(r.body)
                r.etag?.let { newTags.setProperty(name, it) }
            }
            for (name in REQUIRED + OPTIONAL) {
                val old = File(cur, name)
                val r = http.get("$baseUrl/$market/$name", tags.getProperty(name).takeIf { old.exists() })
                when {
                    r.code == 200 -> save(name, r)
                    r.code == 304 -> {
                        // GitHub caches files for 5 minutes, one by one: a new date with old ratings
                        // means the new ratings file has not arrived yet.
                        if (name == RATINGS && oldMeta != null && oldMeta.asOf != meta.asOf) return Outcome.NOT_READY
                        old.copyTo(File(next, name))
                        tags.getProperty(name)?.let { newTags.setProperty(name, it) }
                    }
                    r.code == 404 && name in OPTIONAL -> Unit
                    else -> throw HttpError(r.code, "$market/$name")
                }
            }
            save(META, metaReply)
            File(next, TAGS).outputStream().use { newTags.store(it, null) }

            // 3. Never replace good data with a broken or half-empty file.
            val ratings = Csv.parse(File(next, RATINGS).readText())
            if (listOf("name", "sector", "quant_score", "quant_rating").any { !ratings.has(it) })
                throw IOException("$market/$RATINGS has an unexpected format")
            if (ratings.rows.isEmpty() || ratings.rows.size < meta.universe / 2)
                throw IOException("$market/$RATINGS is incomplete")

            // 4. Swap the folders.
            val live = File(root, market)
            val old = File(root, "$market.old")
            old.deleteRecursively()
            if (live.exists() && !live.renameTo(old)) throw IOException("Could not replace saved ratings")
            if (!next.renameTo(live)) throw IOException("Could not save ratings")
            old.deleteRecursively()
            return Outcome.UPDATED
        } finally {
            next.deleteRecursively()
        }
    }

    /** The saved ratings, or null before the first successful download. */
    fun load(market: String): MarketData? {
        val dir = current(market)
        val meta = File(dir, META)
        if (!meta.exists()) return null
        val files = (REQUIRED + OPTIONAL).map { File(dir, it) }.filter { it.exists() }
            .associate { it.name to Csv.parse(it.readText()) }
        return MarketData(market, Meta.parse(meta.readText()), files)
    }

    /** Falls back to the previous folder if the app was killed in the middle of a swap. */
    private fun current(market: String): File {
        val live = File(root, market)
        val old = File(root, "$market.old")
        if (!live.exists() && old.exists()) old.renameTo(live)
        return live
    }

    companion object {
        const val META = "meta.json"
        const val RATINGS = "latest_ratings.csv"
        private const val TAGS = "etags.properties"
        val REQUIRED = listOf(RATINGS, "latest_metrics.csv", "latest_percentiles.csv", "etf_ratings.csv", "etf_metrics.csv")
        val OPTIONAL = listOf("signals.csv")
    }
}
