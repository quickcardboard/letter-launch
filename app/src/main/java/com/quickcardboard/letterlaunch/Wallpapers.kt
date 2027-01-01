package com.quickcardboard.letterlaunch

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Colours from the top of the screen down to [low], with [near] and [deep] for shapes, and one [accent]. */
class Palette(val name: Int, top: String, mid: String, low: String, near: String, deep: String, accent: String) {
    val top = Color.parseColor(top)
    val mid = Color.parseColor(mid)
    val low = Color.parseColor(low)
    val near = Color.parseColor(near)
    val deep = Color.parseColor(deep)
    val accent = Color.parseColor(accent)

    companion object {
        val ALL = listOf(
            Palette(R.string.color_lagoon, "#0A2936", "#0E4250", "#1B686E", "#2B8783", "#072533", "#FF8F6B"),
            Palette(R.string.color_ocean, "#0A1F3A", "#0E3A5C", "#1B5E86", "#2C7FA6", "#081B31", "#FFC46B"),
            Palette(R.string.color_reef, "#08303A", "#0C4D55", "#14777A", "#27A198", "#062831", "#FF7FA3"),
            Palette(R.string.color_forest, "#0C2A26", "#123F38", "#23614F", "#3B8265", "#08211E", "#F0C267"),
            Palette(R.string.color_midnight, "#090E1C", "#0F1B30", "#183149", "#26506A", "#060A15", "#5FE3C4"),
            Palette(R.string.color_dusk, "#1B1838", "#332A56", "#5A4177", "#7E5B90", "#141129", "#FFA98A"),
            Palette(R.string.color_ember, "#26151B", "#45222A", "#713A38", "#96554A", "#1C0F14", "#FFC06A"),
            Palette(R.string.color_graphite, "#14171A", "#1F2428", "#323A40", "#4B565D", "#0E1113", "#E6EDF0"),
        )
    }
}

/**
 * The designs. Each is drawn for a screen 1440 wide and 3200 tall, from the bottom up, and scaled to fit.
 * The upper two thirds stay dark and plain: that is where the clock, the drawing and the ring go.
 */
