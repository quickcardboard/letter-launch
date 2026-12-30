package com.quickcardboard.letterlaunch

import kotlin.math.max
import kotlin.math.min

/** Tells sliding up to the results apart from drawing. */
object Reach {
    /**
     * When the finger is on its way up and has left the rest of the ink [margin] below it, the number
     * of points that belong to the drawing; the remainder is the way to the list. Otherwise null.
     * Small dips of up to [wobble] on the way are fine.
     */
    fun drawingEnd(s: Stroke, margin: Float, wobble: Float): Int? {
        val last = s.size / 2 - 1
        // Walk back to where the rise began: the lowest point with nothing higher just before it.
        var start = last
        var i = last
        while (i >= 0 && s[2 * i + 1] > s[2 * start + 1] - wobble) {
            if (s[2 * i + 1] > s[2 * start + 1]) start = i
            i--
        }
        if (i < 0) return null // Nothing but a rise: the first stroke of an N or M.
        var top = Float.MAX_VALUE
        for (p in 0..i) top = min(top, s[2 * p + 1])
        if (s[2 * last + 1] > top - margin) return null
        val leaves = (start..last).first { s[2 * it + 1] < top }
        return max(2, leaves)
    }
}
