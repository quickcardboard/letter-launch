package com.quickcardboard.letterlaunch

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The line that follows the finger: smoothly curved, soft at the edges, and fading away from its oldest
 * end. It is only for show; recognition works from the points themselves.
 */
class InkTrail(private val density: Float) {
    /** x, y and time of each point. The time is kept apart, as it needs more digits than a float has. */
    private class Line {
        var xy = FloatArray(256)
        var at = LongArray(128)
        var size = 0
        /** When it was cleared; what is left then goes quickly. */
        var cleared = 0L

        fun add(x: Float, y: Float, time: Long) {
            if (size == at.size) {
                xy = xy.copyOf(xy.size * 2)
                at = at.copyOf(at.size * 2)
            }
            xy[2 * size] = x
            xy[2 * size + 1] = y
            at[size++] = time
        }
    }

    /** The colour and shape of the line, for what is drawn from now on. */
    var ink = Color.WHITE
    var look = Look()

    private val lines = ArrayList<Line>()
    private val paint = Paint()

    // A smooth version of the line, as x, y and strength.
    private var curve = FloatArray(3 * 512)
    private var count = 0
    private var vertices = FloatArray(0)
    private var colors = IntArray(0)
    private var corners = ShortArray(0)

    fun begin(x: Float, y: Float, time: Long) {
        lines += Line().apply { add(x, y, time) }
    }

    fun add(x: Float, y: Float, time: Long) {
        val line = lines.lastOrNull() ?: return
        val n = line.size
        // Points on top of each other have no direction.
        if (hypot(x - line.xy[2 * n - 2], y - line.xy[2 * n - 1]) >= 1.5f * density) line.add(x, y, time)
    }

    fun clear() {
        val now = SystemClock.uptimeMillis()
        for (l in lines) if (l.cleared == 0L) l.cleared = now
        if (!ValueAnimator.areAnimatorsEnabled()) lines.clear()
    }

    /** Draws one frame. True while there is something left to fade. */
    fun draw(canvas: Canvas): Boolean {
        val now = SystemClock.uptimeMillis()
        val still = !ValueAnimator.areAnimatorsEnabled()
        lines.removeAll { it.cleared != 0L && now - it.cleared >= CLEAR_MS }
        var visible = false
        for (line in lines) {
            val left = if (line.cleared == 0L) 1f else 1 - (now - line.cleared) / CLEAR_MS
            smooth(line) { time ->
                if (still) left else {
                    val t = (1 - (now - time - STAY_MS * look.fade / 100) / (FADE_MS * look.fade / 100)).coerceIn(0f, 1f)
                    left * t * t * (3 - 2 * t)
                }
            }
            if (count < 2) continue
            visible = true
            val wide = density * look.thickness / 100
            // A faint shadow keeps the line readable on any wallpaper without outlining it.
            ribbon(canvas, 1.5f * wide, 6f * density, if (Color.luminance(ink) > 0.3f) Color.BLACK else Color.WHITE, 0.2f)
            if (look.glow > 0) {
                ribbon(canvas, 1.5f * wide, 22f * density, ink, 0.22f * look.glow / 100)
                ribbon(canvas, 1.5f * wide, 9f * density, ink, 0.4f * look.glow / 100)
            }
            ribbon(canvas, 1.3f * wide, 1.5f * density, ink, 0.95f)
        }
        return visible && !still
    }

