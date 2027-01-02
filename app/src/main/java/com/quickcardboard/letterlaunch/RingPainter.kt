package com.quickcardboard.letterlaunch

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Draws the ring, easing everything to where it belongs: apps glide and resize when they change places,
 * new ones grow outwards into view and old ones fade away. Only the looks lag behind; what a finger
 * hits always goes by where things are heading.
 */
class RingPainter(private val context: Context) {
    private class Spot(var x: Float, var y: Float, var size: Float, val from: Long) {
        var alpha = 0f
        /** How much it stands out as the one that would open. */
        var glow = 0f
        var wanted = true
    }

    var look = Look()
    /** The edge of the app that would open. */
    var edge = Color.WHITE

    private val spots = LinkedHashMap<String, Spot>()
    private var last = 0L

    private var name = ""
    private var nameY = 0f
    private var nameWide = 0f
    private var nameAlpha = 0f
    private var textAlpha = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val picture = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sign = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 18 * context.resources.displayMetrics.scaledDensity
    }

    /** Draws one frame. True if there is more movement to come. */
    fun draw(canvas: Canvas, ring: Ring, results: List<SearchApp>, chosen: Int?, visible: Boolean): Boolean {
        if (!visible && spots.isEmpty()) return false
        val now = SystemClock.uptimeMillis()
        // After a break there is nothing to continue from.
        val passed = (now - last).coerceIn(0, 32)
        last = now
        val step = if (ValueAnimator.areAnimatorsEnabled() && look.motion > 0) 1 - exp(-passed / (EASE_MS * look.motion / 100)) else 1f
        var moving = false
        fun ease(from: Float, to: Float, near: Float): Float {
            val next = from + (to - from) * step
            if (abs(to - next) < near) return to
            moving = true
            return next
        }

        // The app that would open now stands out, and grows under the finger.
        val next = chosen ?: 0
        for (s in spots.values) s.wanted = false
        // The buttons follow the last app. However many there are, it takes equally long.
        val shown = results.size.coerceAtMost(Ring.MAX)
        fun turn(i: Int) = (if (i < Ring.MAX) i else shown + i - Ring.MAX) * minOf(1f, 9f / (shown + 2))
        if (visible) for (i in 0..Ring.CANCEL) {
            val key = if (i < Ring.MAX) results.getOrNull(i)?.component ?: continue else "$i"
            val s = spots.getOrPut(key) {
                Spot(ring.cx + (ring.x(i) - ring.cx) * 0.75f, ring.cy + (ring.y(i) - ring.cy) * 0.75f,
                    ring.size(i) * 0.5f, now + if (step < 1f) (turn(i) * STAGGER_MS * look.motion / 100).toLong() else 0)
            }
            s.wanted = true
            if (now < s.from) {
                moving = true
                continue
            }
            s.x = ease(s.x, ring.x(i), 0.5f)
            s.y = ease(s.y, ring.y(i), 0.5f)
            s.size = ease(s.size, ring.size(i) * if (i == chosen) 1.25f else 1f, 0.5f)
            s.alpha = ease(s.alpha, 1f, 0.01f)
            s.glow = ease(s.glow, if (i == next) 1f else 0f, 0.01f)
        }
        for (s in spots.values) if (!s.wanted) {
            s.alpha = ease(s.alpha, 0f, 0.02f)
            s.size *= 1 - 0.4f * step
        }
        spots.values.removeAll { !it.wanted && it.alpha == 0f }

        // The one standing out goes on top.
        for ((key, s) in spots.entries.sortedBy { it.value.glow }) drawSpot(canvas, key, s)

        val text = when {
            !visible -> name
            next == Ring.MORE -> context.getString(R.string.pick_title)
            next == Ring.CANCEL -> context.getString(android.R.string.cancel)
            else -> results.getOrNull(next)?.label ?: context.getString(R.string.no_match)
        }.let { TextUtils.ellipsize(it, label, ring.radius * 1.8f, TextUtils.TruncateAt.END).toString() }
        val wide = label.measureText(text) / 2 + context.dp(16)
        if (nameAlpha == 0f) {
            nameWide = wide
            nameY = ring.nameY
        }
        if (text != name) textAlpha = 0f
        name = text
        nameWide = ease(nameWide, wide, 0.5f)
        nameY = ease(nameY, ring.nameY, 0.5f)
        nameAlpha = ease(nameAlpha, if (visible) 1f else 0f, 0.02f)
        textAlpha = ease(textAlpha, 1f, 0.01f)
        if (!look.names) return moving
        val tall = context.dp(18).toFloat()
        paint.color = Color.argb((SHADE * nameAlpha).roundToInt(), 0, 0, 0)
        canvas.drawRoundRect(RectF(ring.cx - nameWide, nameY - tall, ring.cx + nameWide, nameY + tall), tall, tall, paint)
        label.color = Color.argb((255 * nameAlpha * textAlpha).roundToInt(), 255, 255, 255)
        canvas.drawText(name, ring.cx, nameY - (label.ascent() + label.descent()) / 2, label)
        return moving
    }

    private fun drawSpot(canvas: Canvas, key: String, s: Spot) {
        val half = s.size / 2
        val button = key == "${Ring.MORE}" || key == "${Ring.CANCEL}"
        // Only the chosen one has an edge, and the buttons are discs that turn from dark to white.
        val tone = (255 * s.glow).roundToInt()
        paint.color = if (button) Color.argb(((SHADE + (255 - SHADE) * s.glow) * s.alpha).roundToInt(), tone, tone, tone)
            else fade(edge, s.glow * s.alpha)
        canvas.drawCircle(s.x, s.y, half + context.dp(4) * (if (button) 0.5f else s.glow), paint)
        if (button) {
            sign.color = Color.argb((255 * s.alpha).roundToInt(), 255 - tone, 255 - tone, 255 - tone)
            if (key == "${Ring.MORE}") {
                for (d in -1..1) canvas.drawCircle(s.x + d * half * 0.5f, s.y, half * 0.14f, sign)
            } else {
                sign.strokeWidth = half * 0.2f
                val arm = half * 0.38f
                canvas.drawLine(s.x - arm, s.y - arm, s.x + arm, s.y + arm, sign)
                canvas.drawLine(s.x - arm, s.y + arm, s.x + arm, s.y - arm, sign)
            }
            return
        }
        val icon = Icons.ready(context, key) ?: return
        picture.alpha = (255 * s.alpha).roundToInt()
        canvas.drawBitmap(icon, null, RectF(s.x - half, s.y - half, s.x + half, s.y + half), picture)
    }

    private companion object {
        const val EASE_MS = 65f
        const val STAGGER_MS = 18L
        const val SHADE = 170
    }
}
