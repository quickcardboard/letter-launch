package com.quickcardboard.letterlaunch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * The clocks that are pictures of one minute, rather than text Android can keep up to date. Sizes don't
 * depend on the time, so nothing jumps from one minute to the next.
 */
class ClockArt(private val main: Int, private val accent: Int, private val use24: Boolean) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    /** [minute] counts from midnight. [date] goes below at [dateSize] pixels, if there is one. */
    fun draw(style: ClockStyle, width: Int, height: Int, minute: Int, date: String?, dateSize: Float): Bitmap {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val below = if (date == null) 0f else dateSize * 2
        if (date != null) {
            write(dateSize, LIGHT, main, Paint.Align.CENTER, 0.2f)
            canvas.drawText(date, width / 2f, height - dateSize * 0.6f, text)
        }
        // Each is drawn in its own units and made to fit.
        val (w, h) = when (style) {
            ClockStyle.LINE -> 340f to 130f
            ClockStyle.CIRCLE -> 200f to 200f
            ClockStyle.WORDS -> WORDS_WIDE to 144f
            else -> 300f to 176f
        }
        val scale = min(width / w, (height - below) / h)
        canvas.translate((width - w * scale) / 2, (height - below - h * scale) / 2)
        canvas.scale(scale, scale)
        when (style) {
            ClockStyle.LINE -> line(canvas, minute)
            ClockStyle.CIRCLE -> circle(canvas, minute)
            ClockStyle.WORDS -> words(canvas, minute)
            else -> horizon(canvas, minute)
        }
        return picture
    }

    private fun hour(minute: Int) = (minute / 60).let { if (use24) "%02d".format(it) else "${(it + 11) % 12 + 1}" }

    fun time(minute: Int) = "${hour(minute)}:%02d".format(minute % 60)

    private fun write(size: Float, face: Typeface, color: Int, align: Paint.Align, spacing: Float = 0f) = text.run {
        textSize = size
        typeface = face
        this.color = color
        textAlign = align
        letterSpacing = spacing
    }

    private fun stroke(wide: Float, color: Int) = line.run { strokeWidth = wide; this.color = color }

    // One line

    private class Pen(val path: Path) {
        private val measure = PathMeasure(path, false)
        private val at = FloatArray(2)
        private val way = FloatArray(2)
        /** x, y and direction at either end. */
        fun end(last: Boolean): FloatArray {
            measure.getPosTan(if (last) measure.length else 0f, at, way)
            return floatArrayOf(at[0], at[1], way[0], way[1])
        }
    }

    /** The digits are one stroke of a pen, which starts at a dot and is barely seen between them. */
    private fun line(canvas: Canvas, minute: Int) {
        val digits = hour(minute) + "%02d".format(minute % 60)
        val split = digits.length - 2
        var x = 0f
        val places = digits.mapIndexed { i, c ->
            if (i == split) x += GAP
            x.also { x += if (c == '1') 52f else 76f }
        }
        canvas.save()
        canvas.translate(170 - (x - 16) / 2, 15f)
        // A digit can be written from either end. Short ways between them keep clear of the digits.
        var ways = listOf(0f to emptyList<Pen>())
        for ((i, c) in digits.withIndex()) ways = WRITTEN.getValue(c).map { pen ->
            ways.map { (far, pens) ->
                val step = pens.lastOrNull()?.end(true)?.let { a ->
                    val b = pen.end(false)
                    hypot(places[i] + b[0] - places[i - 1] - a[0], b[1] - a[1])
                } ?: 0f
                far + step to pens + pen
            }.minBy { it.first }
        }
        val pens = ways.minBy { it.first }.second
        for ((i, pen) in pens.withIndex()) {
            canvas.save()
            canvas.translate(places[i], 0f)
            stroke(6.5f, main)
            canvas.drawPath(pen.path, line)
            if (i > 0) {
                val a = pens[i - 1].end(true).also { it[0] += places[i - 1] - places[i] }
                val b = pen.end(false)
                val reach = hypot(b[0] - a[0], b[1] - a[1]) * 0.4f
                stroke(1.8f, fade(main, 0.45f))
                canvas.drawPath(Path().apply {
                    moveTo(a[0], a[1])
                    cubicTo(a[0] + a[2] * reach, a[1] + a[3] * reach, b[0] - b[2] * reach, b[1] - b[3] * reach, b[0], b[1])
                }, line)
            } else {
                fill.color = accent
                pen.end(false).let { canvas.drawCircle(it[0], it[1], 8.5f, fill) }
            }
            canvas.restore()
        }
        canvas.restore()
    }

    // Circle

    /** The hour is the large dot and the minute the small one, around the time itself. */
    private fun circle(canvas: Canvas, minute: Int) {
        val r = 86f
        val hour = minute % 720 / 2f
        val min = minute % 60 * 6f
        stroke(1.4f, fade(main, 0.3f))
        canvas.drawCircle(100f, 100f, r, line)
        stroke(2.8f, main)
        canvas.drawArc(RectF(100 - r, 100 - r, 100 + r, 100 + r), hour - 90, (min - hour + 360) % 360, false, line)
        fun dot(angle: Float, size: Float, color: Int) {
            fill.color = color
            val a = angle * PI / 180
            canvas.drawCircle(100 + r * sin(a).toFloat(), 100 - r * cos(a).toFloat(), size, fill)
        }
        dot(min, 5f, main)
        dot(hour, 9f, accent)
        write(56f, LIGHT, main, Paint.Align.CENTER, -0.01f)
        canvas.drawText(time(minute), 100f, 100 + 0.355f * 56, text)
    }

    // Words

    private fun words(canvas: Canvas, minute: Int) {
        val (hour, past) = said(minute)
        write(88f, LIGHT, accent, Paint.Align.LEFT, -0.01f)
        canvas.drawText(hour, 4f, 72f, text)
        write(44f, LIGHT, main, Paint.Align.LEFT, -0.01f)
        canvas.drawText(past, 8f, 126f, text)
    }

    // Horizon

    /** The sun on its way through the day, above the line from six to six. */
    private fun horizon(canvas: Canvas, minute: Int) {
        val now = minute / 1440f
        fun x(t: Float) = 14 + 272 * t
        fun y(t: Float) = 56 + 40 * cos(t * 2 * PI).toFloat()
        fun curve(from: Float, to: Float) = Path().apply {
            moveTo(x(from), y(from))
            for (i in 1..60) (from + (to - from) * i / 60).let { lineTo(x(it), y(it)) }
        }
        stroke(1f, fade(main, 0.45f))
        canvas.drawLine(1f, 56f, 299f, 56f, line)
        stroke(2f, fade(main, 0.32f))
        canvas.drawPath(curve(now, 1f), line)
        stroke(3f, main)
        canvas.drawPath(curve(0f, now), line)
        val up = now > 0.25f && now < 0.75f
        fill.color = accent
        if (!up) {
            // Hollow, with nothing of the lines left inside.
            fill.blendMode = android.graphics.BlendMode.CLEAR
            canvas.drawCircle(x(now), y(now), 10f, fill)
            fill.blendMode = null
            stroke(2.6f, accent)
            canvas.drawCircle(x(now), y(now), 10f, line)
        } else canvas.drawCircle(x(now), y(now), 11.3f, fill)
        write(66f, LIGHT, main, Paint.Align.CENTER, 0.02f)
        canvas.drawText(time(minute), 150f, 169f, text)
    }

    companion object {
        private val LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL)
        private const val GAP = 22f
        /** As wide as the longest words, "twenty-seven". */
        private const val WORDS_WIDE = 272f

        private val NUMBERS = listOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
            "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
        private val TENS = listOf("twenty", "thirty", "forty", "fifty")

        /** The hour and the exact minute, in words and in the order of the digits. */
        fun said(minute: Int): Pair<String, String> {
            val m = minute % 60
            return NUMBERS[minute / 60 % 12] to when {
                m == 0 -> "o’clock"
                m < 10 -> "oh ${NUMBERS[m]}"
                m < 20 -> NUMBERS[m]
                m % 10 == 0 -> TENS[m / 10 - 2]
                else -> "${TENS[m / 10 - 2]}-${NUMBERS[m % 10]}"
            }
        }

        /** Digits as written with a pen, 60 wide and 100 high, each from either end. */
        private val WRITTEN: Map<Char, List<Pen>> by lazy {
            fun pen(draw: Path.() -> Unit) = Pen(Path().apply(draw))
            /** Ovals can be started anywhere. */
            fun oval(from: Float, way: Float) = pen { addArc(RectF(4f, 0f, 56f, 100f), from, way) }
            mapOf(
                '0' to listOf(180f, 90f, 0f, 270f).flatMap { listOf(oval(it, 359f), oval(it, -359f)) },
                '1' to listOf(pen { moveTo(10f, 24f); lineTo(32f, 0f); lineTo(32f, 100f) },
                    pen { moveTo(32f, 100f); lineTo(32f, 0f); lineTo(10f, 24f) }),
                '2' to listOf(pen { moveTo(6f, 26f); cubicTo(6f, 8f, 18f, 0f, 30f, 0f); cubicTo(46f, 0f, 54f, 12f, 54f, 26f); cubicTo(54f, 50f, 20f, 72f, 4f, 100f); lineTo(56f, 100f) }),
                '3' to listOf(pen { moveTo(8f, 12f); cubicTo(14f, 3f, 22f, 0f, 30f, 0f); cubicTo(44f, 0f, 52f, 10f, 52f, 24f); cubicTo(52f, 40f, 40f, 47f, 26f, 47f)
                    cubicTo(44f, 47f, 56f, 56f, 56f, 73f); cubicTo(56f, 90f, 44f, 100f, 30f, 100f); cubicTo(16f, 100f, 8f, 94f, 4f, 84f) },
                    pen { moveTo(4f, 84f); cubicTo(8f, 94f, 16f, 100f, 30f, 100f); cubicTo(44f, 100f, 56f, 90f, 56f, 73f); cubicTo(56f, 56f, 44f, 47f, 26f, 47f)
                        cubicTo(40f, 47f, 52f, 40f, 52f, 24f); cubicTo(52f, 10f, 44f, 0f, 30f, 0f); cubicTo(22f, 0f, 14f, 3f, 8f, 12f) }),
                // Up from the foot, over the top and across, so that it needs no second stroke.
                '4' to listOf(pen { moveTo(44f, 100f); lineTo(44f, 0f); lineTo(4f, 68f); lineTo(60f, 68f) },
                    pen { moveTo(60f, 68f); lineTo(4f, 68f); lineTo(44f, 0f); lineTo(44f, 100f) }),
                '5' to listOf(pen { moveTo(52f, 0f); lineTo(14f, 0f); lineTo(9f, 44f); cubicTo(16f, 38f, 24f, 36f, 31f, 36f); cubicTo(46f, 36f, 56f, 50f, 56f, 68f); cubicTo(56f, 88f, 44f, 100f, 29f, 100f); cubicTo(17f, 100f, 8f, 94f, 4f, 85f) },
                    pen { moveTo(4f, 85f); cubicTo(8f, 94f, 17f, 100f, 29f, 100f); cubicTo(44f, 100f, 56f, 88f, 56f, 68f); cubicTo(56f, 50f, 46f, 36f, 31f, 36f); cubicTo(24f, 36f, 16f, 38f, 9f, 44f); lineTo(14f, 0f); lineTo(52f, 0f) }),
                '6' to listOf(pen { moveTo(46f, 2f); cubicTo(20f, 18f, 4f, 44f, 4f, 70f); cubicTo(4f, 90f, 16f, 100f, 30f, 100f); cubicTo(46f, 100f, 56f, 88f, 56f, 70f); cubicTo(56f, 52f, 46f, 42f, 31f, 42f); cubicTo(18f, 42f, 6f, 52f, 4f, 68f) }),
                '7' to listOf(pen { moveTo(4f, 0f); lineTo(56f, 0f); cubicTo(40f, 30f, 26f, 62f, 20f, 100f) }),
                '8' to listOf(pen { moveTo(30f, 46f); cubicTo(14f, 42f, 8f, 34f, 8f, 23f); cubicTo(8f, 8f, 18f, 0f, 30f, 0f); cubicTo(42f, 0f, 52f, 8f, 52f, 23f); cubicTo(52f, 34f, 46f, 42f, 30f, 46f)
                    cubicTo(12f, 52f, 4f, 60f, 4f, 74f); cubicTo(4f, 90f, 15f, 100f, 30f, 100f); cubicTo(45f, 100f, 56f, 90f, 56f, 74f); cubicTo(56f, 60f, 48f, 52f, 30f, 46f) }),
                '9' to listOf(pen { moveTo(56f, 30f); cubicTo(56f, 48f, 45f, 58f, 30f, 58f); cubicTo(14f, 58f, 4f, 46f, 4f, 30f); cubicTo(4f, 12f, 14f, 0f, 30f, 0f); cubicTo(46f, 0f, 56f, 12f, 56f, 30f); cubicTo(56f, 60f, 44f, 86f, 20f, 100f) }),
            )
        }
    }
}