    /** Fills [curve] with the part of [line] that can still be seen, rounding it off between points. */
    private fun smooth(line: Line, strength: (Long) -> Float) {
        count = 0
        val n = line.size
        if (n < 2) return
        fun x(i: Int) = line.xy[2 * i]
        fun y(i: Int) = line.xy[2 * i + 1]
        var first = 0
        while (first < n && strength(line.at[first]) <= 0f) first++
        if (first == n) return
        // From the middle of one piece to the middle of the next, bending towards the point between them.
        for (i in max(0, first - 1) until n) {
            val a = max(0, i - 1)
            val b = minOf(n - 1, i + 1)
            val x0 = if (i == 0) x(0) else (x(a) + x(i)) / 2
            val y0 = if (i == 0) y(0) else (y(a) + y(i)) / 2
            val x2 = if (i == n - 1) x(i) else (x(i) + x(b)) / 2
            val y2 = if (i == n - 1) y(i) else (y(i) + y(b)) / 2
            val from = strength(line.at[a])
            val to = strength(line.at[i])
            val steps = (hypot(x2 - x0, y2 - y0) / (2.5f * density)).toInt().coerceIn(1, 24)
            for (k in (if (count == 0) 0 else 1)..steps) {
                val t = k / steps.toFloat()
                val u = 1 - t
                point(u * u * x0 + 2 * u * t * x(i) + t * t * x2, u * u * y0 + 2 * u * t * y(i) + t * t * y2, from + (to - from) * t)
            }
        }
        // Ease corners and the jitter of the finger.
        repeat(4) {
            for (axis in 0..1) {
                var before = curve[axis]
                for (i in 1 until count - 1) {
                    val here = curve[3 * i + axis]
                    curve[3 * i + axis] = (before + 2 * here + curve[3 * i + 3 + axis]) / 4
                    before = here
                }
            }
        }
    }

    private fun point(x: Float, y: Float, strength: Float) {
        if (count > 0 && hypot(x - curve[3 * count - 3], y - curve[3 * count - 2]) < 0.2f) return
        if (3 * count + 3 > curve.size) curve = curve.copyOf(curve.size * 2)
        curve[3 * count] = x
        curve[3 * count + 1] = y
        curve[3 * count + 2] = strength
        count++
    }

    /**
     * The curve as a band that is solid up to [half] from the middle and then fades out over [soft].
     * Each corner has its own strength, so there are no steps along the fade.
     */
    private fun ribbon(canvas: Canvas, half: Float, soft: Float, color: Int, alpha: Float) {
        val rounding = CAP // Extra rows that round off the end under the finger.
        val rows = minOf(count, 8000) + rounding
        val skip = count - (rows - rounding)
        if (vertices.size < rows * 8) {
            vertices = FloatArray(rows * 12)
            colors = IntArray(vertices.size) // Android wants as many as there are numbers in vertices.
            corners = ShortArray(rows * 12 / 8 * 18 + 18)
        }
        var dx = 0f
        var dy = 0f
        for (r in 0 until rows) {
            val i = minOf(r + skip, count - 1)
            val cap = (r - (rows - rounding) + 1).coerceAtLeast(0) / rounding.toFloat()
            if (cap == 0f) {
                val a = max(skip, i - 1)
                val b = minOf(count - 1, i + 1)
                val x = curve[3 * b] - curve[3 * a]
                val y = curve[3 * b + 1] - curve[3 * a + 1]
                val long = hypot(x, y)
                if (long > 0.01f) { dx = x / long; dy = y / long }
            }
            val round = sqrt(1 - cap * cap)
            val strength = curve[3 * i + 2]
            // Thins out a little as it goes.
            val inner = half * (0.55f + 0.45f * strength) * round
            val outer = inner + soft * round
            val x = curve[3 * i] + dx * cap * (half + soft)
            val y = curve[3 * i + 1] + dy * cap * (half + soft)
            val solid = (255 * alpha * strength * round).toInt() shl 24 or (color and 0xFFFFFF)
            val clear = color and 0xFFFFFF
            for (c in 0 until 4) {
                val side = when (c) { 0 -> -outer; 1 -> -inner; 2 -> inner; else -> outer }
                vertices[8 * r + 2 * c] = x - dy * side
                vertices[8 * r + 2 * c + 1] = y + dx * side
                colors[4 * r + c] = if (c == 0 || c == 3) clear else solid
            }
        }
        var n = 0
        for (r in 0 until rows - 1) for (c in 0 until 3) {
            val p = 4 * r + c
            for (corner in intArrayOf(p, p + 1, p + 4, p + 1, p + 5, p + 4)) corners[n++] = corner.toShort()
        }
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, rows * 8, vertices, 0, null, 0, colors, 0, corners, 0, n, paint)
    }

    private companion object {
        /** How long ink stays as it is, and then takes to fade. */
        const val STAY_MS = 250L
        const val FADE_MS = 900f
        const val CLEAR_MS = 180f
        const val CAP = 6
    }
}
