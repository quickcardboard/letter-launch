package com.quickcardboard.letterlaunch

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The sky goes from [top] through [mid] to [low] at the horizon. Shapes use [near] and [deep], with
 * [accent] and [second] to set them off.
 */
class Palette(
    val name: Int, val top: Int, val mid: Int, val low: Int, val near: Int, val deep: Int, val accent: Int, val second: Int,
) {
    constructor(name: Int, top: String, mid: String, low: String, near: String, deep: String, accent: String, second: String) :
        this(name, Color.parseColor(top), Color.parseColor(mid), Color.parseColor(low), Color.parseColor(near),
            Color.parseColor(deep), Color.parseColor(accent), Color.parseColor(second))

    /** The same for palettes with the same colours. */
    val code = listOf(top, mid, low, near, deep, accent, second).hashCode()

    /** For icons: a dark disc and a pale symbol. */
    val symbolBack = blend(this.mid, this.near, 0.35f)
    val symbol = blend(this.accent, Color.WHITE, 0.72f)

    companion object {
        /** From the main colours of any picture. */
        fun from(primary: Int, secondary: Int?, tertiary: Int?): Palette {
            val hsv = FloatArray(3)
            fun tone(color: Int, value: Float, most: Float = 0.85f): Int {
                Color.colorToHSV(color, hsv)
                return Color.HSVToColor(floatArrayOf(hsv[0], minOf(hsv[1], most), value))
            }
            val other = secondary ?: primary
            val third = tertiary ?: other
            return Palette(R.string.color_wallpaper, tone(primary, 0.16f), tone(primary, 0.28f), tone(other, 0.68f), tone(primary, 0.46f),
                tone(primary, 0.1f), tone(third, 0.95f, 0.6f), tone(other, 0.95f, 0.35f))
        }

        val ALL = listOf(
            Palette(R.string.color_lagoon, "#06222F", "#0C4653", "#35A79C", "#1F7F86", "#051B27", "#FF8F6B", "#F7D08A"),
            Palette(R.string.color_sunset, "#1A1240", "#55286A", "#F2785C", "#A23A6C", "#1B0F36", "#FFD166", "#FF9E80"),
            Palette(R.string.color_aurora, "#060A1C", "#131F47", "#2A7F8C", "#45409A", "#050817", "#74F2B0", "#B88CFF"),
            Palette(R.string.color_forest, "#0A1D14", "#1D4630", "#A3B565", "#2F7145", "#07170F", "#F4C95D", "#E8875A"),
            Palette(R.string.color_desert, "#2B1826", "#73353A", "#EBA462", "#B9573B", "#2A131C", "#FFE2A8", "#63C1B2"),
            Palette(R.string.color_berry, "#1D0829", "#5C175A", "#E0559A", "#82309A", "#16061F", "#7DE8DF", "#FFB6D3"),
            Palette(R.string.color_arctic, "#071B45", "#15498C", "#8AD0EE", "#2F80C6", "#05132E", "#FFD36E", "#F4FAFF"),
            Palette(R.string.color_graphite, "#0F1113", "#2C3135", "#959DA4", "#596168", "#0A0B0D", "#FF5B4D", "#E9ECEE"),
        )
    }
}

/**
 * The designs. Each is drawn for a screen 1440 wide and 3200 tall, from the bottom up, and scaled to fit.
 * The pictures stay in the lower third, and above them it is dark enough for the clock, drawing and ring.
 */
