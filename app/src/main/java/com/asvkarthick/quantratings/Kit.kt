package com.asvkarthick.quantratings

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import kotlin.math.roundToInt

/** Building blocks shared by the cards of the stock screen. */
class Kit(val activity: Activity) {
    fun dp(v: Int) = (v * activity.resources.displayMetrics.density).roundToInt()
    fun color(id: Int) = activity.getColor(id)
    fun fill() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)

    fun text(s: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        text = s
        textSize = size
        setTextColor(color(color))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    fun card(title: String? = null) = column().apply {
        setBackgroundResource(R.drawable.card)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        if (title != null) addView(heading(title))
    }

    fun heading(s: String) = text(s, 18f, R.color.ink, bold = true).apply { setPadding(0, 0, 0, dp(4)) }

    /** Label on the left, value on the right. A long value wraps inside its own half. */
    fun pair(parent: LinearLayout, label: String, value: CharSequence, big: Boolean = false, valueColor: Int? = null) {
        val row = LinearLayout(activity).apply { setPadding(0, dp(4), 0, dp(4)) }
        val size = if (big) 17f else 14f
        row.addView(text(label, size, if (big) R.color.ink else R.color.muted, big), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(text(value, size, R.color.ink, big).apply {
            if (valueColor != null) setTextColor(valueColor)
            setPadding(dp(8), 0, 0, 0)
            setGravity(Gravity.END)
        }, if (value.length > 14) LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.3f) else LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        parent.addView(row, fill())
    }

    fun pill(rating: String, size: Float = 12f) = text("", size, R.color.ink, bold = true).apply {
        setBackgroundResource(R.drawable.pill)
        showPill(rating)
        setTextColor(Color.WHITE)
        setPadding(dp(8), dp(3), dp(8), dp(3))
    }

    /** Two lines in one table cell. */
    fun stack(top: View, bottom: View, side: Int) = column().apply {
        for (v in listOf(top, bottom)) addView(v, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = side })
    }

    /** Coloured grade box, red (F) to green (A+) like the website. A changed grade gets an outline. */
    fun chip(grade: String, size: Float, changed: Boolean = false) = text(grade, size, R.color.ink, bold = true).apply {
        setTextColor(Color.WHITE)
        setGravity(Gravity.CENTER)
        minWidth = dp((size * 2.5f).roundToInt())
        setPadding(dp(6), dp(3), dp(6), dp(3))
        background = GradientDrawable().apply {
            setColor(gradeFill(grade))
            setCornerRadius(dp(5).toFloat())
            if (changed) setStroke(dp(2), color(R.color.mark))
        }
    }

    private fun gradeFill(grade: String): Int {
        val i = listOf("F", "D-", "D", "D+", "C-", "C", "C+", "B-", "B", "B+", "A-", "A", "A+").indexOf(grade)
        // hsl(hue, 55%, 40%) on the website is hsv(hue, 0.71, 0.62)
        return if (i < 0) Color.parseColor("#7B8794") else Color.HSVToColor(floatArrayOf(i / 12f * 130f, 0.71f, 0.62f))
    }

    /** A table that scrolls sideways when it is wider than the card. The first column is left-aligned. */
    fun table(headers: List<String>, rows: List<List<View>>, gap: Int = 10): View {
        val table = TableLayout(activity)
        table.setColumnStretchable(0, true)                  // spare width goes after the first column
        fun add(cells: List<View>, header: Boolean) {
            val row = TableRow(activity).apply { setGravity(Gravity.CENTER_VERTICAL); setPadding(0, dp(if (header) 2 else 5), 0, dp(5)) }
            for ((i, c) in cells.withIndex()) row.addView(c, TableRow.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginEnd = if (i == cells.size - 1) 0 else dp(gap)
                gravity = Gravity.CENTER_VERTICAL or if (i == 0) Gravity.START else Gravity.END
            })
            table.addView(row)
            table.addView(View(activity).apply { setBackgroundColor(color(R.color.line)) }, TableLayout.LayoutParams(MATCH_PARENT, 1))
        }
        add(headers.map { text(it, 12f, R.color.muted, bold = true) }, true)
        for (r in rows) add(r, false)
        return HorizontalScrollView(activity).apply {
            isScrollbarFadingEnabled = false                 // shows that there is more to the right
            setPadding(0, 0, 0, dp(6))
            isFillViewport = true                            // use the full card width when it does fit
            addView(table, ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
    }
}

/** A row of buttons where one is selected, such as 1D 5D 1M. */
class Choices<T>(private val kit: Kit, private val items: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    private val buttons = items.map { item ->
        kit.text(label(item), 13f, R.color.ink, bold = true).apply {
            setGravity(Gravity.CENTER)
            setOnClickListener { onPick(item) }
        }
    }
    val view = LinearLayout(kit.activity).apply {
        for (b in buttons) addView(b, LinearLayout.LayoutParams(0, kit.dp(48), 1f))
    }

    fun select(item: T, enabled: (T) -> Boolean = { true }) {
        for ((i, b) in buttons.withIndex()) {
            val on = items[i] == item
            b.isEnabled = enabled(items[i])
            b.alpha = if (b.isEnabled) 1f else 0.35f
            b.isSelected = on
            b.setTextColor(kit.color(if (on) R.color.on_accent else R.color.ink))
            if (on) b.setBackgroundResource(R.drawable.range_on) else b.background = null
        }
    }
}
