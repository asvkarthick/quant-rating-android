package com.asvkarthick.quantratings

import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Helpers for "2026-12-29" dates, written the way the website writes them. */
object Iso {
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val DAYS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    fun monthDay(d: String) = MONTHS[d.substring(5, 7).toInt() - 1] + " " + d.substring(8, 10).toInt()
    fun day(d: String) = monthDay(d) + ", " + d.take(4)
    fun shortDay(d: String) = monthDay(d) + " '" + d.substring(2, 4)
    fun month(d: String) = MONTHS[d.substring(5, 7).toInt() - 1] + " " + d.take(4)
    fun weekday(d: String) = DAYS[calendar(d).get(Calendar.DAY_OF_WEEK) - 1]

    fun calendar(iso: String) = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
        clear()
        set(iso.take(4).toInt(), iso.substring(5, 7).toInt() - 1, iso.substring(8, 10).toInt())
    }
    fun text(c: Calendar) = String.format(Locale.US, "%04d-%02d-%02d",
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DATE))
    fun addDays(d: String, n: Int) = text(calendar(d).apply { add(Calendar.DATE, n) })
    fun daysBetween(from: String, to: String) =
        TimeUnit.MILLISECONDS.toDays(calendar(to).timeInMillis - calendar(from).timeInMillis).toInt()

    /** Today's date on this phone. */
    fun today(): String = text(Calendar.getInstance().apply { time = Date() })
}