enum class Wallpaper(val label: Int, private val draw: Brush.() -> Unit) {
    TIDE(R.string.wall_tide, {
        sky()
        sun(1040f, 2420f, 170f)
        for (i in 0 until 6) {
            val base = 2450f + i * 125
            val line = curve { u -> base + 52 * wave(u, 0.95f + 0.13f * i, 1.9f * i) + 20 * wave(u, 2.1f, 3.1f * i) }
            val shade = blend(colors.near, colors.deep, i / 5f)
            fill(line, blend(shade, colors.low, 0.28f - 0.04f * i), shade, base - 60, 260f)
            stroke(line, if (i % 2 == 0) colors.second else colors.low, 0.55f - i * 0.07f, 4f)
        }
    }),
    PEAKS(R.string.wall_peaks, {
        sky()
        sun(390f, 2210f, 95f)
        mountains(2560f, 400f, 4, 5, blend(colors.low, colors.near, 0.45f), blend(colors.low, colors.near, 0.85f), colors.second)
        mist(2480f, 260f, colors.low, 0.35f)
        mountains(2800f, 380f, 5, 21, colors.near, blend(colors.near, colors.deep, 0.55f), null)
        mist(2760f, 260f, colors.near, 0.4f)
        pines(2990f, 190f, 3, blend(colors.near, colors.deep, 0.72f))
        pines(3120f, 290f, 9, colors.deep)
    }),
    PINES(R.string.wall_pines, {
        sky()
        sun(1010f, 2330f, 130f)
        for (i in 0 until 5) {
            pines(2500f + i * 165, 190f + i * 75, 31 + i, blend(blend(colors.low, colors.near, 0.5f), colors.deep, i / 4f))
            if (i < 4) mist(2480f + i * 165, 240f, colors.low, 0.26f - i * 0.05f)
        }
    }),
    AURORA(R.string.wall_aurora, {
        sky(0.35f)
        stars(150, 2500f, 5)
        curtain(2260f, 560f, 0.8f, 0.4f, colors.second, 0.3f)
        curtain(2390f, 500f, 0.65f, 2.6f, colors.accent, 0.55f)
        curtain(2460f, 420f, 0.9f, 4.4f, colors.low, 0.5f)
        pines(2920f, 250f, 4, blend(colors.near, colors.deep, 0.75f))
        pines(3080f, 360f, 8, colors.deep)
    }),
    DUNES(R.string.wall_dunes, {
        sky()
        sun(1090f, 2290f, 150f)
        dune(2520f, 110f, 0.62f, blend(colors.low, colors.near, 0.35f), blend(colors.low, colors.near, 0.8f))
        dune(2690f, 150f, 0.25f, blend(colors.low, colors.near, 0.7f), blend(colors.near, colors.deep, 0.4f))
        dune(2860f, 150f, 0.75f, colors.near, blend(colors.near, colors.deep, 0.65f))
        dune(3040f, 110f, 0.38f, blend(colors.near, colors.deep, 0.5f), colors.deep)
    }),
    LAKE(R.string.wall_lake, {
        sky()
        sun(880f, 2225f, 110f)
        mountains(2560f, 330f, 4, 14, blend(colors.low, colors.near, 0.6f), colors.near, colors.second)
        pines(2575f, 110f, 17, blend(colors.near, colors.deep, 0.75f))
        water(2570f) {
            mountains(2560f, 330f, 4, 14, blend(colors.low, colors.near, 0.7f), blend(colors.near, colors.deep, 0.3f), null)
            pines(2575f, 110f, 17, blend(colors.near, colors.deep, 0.75f))
        }
        glints(880f, 2600f, colors.accent)
    }),
    PLANET(R.string.wall_planet, {
        sky(0.3f)
        stars(170, 3200f, 12)
        planet(900f, 2640f, 400f)
        sun(250f, 2330f, 46f)
    }),
    CITY(R.string.wall_city, {
        sky()
        sun(420f, 2330f, 190f)
        skyline(2420f, 260f, 2, blend(colors.low, colors.near, 0.7f), 0f)
        skyline(2620f, 300f, 7, blend(colors.near, colors.deep, 0.45f), 0.14f)
        skyline(2860f, 320f, 13, colors.deep, 0.3f)
    }),
    TILES(R.string.wall_tiles, {
        sky(0.15f)
        tiles(2120f, 180f)
    }),
    SCALES(R.string.wall_scales, {
        sky(0.3f)
        scales(2260f, 180f)
    }),
    LEAVES(R.string.wall_leaves, {
        sky(0.25f)
        leaves()
    }),
    RIBBONS(R.string.wall_ribbons, {
        sky(0.2f)
        ribbons()
    }),
    PAPER(R.string.wall_paper, {
        sky(0.1f)
        val shades = listOf(colors.near, blend(colors.near, colors.low, 0.6f), colors.low, colors.second, colors.accent, blend(colors.accent, Color.WHITE, 0.45f))
        shades.forEachIndexed { i, c -> sheet(blobby(820f, 3010f, 860f - i * 138, i * 0.55f), c) }
    }),
    GLOW(R.string.wall_glow, {
        sky(0.4f)
        blob(1500f, 250f, 800f, colors.near, 0.5f)
        blob(-50f, 2700f, 620f, colors.low, 0.8f)
        blob(1460f, 2780f, 560f, colors.second, 0.65f)
        blob(680f, 3250f, 560f, colors.accent, 0.85f)
    }),
    THREAD(R.string.wall_thread, {
        sky(0.5f)
        for (i in 0 until 17) {
            val t = i / 16f
            val line = curve { u -> 2260 + i * 52 + (130 - 60 * t) * wave(u, 0.75f + 0.12f * t, 0.5f + 1.5f * t) + 32 * wave(u, 1.7f, 3 * t) }
            when (i) {
                4 -> glowing(line, 8f, colors.accent)
                9 -> glowing(line, 6f, colors.second)
                else -> stroke(line, blend(colors.low, Color.WHITE, 0.15f), 0.35f + 0.4f * (1 - t), 4f)
            }
        }
    }),
    ECLIPSE(R.string.wall_eclipse, {
        sky(0.2f)
        stars(70, 2400f, 8)
        blob(720f, 2640f, 620f, colors.near, 0.7f)
        blob(720f, 2640f, 430f, colors.accent, 0.55f)
        sun(720f, 2640f, 235f)
        disc(728f, 2650f, 228f, colors.deep, colors.deep)
    });

