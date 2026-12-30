package com.asvkarthick.quantratings

import android.content.Context
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.roundToInt

/** Base of the drawn charts. Sliding a finger sideways selects a point; up and down still scrolls the page. */
abstract class ScrubView(context: Context) : View(context) {
    /** Called with a point number while sliding, and with -1 when the finger is lifted. */
    var onSelect: (Int) -> Unit = {}
    protected var selected = -1
    protected abstract val pointCount: Int
    protected var plotLeft = 0f
    protected var plotRight = 1f

    protected fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    protected fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    protected fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

    private var downX = 0f
    private var downY = 0f
    private var sliding = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; sliding = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (!sliding && dx > slop && dx > abs(event.y - downY)) {
                    sliding = true                           // sideways: keep the page from scrolling
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (sliding) select(indexAt(event.x))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { sliding = false; select(-1) }
        }
        return true
    }

    private fun indexAt(px: Float): Int {
        val n = pointCount
        if (n == 0) return -1
        return ((px - plotLeft) / (plotRight - plotLeft) * (n - 1)).roundToInt().coerceIn(0, n - 1)
    }

    private fun select(i: Int) {
        if (i == selected) return
        selected = i
        invalidate()
        onSelect(i)
    }
}
