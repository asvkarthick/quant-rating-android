package com.asvkarthick.quantratings

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONException
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Date
import java.util.concurrent.Executors

/** Holds the data for the whole app, so rotating the phone or changing screens never reloads it. */
class QuantApp : Application() {
    // Everything below is read and written on the main thread only.
    val data = HashMap<String, MarketData>()
    var busy = false; private set
    var loaded = false; private set
    var checkedAt: Date? = null; private set
    var error: String? = null; private set
    var market = "us"
    var tab = R.id.tab_stocks
    var search = ""
    var rating: String? = null
    var sort = Sort.TOP

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    private var lastCheck = 0L
    private lateinit var store: RatingsStore
    private val siteWorker = Executors.newFixedThreadPool(2)        // stock files never wait for a ratings update
    private lateinit var charts: SiteFiles<PriceChart>
    private lateinit var histories: SiteFiles<RatingHistory>

    override fun onCreate() {
        super.onCreate()
        store = RatingsStore(File(filesDir, "ratings").apply { mkdirs() }, Config.BASE_URL)
        charts = SiteFiles(File(cacheDir, "charts"), Config.SITE_DATA_URL + "/charts", parse = PriceChart::parse)
        histories = SiteFiles(File(cacheDir, "hist"), Config.SITE_DATA_URL + "/hist", parse = RatingHistory::parse)
        market = prefs().getString("market", "us") ?: "us"
        worker.execute {                                     // show the saved ratings first
            val saved = Config.MARKETS.mapNotNull(::loadSafely)
            main.post {
                for (d in saved) if (d.market !in data) data[d.market] = d
                loaded = true
                changed()
            }
        }
    }

    /** Checks GitHub for new ratings. Called every time the app is opened. */
    fun refresh(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (busy || (!force && lastCheck != 0L && now - lastCheck < Config.MIN_RECHECK_MS)) return
        busy = true
        lastCheck = now
        changed()
        worker.execute {
            val fresh = ArrayList<MarketData>()
            var problem: String? = null
            for (m in Config.MARKETS) {
                try {
                    if (store.refresh(m) == RatingsStore.Outcome.UPDATED) store.load(m)?.let(fresh::add)
                } catch (e: Exception) {
                    Log.w("QuantRatings", "refresh $m failed", e)
                    problem = explain(e)
                }
            }
            main.post {
                for (d in fresh) data[d.market] = d
                error = problem
                if (problem == null) checkedAt = Date() else lastCheck = 0L     // retry on the next open
                busy = false
                changed()
            }
        }
    }

    /** Prices, key statistics and earnings of one stock or ETF. */
    fun loadChart(market: String, ticker: String, done: (PriceChart?, String?, Boolean) -> Unit) =
        load(charts, market, ticker, "price data", done)

    /** Rating history. ETFs have their own folder on the website, such as us_etf. */
    fun loadHistory(market: String, etf: Boolean, ticker: String, done: (RatingHistory?, String?, Boolean) -> Unit) =
        load(histories, if (etf) market + "_etf" else market, ticker, "rating history", done)

    /**
     * Shows the saved copy at once, then a newer one if the website has it.
     * done(value, message, finished) runs on the main thread; a null value means "nothing new".
     */
    private fun <T : Any> load(files: SiteFiles<T>, folder: String, ticker: String, what: String, done: (T?, String?, Boolean) -> Unit) {
        siteWorker.execute {
            val saved = files.saved(folder, ticker)
            if (saved != null) main.post { done(saved, null, false) }
            var fresh: T? = null
            val message = try {
                fresh = files.update(folder, ticker)
                null
            } catch (e: Exception) {
                Log.w("QuantRatings", "$what $folder/$ticker failed", e)
                when {
                    e is HttpError && e.code == 404 -> "The website has no $what for $ticker yet."
                    e is JSONException -> "The $what could not be read."
                    else -> explain(e)
                } + if (saved != null) " Showing the saved copy." else ""
            }
            main.post { done(fresh, message, true) }
        }
    }

    fun listen(l: () -> Unit) { listeners.add(l); l() }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
    private fun changed() { for (l in listeners.toList()) l() }

    fun prefs() = getSharedPreferences("app", Context.MODE_PRIVATE)
    // Copy the set: Android does not allow changing the one it returns.
    fun watchlist(): Set<String> = HashSet(prefs().getStringSet("watchlist", null) ?: emptySet())
    fun toggleWatch(ticker: String) {
        val s = HashSet(watchlist())
        if (!s.remove(ticker)) s.add(ticker)
        prefs().edit().putStringSet("watchlist", s).apply()
        changed()
    }

    private fun loadSafely(m: String): MarketData? = try { store.load(m) } catch (e: Exception) {
        Log.w("QuantRatings", "saved $m ratings unreadable", e); null
    }

    private fun explain(e: Exception): String = when {
        e is UnknownHostException -> "No internet connection."
        e is SocketTimeoutException -> "GitHub did not answer in time."
        e is HttpError && e.code == 429 -> "GitHub is limiting downloads from this network. Try again later."
        e is HttpError && e.code == 404 -> "Ratings files were not found on GitHub."
        else -> "Could not update: ${e.message ?: e.javaClass.simpleName}."
    }
}