    /** Takes a moment at full size, so not for the main thread. */
    fun render(width: Int, height: Int, colors: Palette): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scale = width / Brush.WIDE
        canvas.save()
        canvas.scale(scale, scale)
        // Shapes keep their distance from the bottom, whatever the height.
        canvas.translate(0f, height / scale - Brush.TALL)
        Brush(canvas, colors, Brush.TALL - height / scale).draw()
        canvas.restore()
        canvas.drawPaint(grain)
        return bitmap
    }

    private companion object {
        /** Barely visible noise, without which dark gradients show steps. */
        val grain by lazy {
            val random = Random(3)
            val dots = IntArray(128 * 128) {
                if (random.nextBoolean()) Color.argb(random.nextInt(6), 255, 255, 255) else Color.argb(random.nextInt(9), 0, 0, 0)
            }
            Paint().apply {
                shader = BitmapShader(Bitmap.createBitmap(dots, 128, 128, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
        }
    }
}

/** What the designs are drawn with. [topY] is the top edge of the screen. */
class Brush(private val canvas: Canvas, val colors: Palette, private val topY: Float) {
    private fun paint(color: Int = Color.BLACK) = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true; this.color = color }
    private fun shaded(shader: Shader) = canvas.drawRect(0f, topY, WIDE, TALL, paint().apply { this.shader = shader })
    private fun down(y: Float, tall: Float, from: Int, to: Int) =
        paint().apply { shader = LinearGradient(0f, y, 0f, y + tall, from, to, Shader.TileMode.CLAMP) }

    fun wave(u: Float, often: Float, shift: Float) = sin(u * 2 * PI * often + shift).toFloat()

    /** The background, which only lights up below the ring. [reach] is how far it goes towards the horizon colour. */
    fun sky(reach: Float = 1f) {
        val end = blend(colors.mid, colors.low, reach)
        shaded(LinearGradient(0f, topY, 0f, TALL,
            intArrayOf(colors.top, colors.mid, blend(colors.mid, end, 0.17f), end, end),
            floatArrayOf(0f, 0.52f, 0.66f, 0.82f, 1f), Shader.TileMode.CLAMP))
    }

    /** A line across the screen; [y] gets 0 at the left and 1 at the right. */
    fun curve(y: (Float) -> Float) = Path().apply {
        moveTo(-10f, y(-10 / WIDE))
        for (x in 0..(WIDE.toInt() + 12) step 6) lineTo(x.toFloat(), y(x / WIDE))
    }

    fun stroke(path: Path, color: Int, strength: Float, width: Float) = canvas.drawPath(path, paint(fade(color, strength)).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    })

    /** A line with a soft light around it. */
    fun glowing(path: Path, width: Float, color: Int) {
        for (w in 1..14) stroke(path, color, 0.018f, width + w * 9f)
        stroke(path, blend(color, Color.WHITE, 0.08f), 1f, width)
    }

    /** Everything below [line], shaded from [y] over the next [tall]. */
    fun fill(line: Path, from: Int, to: Int, y: Float, tall: Float) = canvas.drawPath(Path(line).apply {
        lineTo(WIDE + 400, TALL + 10)
        lineTo(-400f, TALL + 10)
        close()
    }, down(y, tall, from, to))

    fun disc(x: Float, y: Float, radius: Float, from: Int, to: Int) = canvas.drawCircle(x, y, radius, down(y - radius, 2 * radius, from, to))

    fun sun(x: Float, y: Float, radius: Float) {
        blob(x, y, radius * 2.2f, colors.accent, 0.3f)
        canvas.drawCircle(x, y, radius, paint(colors.accent))
    }

    /** A patch of colour that fades out evenly in all directions. */
    fun blob(x: Float, y: Float, size: Float, color: Int, strength: Float) {
        val steps = FloatArray(13) { it / 12f }
        val shades = IntArray(13) { fade(color, strength * (exp(-(2.2f * steps[it]).pow(2)) - exp(-4.84f)).coerceAtLeast(0f)) }
        shaded(RadialGradient(x, y, size * 2.2f, shades, steps, Shader.TileMode.CLAMP))
    }

    /** A band of haze that is thickest at its lower edge. */
    fun mist(y: Float, tall: Float, color: Int, strength: Float) = canvas.drawRect(0f, y - tall / 2, WIDE, TALL,
        paint().apply { shader = LinearGradient(0f, y - tall / 2, 0f, y + tall, intArrayOf(fade(color, 0f), fade(color, strength), fade(color, 0f)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP) })

    fun stars(count: Int, to: Float, seed: Int) {
        val random = Random(seed)
        repeat(count) {
            val y = topY + random.nextFloat() * (to - topY)
            val bright = random.nextFloat().pow(3)
            canvas.drawCircle(random.nextFloat() * WIDE, y, 1.8f + 3.2f * bright, paint(fade(Color.WHITE, 0.25f + 0.55f * bright)))
        }
    }

    /** A range of [count] peaks standing at [base], lit from the left, with caps in [snow]. */
    fun mountains(base: Float, tall: Float, count: Int, seed: Int, lit: Int, dark: Int, snow: Int?) {
        val random = Random(seed)
        val wide = WIDE / count
        for (k in (0..count).shuffled(random)) {
            val x = wide * k + (random.nextFloat() - 0.5f) * wide * 0.4f
            val h = tall * (0.62f + 0.38f * random.nextFloat())
            val left = wide * (0.85f + 0.3f * random.nextFloat())
            val right = wide * (0.85f + 0.3f * random.nextFloat())
            val top = base - h
            val whole = Path().apply { moveTo(x - left, base + 4); lineTo(x, top); lineTo(x + right, base + 4); close() }
            canvas.drawPath(whole, paint(dark))
            // The ridge runs down in a zigzag, with the light on one side of it.
            val ridge = (0..6).map { i -> x + (if (i == 0) 0f else (if (i % 2 == 0) -1 else 1) * h * 0.06f * (0.5f + random.nextFloat()) + h * 0.05f * i) to top + h * i / 6f }
            canvas.drawPath(Path().apply {
                moveTo(x - left, base + 4)
                for ((rx, ry) in ridge) lineTo(rx, ry)
                lineTo(ridge.last().first, base + 4)
                close()
            }, paint(lit))
            if (snow != null) {
                canvas.save()
                canvas.clipPath(whole)
                val edge = top + h * 0.27f
                canvas.drawPath(Path().apply {
                    moveTo(x - left, top - 5)
                    lineTo(x - left, edge)
                    for (i in -5..5) lineTo(x + i * h * 0.07f, edge + (if (i % 2 == 0) 1 else -1) * h * 0.05f)
                    lineTo(x + right, edge)
                    lineTo(x + right, top - 5)
                    close()
                }, paint(fade(snow, 0.9f)))
                canvas.restore()
            }
        }
        canvas.drawRect(0f, base, WIDE, TALL, paint(dark))
    }

    /** A row of firs rooted around [base], with the ground below it. */
    fun pines(base: Float, tall: Float, seed: Int, color: Int) {
        val random = Random(seed)
        val ink = paint(color)
        val trees = Path()
        var x = -tall * 0.2f
        while (x < WIDE + tall * 0.2f) {
            val h = tall * (0.55f + 0.55f * random.nextFloat())
            val foot = base + 14 * wave(x / WIDE, 1.3f, seed.toFloat()) + 8
            for (i in 0 until 6) {
                val from = foot - h + h * 0.13f * i
                val half = h * (0.06f + 0.036f * i)
                trees.moveTo(x, from)
                trees.lineTo(x + half, from + h * 0.25f)
                trees.lineTo(x - half, from + h * 0.25f)
                trees.close()
            }
            trees.addRect(x - h * 0.02f, foot - h * 0.15f, x + h * 0.02f, foot + 20, Path.Direction.CW)
            x += tall * (0.2f + 0.2f * random.nextFloat())
        }
        canvas.drawPath(trees, ink)
        fill(curve { u -> base + 14 * wave(u, 1.3f, seed.toFloat()) }, color, color, base, 10f)
    }

    /** Northern light hanging down to a winding line around [y]. */
    fun curtain(y: Float, tall: Float, often: Float, shift: Float, color: Int, strength: Float) {
        for (x in 0..WIDE.toInt() step 5) {
            val u = x / WIDE
            val foot = y + 110 * wave(u, often, shift) + 35 * wave(u, often * 2.7f, shift * 1.7f)
            val fold = 0.55f + 0.3f * wave(u, 5.3f, shift) + 0.15f * wave(u, 13f, shift * 3)
            val h = tall * (0.7f + 0.3f * wave(u, 2.3f, shift * 2))
            canvas.drawRect(x.toFloat(), foot - h, x + 5f, foot + 50, paint().apply {
                isAntiAlias = false
                shader = LinearGradient(0f, foot - h, 0f, foot + 50, intArrayOf(fade(color, 0f), fade(color, strength * fold * 0.45f), fade(color, strength * fold), fade(color, 0f)),
                    floatArrayOf(0f, 0.55f, 0.9f, 1f), Shader.TileMode.CLAMP)
            })
        }
    }

    /** A dune with its crest at [at] of the width: the light falls on one side, the other lies in shade. */
    fun dune(base: Float, tall: Float, at: Float, lit: Int, shade: Int) {
        fun crest(u: Float): Float {
            val d = if (u < at) (at - u) / at else (u - at) / (1 - at)
            return base - tall * (1 + cos(PI * d.coerceIn(0f, 1f))).toFloat() / 2
        }
        fill(curve(::crest), lit, blend(lit, shade, 0.5f), base - tall, tall + 260)
        val x = at * WIDE
        canvas.drawPath(Path().apply {
            moveTo(x, crest(at))
            for (i in 0..60) { val u = at + (1.02f - at) * i / 60; lineTo(u * WIDE, crest(u)) }
            lineTo(WIDE + 20, TALL)
            lineTo(x + 330 * (if (at < 0.5f) 1 else -1), TALL)
            cubicTo(x + 120, base + 210, x - 210, base + 60, x, crest(at))
            close()
        }, down(base - tall, tall + 420, shade, blend(shade, colors.deep, 0.35f)))
    }

    /** A still surface from [y] down that mirrors [scene]. */
    fun water(y: Float, scene: Brush.() -> Unit) {
        canvas.save()
        canvas.clipRect(0f, y, WIDE, TALL)
        canvas.drawRect(0f, y, WIDE, TALL, paint(colors.near))
        canvas.save()
        canvas.translate(0f, 2 * y)
        canvas.scale(1f, -1f)
        // The mirrored ground would cover everything, so only what stands above it is drawn.
        canvas.clipRect(0f, y - 700, WIDE, y)
        canvas.drawRect(0f, y - 700, WIDE, y, down(y - 700, 700f, colors.mid, colors.low))
        scene()
        canvas.restore()
        canvas.drawRect(0f, y, WIDE, TALL, down(y, TALL - y, fade(colors.near, 0.3f), fade(colors.deep, 0.97f)))
        canvas.restore()
    }

    /** The light of a sun or moon at [x], broken up on water. */
    fun glints(x: Float, y: Float, color: Int) {
        val random = Random(6)
        for (i in 0 until 26) {
            val half = (40 + i * 5) * (0.4f + random.nextFloat())
            val middle = x + (random.nextFloat() - 0.5f) * (40 + i * 7)
            val at = y + i * 22
            canvas.drawRoundRect(middle - half, at, middle + half, at + 7, 4f, 4f, paint(fade(color, 0.75f * (1 - i / 27f))))
        }
    }

    fun planet(x: Float, y: Float, r: Float) {
        val ring = { half: Float -> RectF(x - half, y - half * 0.26f, x + half, y + half * 0.26f) }
        fun rings(from: Float, sweep: Float) {
            canvas.save()
            canvas.rotate(-18f, x, y)
            for ((i, c) in listOf(colors.second, colors.accent, colors.accent, colors.second).withIndex())
                canvas.drawArc(ring(r * (1.42f + i * 0.1f)), from, sweep, false, paint(fade(c, listOf(0.5f, 0.95f, 0.75f, 0.35f)[i])).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = r * 0.055f
                })
            canvas.restore()
        }
        blob(x, y, r * 1.2f, colors.near, 0.55f)
        rings(180f, 180f)
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(x, y, r, Path.Direction.CW) })
        canvas.drawCircle(x, y, r, paint(colors.near))
        canvas.rotate(-18f, x, y)
        val bands = listOf(colors.low, colors.near, blend(colors.low, colors.second, 0.5f), colors.near, colors.low, blend(colors.near, colors.deep, 0.3f), colors.near)
        bands.forEachIndexed { i, c ->
            val at = y - r + 2 * r * i / bands.size
            canvas.drawRect(x - r * 1.2f, at, x + r * 1.2f, at + 2 * r / bands.size * (if (i % 2 == 0) 0.7f else 1f), paint(c))
        }
        canvas.rotate(18f, x, y)
        canvas.drawCircle(x, y, r, paint().apply {
            shader = RadialGradient(x - r * 0.45f, y - r * 0.5f, r * 1.75f, intArrayOf(fade(colors.deep, 0f), fade(colors.deep, 0.15f), fade(colors.deep, 0.92f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        })
        canvas.restore()
        rings(0f, 180f)
    }

    /** Buildings standing on [base] and reaching down to the bottom; [lights] is the share of lit windows. */
    fun skyline(base: Float, tall: Float, seed: Int, color: Int, lights: Float) {
        val random = Random(seed)
        var x = -40f
        while (x < WIDE) {
            val wide = 90 + random.nextFloat() * 120
            val top = base - tall * random.nextFloat()
            canvas.drawRect(x, top, x + wide, TALL, paint(color))
            when (random.nextInt(4)) {
                0 -> canvas.drawRect(x + wide / 2 - 4, top - 90, x + wide / 2 + 4, top, paint(color))
                1 -> canvas.drawRect(x + wide * 0.2f, top - 40, x + wide * 0.8f, top, paint(color))
                2 -> canvas.drawPath(Path().apply { moveTo(x, top + 1); lineTo(x + wide, top - 60); lineTo(x + wide, top + 1); close() }, paint(color))
            }
            val columns = (wide / 32).toInt()
            val gap = wide / columns
            if (lights > 0) for (row in 0 until ((TALL - top) / 44).toInt()) for (c in 0 until columns) {
                if (random.nextFloat() > lights) continue
                val left = x + c * gap + gap * 0.25f
                val y = top + 28 + row * 44
                canvas.drawRect(left, y, left + gap * 0.5f, y + 22, paint(fade(if (random.nextInt(4) == 0) colors.second else colors.accent, 0.5f + 0.45f * random.nextFloat())))
            }
            x += wide + 2
        }
    }

    /** Quarter circles, halves and dots in a grid that thins out towards the top. */
    fun tiles(from: Float, size: Float) {
        val random = Random(42)
        val shades = listOf(colors.near, colors.low, colors.accent, colors.second, colors.deep, blend(colors.near, colors.deep, 0.5f))
        val rows = ((TALL - from) / size).toInt()
        canvas.save()
        canvas.translate(0f, TALL - rows * size)
        for (row in 0 until rows) for (column in 0 until (WIDE / size).toInt()) {
            val keep = random.nextFloat() < 0.35f + 0.25f * row
            val (back, front) = shades.shuffled(random)
            val kind = random.nextInt(6)
            val turn = random.nextInt(4) * 90f
            if (!keep) continue
            canvas.save()
            canvas.translate(column * size, row * size)
            canvas.clipRect(0f, 0f, size, size)
            canvas.rotate(turn, size / 2, size / 2)
            canvas.drawRect(-1f, -1f, size + 1, size + 1, paint(back))
            val ink = paint(front)
            when (kind) {
                0 -> canvas.drawCircle(0f, 0f, size, ink)
                1 -> canvas.drawCircle(size / 2, size / 2, size * 0.34f, ink)
                2 -> canvas.drawCircle(size / 2, 0f, size / 2, ink)
                3 -> { canvas.drawCircle(0f, 0f, size, ink); canvas.drawCircle(0f, 0f, size * 0.66f, paint(back)); canvas.drawCircle(0f, 0f, size * 0.33f, ink) }
                4 -> canvas.drawPath(Path().apply { moveTo(0f, 0f); lineTo(size, 0f); lineTo(0f, size); close() }, ink)
                else -> { canvas.drawCircle(0f, size / 2, size / 2, ink); canvas.drawCircle(size, size / 2, size / 2, ink) }
            }
            canvas.restore()
        }
        canvas.restore()
    }

    /** Overlapping fans in rows, as on Japanese wave patterns. */
    fun scales(from: Float, r: Float) {
        val shades = listOf(colors.near, colors.deep, colors.low, colors.deep, colors.second, colors.deep)
        var row = 0
        var y = from
        while (y < TALL + r) {
            for (k in -1..(WIDE / (2 * r)).toInt() + 1) {
                val x = k * 2 * r + if (row % 2 == 0) 0f else r
                val special = (k * 7 + row * 5) % 11 == 0
                shades.forEachIndexed { i, c ->
                    canvas.drawCircle(x, y, r * (1 - i / 6f), paint(if (special && i % 2 == 0) blend(colors.accent, colors.second, i / 8f) else c))
                }
            }
            y += r / 2
            row++
        }
    }

    fun leaves() {
        val random = Random(8)
        val shades = listOf(blend(colors.near, colors.deep, 0.6f), colors.near, blend(colors.near, colors.low, 0.5f), colors.low, colors.accent, colors.second)
        // From the back to the front: where it grows from, which way, how long, which shade.
        val all = buildList {
            for (i in 0 until 9) add(floatArrayOf(-60f + i * 195, 3330f, -38f + i * 9.5f, 1020f - 40 * abs(i - 4), 0f))
            for (i in 0 until 8) add(floatArrayOf(20f + i * 200, 3330f, -46f + i * 13, 760f + random.nextFloat() * 90, 1f + i % 2))
            for (i in 0 until 7) add(floatArrayOf(100f + i * 210, 3330f, -40f + i * 13, 500f + random.nextFloat() * 110, if (i == 1) 4f else if (i == 4) 5f else 2f + i % 2))
        }
        for ((x, y, lean, long, shade) in all) leaf(x, y, lean, long, shades[shade.toInt()])
    }

    private fun leaf(x: Float, y: Float, lean: Float, long: Float, color: Int) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(lean)
        val half = long * 0.2f
        val dark = blend(color, colors.deep, 0.32f)
        fun side(s: Int) = Path().apply { moveTo(0f, 0f); cubicTo(s * half * 1.5f, -long * 0.3f, s * half * 1.1f, -long * 0.75f, 0f, -long); close() }
        canvas.drawPath(side(-1), paint(color))
        canvas.drawPath(side(1), paint(dark))
        canvas.clipPath(Path().apply { addPath(side(-1)); addPath(side(1)) })
        val vein = paint(blend(color, colors.deep, 0.5f)).apply { style = Paint.Style.STROKE; strokeWidth = long * 0.007f }
        canvas.drawLine(0f, 0f, 0f, -long * 0.97f, vein)
        for (i in 2..8) for (s in listOf(-1, 1)) {
            val at = -long * i / 10f
            val reach = half * sin(PI * i / 10.6).toFloat() * 0.95f
            canvas.drawLine(0f, at, s * reach, at - reach * 0.75f, vein)
        }
        canvas.restore()
    }

    fun ribbons() {
        val shades = listOf(colors.near, colors.low, colors.second, colors.accent, colors.near, blend(colors.near, colors.deep, 0.5f))
        val count = 20
        for (i in 0 until count) {
            val t = i / (count - 1f)
            val at = t * (shades.size - 1)
            val color = blend(shades[at.toInt()], shades[minOf(at.toInt() + 1, shades.size - 1)], at % 1)
            val line = curve { u -> 2380 + i * 47 + (230 - 190 * t) * wave(u, 0.62f, 3.4f + t * 1.5f) + 45 * wave(u, 1.5f, t * 4) }
            canvas.drawPath(line, paint(color).apply {
                style = Paint.Style.STROKE
                strokeWidth = 62f
                setShadowLayer(26f, 0f, -8f, fade(colors.deep, 0.55f))
            })
        }
    }

    /** A closed, uneven shape around a point. */
    fun blobby(x: Float, y: Float, r: Float, shift: Float) = Path().apply {
        for (i in 0..120) {
            val a = 2 * PI * i / 120
            val out = r * (1 + 0.1f * sin(3 * a + shift) + 0.06f * sin(5 * a - shift * 2) + 0.03f * sin(8 * a + 1)).toFloat()
            val px = x + out * cos(a).toFloat()
            val py = y + out * sin(a).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }

    /** Cut paper lying on what is below it. */
    fun sheet(shape: Path, color: Int) = canvas.drawPath(shape, paint(color).apply { setShadowLayer(38f, 0f, 14f, fade(colors.deep, 0.75f)) })

    companion object {
        const val WIDE = 1440f
        const val TALL = 3200f
    }
}

internal fun fade(color: Int, strength: Float) =
    Color.argb((255 * strength).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

internal fun blend(a: Int, b: Int, t: Float): Int {
    fun mix(x: Int, y: Int) = (x + (y - x) * t.coerceIn(0f, 1f)).toInt()
    return Color.rgb(mix(Color.red(a), Color.red(b)), mix(Color.green(a), Color.green(b)), mix(Color.blue(a), Color.blue(b)))
}
