package com.quickcardboard.letterlaunch

import kotlin.math.hypot
import kotlin.math.max

/**
 * Tells sliding out to a result apart from drawing. A slide can carry straight on from a letter's last
 * stroke, so there are two guesses at how many points belong to the drawing: up to the last [bend], or
 * up to where the finger got clear of the ink, at [exit].
 */
class Reach(val bend: Int, val exit: Int) {
    companion object {
        /**
         * The slide in progress, or null. The finger must be heading straight out from the centre
         * ([cx], [cy]), have the rest of the ink at least [margin] behind it in that direction, and
         * have drawn something before setting off.
         */
        fun outward(s: Stroke, cx: Float, cy: Float, margin: Float): Reach? {
            val last = s.size / 2 - 1
            val x = s[2 * last]; val y = s[2 * last + 1]
            fun step(i: Int) = hypot(s[2 * i + 2] - s[2 * i], s[2 * i + 3] - s[2 * i + 1])
            fun away(i: Int) = hypot(x - s[2 * i], y - s[2 * i + 1])

            var bend = last
            var path = 0f
            for (i in last - 1 downTo 0) {
                path += step(i)
                // The first few pixels are too jittery to judge.
                if (path > margin / 2 && away(i) < STRAIGHT * path) break
                bend = i
            }
            var before = 0f
            for (i in 0 until bend) before += step(i)
            if (before < 1.5f * margin) return null // Still on the first line of the drawing.

            val out = hypot(x - cx, y - cy)
            if (out <= hypot(s[2 * bend] - cx, s[2 * bend + 1] - cy)) return null
            fun along(i: Int) = ((s[2 * i] - cx) * (x - cx) + (s[2 * i + 1] - cy) * (y - cy)) / out
            var ink = -Float.MAX_VALUE
            for (i in 0..bend) ink = max(ink, along(i))
            if (out <= ink + margin) return null
            return Reach(bend + 1, (bend..last).first { along(it) > ink || it == last } + 1)
        }

        /** Whether the last point is farther out than the ink up to point [until], in its own direction. */
        fun beyond(s: Stroke, until: Int, cx: Float, cy: Float, margin: Float): Boolean {
            val x = s[s.size - 2] - cx
            val y = s.last() - cy
            val out = hypot(x, y)
            return (0..until).all { ((s[2 * it] - cx) * x + (s[2 * it + 1] - cy) * y) / out + margin < out }
        }

        private const val STRAIGHT = 0.96f
    }
}