enum class Wallpaper(val label: Int, private val draw: Brush.() -> Unit) {
    THREAD(R.string.wall_thread, {
        sky(0.85f)
        for (i in 0 until 15) {
            val t = i / 14f
            val line = curve { u -> 2330 + i * 50 + (120 - 60 * t) * wave(u, 0.75f + 0.12f * t, 0.5f + 1.5f * t) + 30 * wave(u, 1.7f, 3 * t) }
            if (i == 4) glowing(line, 7f) else stroke(line, blend(colors.near, Color.WHITE, 0.3f), 0.2f + 0.35f * (1 - t), 3.4f)
        }
    }),
    TIDE(R.string.wall_tide, {
        sky()
        sun(1150f, 2440f, 120f)
        val hills = listOf(floatArrayOf(2455f, 52f, 1.05f, 0.4f), floatArrayOf(2610f, 60f, 0.85f, 2.5f),
            floatArrayOf(2775f, 55f, 1.1f, 4.3f), floatArrayOf(2950f, 46f, 0.9f, 0.9f))
        hills.forEachIndexed { i, (base, tall, often, shift) ->
            val line = curve { u -> base + tall * wave(u, often, shift) + tall * 0.35f * wave(u, often * 1.9f, shift * 2) }
            fill(line, blend(colors.near, colors.deep, i / 3.4f), blend(colors.near, colors.deep, (i + 1.1f) / 4.1f), base - tall, 380f)
        }
    }),
    GLOW(R.string.wall_glow, {
        sky(0.6f)
        blob(1500f, 300f, 900f, colors.low, 0.45f)
        blob(-100f, 2250f, 1000f, colors.near, 0.6f)
        blob(1250f, 2750f, 800f, colors.low, 0.6f)
        blob(1400f, 3120f, 520f, colors.accent, 0.75f)
    }),
    RIDGE(R.string.wall_ridge, {
        sky()
        sun(400f, 2330f, 84f)
        for (i in 0 until 4) {
            val random = Random(11 + i * 7)
            val base = 2500f + i * 165
            val points = List(8) { k -> (k - 0.5f + random.nextFloat() * 0.5f) * 1440 / 6 to base + (if (k % 2 == 0) 1 else -1) * (55 + random.nextFloat() * 95) }
            val line = Path().apply {
                moveTo(-300f, base)
                for ((x, y) in points) lineTo(x, y)
                lineTo(1800f, base)
            }
            fill(line, blend(colors.near, colors.deep, i / 3.4f), blend(colors.near, colors.deep, (i + 1.4f) / 4.4f), base - 150, 420f)
        }
    }),
    RIPPLE(R.string.wall_ripple, {
        sky(0.85f)
        for (i in 0 until 13) {
            val ring = Path().apply { addCircle(1180f, 3260f, 170f + i * 72, Path.Direction.CW) }
            if (i == 7) glowing(ring, 7f) else stroke(ring, blend(colors.near, Color.WHITE, 0.3f), 0.5f - i * 0.03f, 3.4f)
        }
    }),
    ORBIT(R.string.wall_orbit, {
        sky()
        disc(720f, 3560f, 1120f, blend(colors.near, colors.low, 0.3f), colors.deep)
        stroke(Path().apply { addCircle(720f, 3560f, 1240f, Path.Direction.CW) }, blend(colors.near, Color.WHITE, 0.3f), 0.4f, 3.4f)
        sun(1172f, 2405f, 34f)
    }),
    HORIZON(R.string.wall_horizon, {
        sky(1f, colors.near)
        fill(curve { 2620f }, colors.low, colors.deep, 2620f, 580f)
        glowing(curve { 2620f }, 6f)
    }),
    LINE(R.string.wall_line, {
        sky(0.5f)
        glowing(curve { u -> 2560 + 70 * wave(u, 0.8f, 0.3f) }, 7f)
    }),
    DOT(R.string.wall_dot, {
        sky(0.5f)
        sun(720f, 2520f, 30f)
    }),
    ARC(R.string.wall_arc, {
        sky(0.5f)
        glowing(Path().apply { addCircle(1440f, 3200f, 760f, Path.Direction.CW) }, 7f)
    }),
    ECLIPSE(R.string.wall_eclipse, {
        sky(0.35f)
        blob(720f, 2640f, 420f, colors.accent, 0.28f)
        sun(720f, 2640f, 190f)
        disc(720f, 2647f, 188f, colors.deep, colors.deep)
    }),
    FOLD(R.string.wall_fold, {
        sky(0.5f)
        fill(Path().apply { moveTo(-10f, 2950f); lineTo(1450f, 2330f) }, colors.low, colors.mid, 2330f, 900f)
        fill(Path().apply { moveTo(-10f, 2560f); lineTo(1450f, 3120f) }, blend(colors.mid, colors.deep, 0.5f), colors.deep, 2560f, 640f)
    }),
    DOTS(R.string.wall_dots, {
        sky(0.5f)
        for (row in 0 until 9) for (column in 0 until 13) {
            val accent = row == 3 && column == 9
            val near = blend(colors.near, Color.WHITE, 0.3f)
            dot(120f + column * 100, 2340f + row * 100, if (accent) 13f else 5f, if (accent) colors.accent else near, if (accent) 1f else 0.15f + row * 0.05f)
        }
    }),
    LIGHT(R.string.wall_light, {
        sky(0.2f)
        blob(720f, 3420f, 560f, colors.accent, 0.7f)
    }),
    PLAIN(R.string.wall_plain, { sky(0.9f) }),
    SOLID(R.string.wall_solid, { flat(colors.mid) });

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
    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true }
    private fun shaded(shader: Shader) = canvas.drawRect(0f, topY, WIDE, TALL, paint().apply { this.shader = shader })

    fun wave(u: Float, often: Float, shift: Float) = sin(u * 2 * PI * often + shift).toFloat()

    /** The background, from top to bottom. [reach] is how much of the way to its lightest it gets. */
    fun sky(reach: Float = 1f, end: Int = colors.low) = shaded(LinearGradient(0f, topY, 0f, TALL,
        intArrayOf(colors.top, colors.mid, blend(colors.mid, end, reach), blend(colors.mid, end, reach)),
        floatArrayOf(0f, 0.48f, if (reach < 1) 1f else 0.78f, 1f), Shader.TileMode.CLAMP))

    /** A line across the screen; [y] gets 0 at the left and 1 at the right. */
    fun curve(y: (Float) -> Float) = Path().apply {
        moveTo(-10f, y(-10 / WIDE))
        for (x in 0..(WIDE.toInt() + 12) step 6) lineTo(x.toFloat(), y(x / WIDE))
    }

    fun stroke(path: Path, color: Int, strength: Float, width: Float) = canvas.drawPath(path, paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeJoin = Paint.Join.ROUND
        this.color = fade(color, strength)
    })

    /** The accent line, with a soft light around it. */
    fun glowing(path: Path, width: Float) {
        for (w in 1..14) stroke(path, colors.accent, 0.014f, width + w * 9f)
        stroke(path, blend(colors.accent, Color.WHITE, 0.08f), 1f, width)
    }

    /** Everything below [line], shaded from [y] over the next [tall]. */
    fun fill(line: Path, from: Int, to: Int, y: Float, tall: Float) {
        val area = Path(line).apply {
            lineTo(WIDE + 400, TALL + 10)
            lineTo(-400f, TALL + 10)
            close()
        }
        canvas.drawPath(area, paint().apply { shader = LinearGradient(0f, y, 0f, y + tall, from, to, Shader.TileMode.CLAMP) })
    }

    fun disc(x: Float, y: Float, radius: Float, from: Int, to: Int) = canvas.drawCircle(x, y, radius, paint().apply {
        shader = LinearGradient(0f, y - radius, 0f, TALL, from, to, Shader.TileMode.CLAMP)
    })

    fun sun(x: Float, y: Float, radius: Float) {
        blob(x, y, radius * 2.4f, colors.accent, 0.2f)
        canvas.drawCircle(x, y, radius, paint().apply { color = colors.accent })
    }

    fun dot(x: Float, y: Float, radius: Float, color: Int, strength: Float) =
        canvas.drawCircle(x, y, radius, paint().apply { this.color = fade(color, strength) })

    fun flat(color: Int) = canvas.drawRect(0f, topY, WIDE, TALL, paint().apply { this.color = color })

    /** A patch of colour that fades out evenly in all directions. */
    fun blob(x: Float, y: Float, size: Float, color: Int, strength: Float) {
        val steps = FloatArray(13) { it / 12f }
        val shades = IntArray(13) { fade(color, strength * (exp(-(2.2f * steps[it]).pow(2)) - exp(-4.84f)).coerceAtLeast(0f)) }
        shaded(RadialGradient(x, y, size * 2.2f, shades, steps, Shader.TileMode.CLAMP))
    }

    companion object {
        const val WIDE = 1440f
        const val TALL = 3200f
    }
}

private fun fade(color: Int, strength: Float) = Color.argb((255 * strength).toInt(), Color.red(color), Color.green(color), Color.blue(color))

private fun blend(a: Int, b: Int, t: Float): Int {
    fun mix(x: Int, y: Int) = (x + (y - x) * t.coerceIn(0f, 1f)).toInt()
    return Color.rgb(mix(Color.red(a), Color.red(b)), mix(Color.green(a), Color.green(b)), mix(Color.blue(a), Color.blue(b)))
}
