package com.asvkarthick.quantratings

/** Settings you may want to change. */
object Config {
    /** Folder on GitHub that holds us/ and in/. Point it at quant-rating-test to try changes there. */
    const val BASE_URL = "https://raw.githubusercontent.com/asvkarthick/quant-rating-engine/main/outputs"

    /** Reopening the app within this time does not check GitHub again (Refresh always does). */
    const val MIN_RECHECK_MS = 30_000L

    /** Show a warning when the ratings are older than this many days (covers a long weekend). */
    const val STALE_DAYS = 4L

    val MARKETS = listOf("us", "in")
}
