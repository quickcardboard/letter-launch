package com.quickcardboard.letterlaunch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the results sit: the best at 12 o'clock and largest, then alternating right and left down the
 * sides, each smaller than the last. At the bottom are [MORE], for choosing any other
 * app, and [CANCEL]. They leave a gap for letters that end in a downstroke.
 *
 * The ring goes around the ink, whose middle is at [inkY], as far as it can without leaving the pad.
 * [size] scales it, 1 being normal.
 */
class Ring(width: Int, height: Int, density: Float, inkY: Float = height / 2f, size: Float = 1f) {
    val cx = width / 2f
    private val room = min(width, height) / 2f
    /** Icons shrink along with a small widget. */
    private val scale = density * (room / (200 * density)).coerceIn(0.4f, 1f) * size
    private val above = (SIZES[0] / 2 + 8) * scale + NAME * density
    private val below = (SIZES[MORE] / 2 + 8) * scale
    val radius = minOf(room - (SIZES[0] / 2 + 8) * scale, (height - above - below) / 2, 160 * density * size)
    val cy = inkY.coerceIn(radius + above, max(radius + above, height - radius - below))
    /** Middle of the chosen app's name, over the top icon. */
    val nameY = cy - radius - above + NAME * density / 2
    fun size(i: Int) = SIZES[i] * scale
    fun x(i: Int) = cx + radius * sin(ANGLES[i] * PI / 180).toFloat()
    fun y(i: Int) = cy - radius * cos(ANGLES[i] * PI / 180).toFloat()

    /** Which of [count] results lies in the direction of this point, or null if that place is empty. */
    fun towards(x: Float, y: Float, count: Int): Int? {
        val angle = atan2(x - cx, cy - y) * 180 / PI.toFloat()
        if (abs(angle) > 180 - BOTTOM) return if (angle > 0) CANCEL else MORE
        val i = (0 until min(count, COUNT)).minByOrNull { abs(ANGLES[it] - angle) } ?: return null
        return i.takeIf { abs(ANGLES[i] - angle) < WEDGE }
    }

    /**
     * The result under this point. The whole wedge out to the edge counts, not just the icon. At the
     * bottom it is only the circle and what's below, as large letters end near it.
     */
    fun at(x: Float, y: Float, count: Int): Int? = towards(x, y, count)?.takeIf {
        if (it >= COUNT) abs(x - x(it)) < 0.9f * size(it) && y > y(it) - 0.8f * size(it)
        else hypot(x - cx, y - cy) > radius - 0.65f * size(it)
    }

    companion object {
        private val ANGLES = floatArrayOf(0f, 45f, -45f, 84f, -84f, 118f, -118f, -164f, 164f)
        private val SIZES = floatArrayOf(76f, 64f, 58f, 52f, 47f, 43f, 40f, 40f, 40f)
        /** Half the widest space between two neighbours, so that wedges meet. */
        private const val WEDGE = 23f
        private const val BOTTOM = 39f
        private const val NAME = 44f
        const val COUNT = 7
        /** The place that offers every app. */
        const val MORE = COUNT
        /** The place that opens nothing. */
        const val CANCEL = COUNT + 1
    }
}
