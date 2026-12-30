package com.asvkarthick.quantratings

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Turns raw values into text. No Android classes, so it is easy to test. */
object Format {
    const val NONE = "–"

    fun price(v: Double, currency: String): String {
        if (!v.isFinite()) return NONE
        val sign = when (currency) { "USD" -> "$"; "INR" -> "₹"; else -> "$currency " }
        return sign + String.format(Locale.US, "%,.2f", v)
    }
    fun score(v: Double) = if (v.isFinite()) String.format(Locale.US, "%.2f", v) else NONE
    fun percent(v: Double) = if (v.isFinite()) String.format(Locale.US, "%.1f%%", v * 100) else NONE
    fun signed(v: Double) = if (v.isFinite()) String.format(Locale.US, "%+.1f%%", v * 100) else NONE
    fun big(v: Double, currency: String): String {
        if (!v.isFinite()) return NONE
        val (d, s) = when { abs(v) >= 1e12 -> 1e12 to "T"; abs(v) >= 1e9 -> 1e9 to "B"; else -> 1e6 to "M" }
        return price(v / d, currency) + s
    }
    fun multiple(v: Double) = when {
        v.isNaN() -> NONE
        v <= 0 || v.isInfinite() -> "negative"
        else -> String.format(Locale.US, "%.1fx", v)
    }

    /** Like JavaScript's toFixed(), so the app rounds exactly as the website does. */
    fun fixed(v: Double, digits: Int): String = BigDecimal(v).setScale(digits, RoundingMode.HALF_UP).toPlainString()
    private fun grouped(v: Double, digits: Int): String =
        String.format(Locale.US, "%,.${digits}f", BigDecimal(v.toString()).setScale(digits, RoundingMode.HALF_UP))

    fun symbol(currency: String) = if (currency == "INR") "₹" else "$"
    /** EPS and similar small amounts: -$1.20 */
    fun money(v: Double, currency: String) = if (!v.isFinite()) NONE else (if (v < 0) "-" else "") + symbol(currency) + grouped(abs(v), 2)
    fun large(v: Double, currency: String): String {
        if (!v.isFinite()) return NONE
        val units = if (currency == "INR") listOf(1e12 to "T", 1e9 to "B", 1e7 to " Cr") else listOf(1e12 to "T", 1e9 to "B", 1e6 to "M")
        val u = units.firstOrNull { abs(v) >= it.first } ?: return symbol(currency) + grouped(v, 0)
        return symbol(currency) + grouped(v / u.first, 2) + u.second
    }
    fun dividend(v: Double, currency: String) = symbol(currency) + grouped(v, if (v < 1) 4 else 2)
    /** A value that is already in percent: 2.3 -> +2.3% */
    fun change(v: Double) = if (!v.isFinite()) NONE else (if (v > 0) "+" else "") + fixed(v, 1) + "%"
    fun ordinal(v: Double): String {
        val n = v.roundToInt()
        return "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    }

    enum class Kind { MULTIPLE, RATIO, PERCENT, SIGNED, NUMBER }
    class Metric(val label: String, val kind: Kind)

    fun metric(column: String, v: Double): String = when (metrics[column]?.kind) {
        Kind.MULTIPLE -> multiple(v)
        Kind.RATIO -> if (v.isFinite()) String.format(Locale.US, "%.1fx", v) else NONE
        Kind.PERCENT -> percent(v)
        Kind.SIGNED -> signed(v)
        else -> score(v)
    }

    val metrics = mapOf(
        "pe_fwd" to Metric("P/E, next year", Kind.MULTIPLE), "pe_ttm" to Metric("P/E, last 12 months", Kind.MULTIPLE),
        "peg" to Metric("PEG", Kind.MULTIPLE), "ev_ebitda" to Metric("EV / EBITDA", Kind.MULTIPLE),
        "ev_sales" to Metric("EV / sales", Kind.RATIO), "ps_ttm" to Metric("Price / sales", Kind.RATIO),
        "pb" to Metric("Price / book", Kind.RATIO), "p_fcf" to Metric("Price / free cash flow", Kind.MULTIPLE),
        "rev_growth_yoy" to Metric("Revenue, year on year", Kind.SIGNED), "eps_growth_yoy" to Metric("EPS, year on year", Kind.SIGNED),
        "rev_growth_fwd" to Metric("Revenue, next year", Kind.SIGNED), "eps_growth_fwd" to Metric("EPS, next year", Kind.SIGNED),
        "rev_cagr_3y" to Metric("Revenue per year, 3 years", Kind.SIGNED), "ebitda_growth_yoy" to Metric("EBITDA, year on year", Kind.SIGNED),
        "gross_margin" to Metric("Gross margin", Kind.PERCENT), "ebitda_margin" to Metric("EBITDA margin", Kind.PERCENT),
        "op_margin" to Metric("Operating margin", Kind.PERCENT), "net_margin" to Metric("Net margin", Kind.PERCENT),
        "roe" to Metric("Return on equity", Kind.PERCENT), "roa" to Metric("Return on assets", Kind.PERCENT),
        "fcf_margin" to Metric("Free cash flow margin", Kind.PERCENT),
        "ret_1m" to Metric("1 month vs index", Kind.SIGNED), "ret_3m" to Metric("3 months vs index", Kind.SIGNED),
        "ret_6m" to Metric("6 months vs index", Kind.SIGNED), "ret_9m" to Metric("9 months vs index", Kind.SIGNED),
        "ret_12m" to Metric("12 months vs index", Kind.SIGNED), "ret_12m_ex1m" to Metric("12 months, skipping last", Kind.SIGNED),
        "px_vs_sma50" to Metric("Price vs 50-day average", Kind.SIGNED), "px_vs_sma200" to Metric("Price vs 200-day average", Kind.SIGNED),
        "eps_up_down_30d" to Metric("Net upgrades per analyst, 30 days", Kind.NUMBER), "eps_chg_fy1_90d" to Metric("This year's EPS, 90 days", Kind.SIGNED),
        "eps_chg_fy2_90d" to Metric("Next year's EPS, 90 days", Kind.SIGNED), "eps_chg_q1_30d" to Metric("This quarter's EPS, 30 days", Kind.SIGNED),
        "rev_chg_fy1" to Metric("Revenue growth, next vs this year", Kind.SIGNED),
        "expense_ratio" to Metric("Expense ratio", Kind.PERCENT), "div_yield" to Metric("Dividend yield", Kind.PERCENT),
        "beta_3y" to Metric("Beta, 3 years", Kind.NUMBER), "holdings_score" to Metric("Average score of holdings", Kind.NUMBER),
        "vol_1y" to Metric("Volatility, 1 year", Kind.PERCENT), "max_dd_1y" to Metric("Largest fall, 1 year", Kind.PERCENT),
        "beta_1y" to Metric("Beta, 1 year", Kind.NUMBER))
}
