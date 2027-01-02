package com.quickcardboard.letterlaunch

import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Where the results sit: the best at 12 o'clock and largest, then alternating right and left down the
 * sides, each smaller than the last. At the bottom are [MORE], for choosing any other
 * app, and [CANCEL]. They leave a gap for letters that end in a downstroke.
 *
 * The ring goes around the ink, whose middle is at [inkY]. At a [size] of 1 it is as large as the pad
 * allows; beyond that it may leave the pad, but not [stage]. [icons] scales the icons, and [count] is
 * how many there are to fit in.
 */
class Ring(
    width: Int, height: Int, density: Float, inkY: Float = height / 2f, size: Float = 1f, icons: Float = 1f,
    count: Int = COUNT, stage: RectF = RectF(0f, 0f, width.toFloat(), height.toFloat()),
) {
    private val room = min(width, height) / 2f
    /** Icons shrink along with a small widget. */
    private val scale = density * (room / (200 * density)).coerceIn(0.4f, 1f) * icons
    private val beside = (SIZES[0] / 2 + 8) * scale
    private val above = beside + NAME * density
    private val below = (BUTTON / 2 + 8) * scale
    val radius = (minOf(room - beside, (height - above - below) / 2, 160 * density) * size)
        .coerceAtMost(min(stage.width() / 2 - beside, (stage.height() - above - below) / 2))
    val cx = (width / 2f).coerceIn(stage.left + radius + beside, max(stage.left + radius + beside, stage.right - radius - beside))
    val cy = inkY.coerceIn(stage.top + radius + above, max(stage.top + radius + above, stage.bottom - radius - below))
    /** Middle of the chosen app's name, over the top icon. */
    val nameY = cy - radius - above + NAME * density / 2

    private val angles: FloatArray
    private val sizes: FloatArray

    init {
        if (count <= COUNT) {
            angles = ANGLES
            sizes = SIZES
        } else {
            // More than usual sit closer together, and shrink if they still don't fit.
            val n = min(count, MAX)
            val side = n / 2
            val step = FloatArray(side + 1) { SIZES[0] - (SIZES[0] - LEAST) * (it / side.toFloat()).pow(0.7f) }
            val way = FloatArray(side + 1)
            for (j in 1..side) way[j] = way[j - 1] + (step[j - 1] + step[j]) / 2 + GAP
            val arc = radius * (LAST * PI / 180).toFloat() * 0.97f / scale
            val fit = min(1f, arc / way[side])
            angles = FloatArray(n) { (if (it % 2 == 1) 1 else -1) * LAST * way[(it + 1) / 2] / way[side] }
            sizes = FloatArray(n) { step[(it + 1) / 2] * fit }
        }
    }

    private fun angle(i: Int) = when (i) { MORE -> -164f; CANCEL -> 164f; else -> angles[i] }
    fun size(i: Int) = (if (i >= MAX) BUTTON else sizes[i]) * scale
    fun x(i: Int) = cx + radius * sin(angle(i) * PI / 180).toFloat()
    fun y(i: Int) = cy - radius * cos(angle(i) * PI / 180).toFloat()

    /** Which of [count] results lies in the direction of this point, or null if that place is empty. */
    fun towards(x: Float, y: Float, count: Int): Int? {
        val angle = atan2(x - cx, cy - y) * 180 / PI.toFloat()
        if (abs(angle) > 180 - BOTTOM) return if (angle > 0) CANCEL else MORE
        val i = (0 until min(count, angles.size)).minByOrNull { abs(angles[it] - angle) } ?: return null
        return i.takeIf { abs(angles[i] - angle) < WEDGE }
    }

    /**
     * The result under this point. The whole wedge out to the edge counts, not just the icon. At the
     * bottom it is only the circle and what's below, as large letters end near it.
     */
    fun at(x: Float, y: Float, count: Int): Int? = towards(x, y, count)?.takeIf {
        if (it >= MAX) abs(x - x(it)) < 0.9f * size(it) && y > y(it) - 0.8f * size(it)
        else hypot(x - cx, y - cy) > radius - 0.65f * size(it)
    }

    companion object {
        /** For up to [COUNT] apps. */
        private val ANGLES = floatArrayOf(0f, 45f, -45f, 84f, -84f, 118f, -118f)
        private val SIZES = floatArrayOf(76f, 64f, 58f, 52f, 47f, 43f, 40f)
        private const val BUTTON = 40f
        /** The smallest icon and the space between icons, when there are more. */
        private const val LEAST = 42f
        private const val GAP = 4f
        /** Where the lowest apps sit. */
        private const val LAST = 118f
        /** Half the widest space between two neighbours, so that wedges meet. */
        private const val WEDGE = 23f
        private const val BOTTOM = 39f
        private const val NAME = 44f
        /** How many apps it has unless set otherwise. */
        const val COUNT = 7
        const val MAX = 15
        /** The place that offers every app. */
        const val MORE = MAX
        /** The place that opens nothing. */
        const val CANCEL = MAX + 1
    }
}
