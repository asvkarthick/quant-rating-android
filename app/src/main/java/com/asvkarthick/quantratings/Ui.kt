package com.asvkarthick.quantratings

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@Suppress("UNCHECKED_CAST")
fun <T : View> View.byId(id: Int): T {
    val v: View? = findViewById(id)
    return requireNotNull(v) { "view not found" } as T
}

val Activity.app: QuantApp get() = application as QuantApp

/** Android 15+ draws apps behind the status and navigation bars; keep the content clear of them. */
@Suppress("DEPRECATION")     // these four values work on every version from Android 8 up
fun View.padForSystemBars() = setOnApplyWindowInsetsListener { v, i ->
    v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
    i
}

fun TextView.showPill(label: String) {
    text = label
    backgroundTintList = ColorStateList.valueOf(Color.parseColor(when (label) {
        "Strong Buy", "BUY" -> "#0B6E4F"
        "Buy" -> "#2F7A57"
        "Hold", "REVIEW" -> "#8A6100"
        "Sell" -> "#B04A12"
        "Strong Sell", "SELL" -> "#B3261E"
        else -> "#66717C"
    }))
}

fun Activity.gradeColor(grade: String) = getColor(when (grade.take(1)) {
    "A", "B" -> R.color.good
    "C" -> R.color.mid
    "D", "F" -> R.color.bad
    else -> R.color.muted
})

/** "Val C  Gro D+ ..." with coloured grades. */
fun Activity.gradeLine(item: Item): CharSequence {
    val s = SpannableStringBuilder()
    for ((key, label) in if (item.etf) Factors.etf else Factors.stock) {
        val g = item.grades[key] ?: "NA"
        if (g == "NA" && item.etf) continue                  // ETFs often lack a few factors
        if (s.isNotEmpty()) s.append("  ")
        s.append(label.second).append("\u00A0")
        val from = s.length
        s.append(g)
        s.setSpan(ForegroundColorSpan(gradeColor(g)), from, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return s
}

object Dates {
    private fun parse(iso: String): Date? = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso)
    } catch (e: Exception) { null }

    fun day(iso: String): String = parse(iso)?.let {
        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(it)
    } ?: iso
    fun ageDays(iso: String): Long = parse(iso)?.let { TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - it.time) } ?: 0
    fun time(d: Date): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(d)
}
