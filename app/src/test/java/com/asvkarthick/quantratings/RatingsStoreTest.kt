package com.asvkarthick.quantratings

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class RatingsStoreTest {
    private lateinit var dir: File
    private val server = HashMap<String, ByteArray>()       // path -> content; the ETag is its hash
    private val status = HashMap<String, Int>()             // forced status codes
    private var bodies = 0
    private val http = Http { url, etag ->
        val path = url.removePrefix("http://x/")
        val b = server[path]
        val tag = b?.contentHashCode()?.toString()
        when {
            path in status -> HttpReply(status.getValue(path), null, ByteArray(0))
            b == null -> HttpReply(404, null, ByteArray(0))
            tag == etag -> HttpReply(304, null, ByteArray(0))
            else -> { bodies++; HttpReply(200, tag, b) }
        }
    }
    private lateinit var store: RatingsStore

    private fun res(path: String) = javaClass.classLoader!!.getResourceAsStream(path)?.use { it.readBytes() }

    @Before fun setUp() {
        dir = Files.createTempDirectory("store").toFile()
        for (m in listOf("us", "in")) for (f in RatingsStore.REQUIRED + RatingsStore.OPTIONAL + RatingsStore.META)
            res("$m/$f")?.let { server["$m/$f"] = it }
        store = RatingsStore(dir, "http://x", http)
    }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun newMeta(asOf: String) {
        server["us/meta.json"] = String(server.getValue("us/meta.json")).replace("2026-12-28", asOf).toByteArray()
    }

    @Test fun firstDownloadThenUnchanged() {
        assertNull(store.load("us"))
        assertEquals(RatingsStore.Outcome.UPDATED, store.refresh("us"))
        val n = bodies
        assertEquals(RatingsStore.Outcome.UNCHANGED, store.refresh("us"))
        assertEquals("second check downloads nothing", n, bodies)
        val d = store.load("us")!!
        assertEquals("2026-12-28", d.meta.asOf)
        assertEquals(518, d.stocks.size)
        assertEquals(41, d.etfs.size)
        assertEquals("MAR", d.signals[0].ticker)
        assertEquals("Hold", d.find("MMM")!!.rating)
        assertEquals(18.870838, d.number("latest_metrics.csv", "MMM", "pe_fwd"), 1e-9)
    }

    @Test fun indiaHasNoSignalsFile() {
        assertEquals(RatingsStore.Outcome.UPDATED, store.refresh("in"))
        val d = store.load("in")!!
        assertEquals(138, d.stocks.size)
        assertTrue(d.signals.isEmpty())
    }

    @Test fun failedDownloadKeepsOldData() {
        store.refresh("us")
        newMeta("2026-12-29")
        server["us/latest_ratings.csv"] = String(server.getValue("us/latest_ratings.csv")).replace("MMM,3M,", "MMM,NEW,").toByteArray()
        status["us/latest_metrics.csv"] = 429
        try { store.refresh("us"); fail() } catch (e: HttpError) { assertEquals(429, e.code) }
        assertEquals("3M", store.load("us")!!.find("MMM")!!.name)
        status.clear()
        assertEquals(RatingsStore.Outcome.UPDATED, store.refresh("us"))
        assertEquals("NEW", store.load("us")!!.find("MMM")!!.name)
    }

    @Test fun brokenRatingsAreRejected() {
        store.refresh("us")
        newMeta("2026-12-29")
        for (bad in listOf("oops", "ticker,name,sector,quant_score,quant_rating\nA,A,B,3,Hold\n")) {
            server["us/latest_ratings.csv"] = bad.toByteArray()
            try { store.refresh("us"); fail() } catch (e: IOException) { }
            assertEquals(518, store.load("us")!!.stocks.size)
        }
    }

    @Test fun newDateWithOldRatingsWaits() {
        store.refresh("us")
        newMeta("2026-12-29")                                // GitHub still serves the cached ratings file
        assertEquals(RatingsStore.Outcome.NOT_READY, store.refresh("us"))
        assertEquals("2026-12-28", store.load("us")!!.meta.asOf)
        server["us/latest_ratings.csv"] = server.getValue("us/latest_ratings.csv") + "\n".toByteArray()
        assertEquals(RatingsStore.Outcome.UPDATED, store.refresh("us"))
        assertEquals("2026-12-29", store.load("us")!!.meta.asOf)
    }

    @Test fun recoversFromInterruptedSwap() {
        store.refresh("us")
        File(dir, "us").renameTo(File(dir, "us.old"))
        assertEquals(518, store.load("us")!!.stocks.size)
    }
}
