package com.quickcardboard.letterlaunch

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the results sit: the best at 12 o'clock and largest, then alternating right and left down the
 * sides, each smaller than the last. The bottom stays open for the app's name.
 *
 * The ring goes around the ink, whose middle is at [inkY], as far as it can without leaving the pad.
 */
class Ring(width: Int, height: Int, density: Float, inkY: Float = height / 2f) {
    val cx = width / 2f
    private val room = min(width, height) / 2f
    /** Icons shrink along with a small widget. */
    private val scale = density * (room / (200 * density)).coerceIn(0.4f, 1f)
    val radius = min(room - (SIZES[0] / 2 + 8) * scale, 160 * density)
    val cy = inkY.coerceIn(height / 2f - spare(height), height / 2f + spare(height))

    private fun spare(height: Int) = (height / 2f - radius - (SIZES[0] / 2 + 8) * scale).coerceAtLeast(0f)
    fun size(i: Int) = SIZES[i] * scale
    fun x(i: Int) = cx + radius * sin(ANGLES[i] * PI / 180).toFloat()
    fun y(i: Int) = cy - radius * cos(ANGLES[i] * PI / 180).toFloat()

    /** Which of [count] results lies in the direction of this point, or null for the open bottom. */
    fun towards(x: Float, y: Float, count: Int): Int? {
        val angle = atan2(x - cx, cy - y) * 180 / PI.toFloat()
        val i = (0 until min(count, ANGLES.size)).minByOrNull { abs(ANGLES[it] - angle) } ?: return null
        return i.takeIf { abs(ANGLES[i] - angle) < WEDGE }
    }

    /** The result under this point. The whole wedge out to the edge counts, not just the icon. */
    fun at(x: Float, y: Float, count: Int): Int? = towards(x, y, count)
        ?.takeIf { hypot(x - cx, y - cy) > radius - 0.65f * size(it) }

    companion object {
        private val ANGLES = floatArrayOf(0f, 45f, -45f, 84f, -84f, 118f, -118f)
        private val SIZES = floatArrayOf(76f, 64f, 58f, 52f, 47f, 43f, 40f)
        /** Half the widest space between two neighbours, so that wedges meet. */
        private const val WEDGE = 23f
        val COUNT = ANGLES.size
    }
}
