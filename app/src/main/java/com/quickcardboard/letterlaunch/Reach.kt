package com.quickcardboard.letterlaunch

import kotlin.math.hypot
import kotlin.math.max

/** Tells reaching out for a result apart from drawing. */
object Reach {
    /**
     * Whether the finger is on its way out from the centre ([cx], [cy]) and has left the rest of the
     * ink at least [margin] behind in that direction. Small dips of up to [wobble] are fine.
     */
    fun outward(s: Stroke, cx: Float, cy: Float, margin: Float, wobble: Float): Boolean {
        val last = s.size / 2 - 1
        fun distance(i: Int) = hypot(s[2 * i] - cx, s[2 * i + 1] - cy)
        // Walk back to where the way out began: the closest point with nothing further just before it.
        var start = last
        var i = last
        while (i >= 0 && distance(i) < distance(start) + wobble) {
            if (distance(i) < distance(start)) start = i
            i--
        }
        if (i < 0) return false // Nothing drawn yet but this one line.
        val out = distance(last)
        if (out <= 0f) return false
        val ux = (s[2 * last] - cx) / out
        val uy = (s[2 * last + 1] - cy) / out
        var ink = -Float.MAX_VALUE
        for (p in 0..start) ink = max(ink, (s[2 * p] - cx) * ux + (s[2 * p + 1] - cy) * uy)
        return out > ink + margin
    }
}
