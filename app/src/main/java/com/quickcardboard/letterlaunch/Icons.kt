package com.quickcardboard.letterlaunch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot

enum class IconStyle(val label: Int) {
    ORIGINAL(R.string.icons_original),
    /** The icon's own shading, in a colour of the chosen palette. */
    COLORIZED(R.string.icons_colorized),
    /** A plain symbol on a disc, the same two colours for every app. */
    SINGLE(R.string.icons_single),
}

/**
 * App icons as they look in the ring, drawn once and then kept in storage. They are drawn again when the
 * app or the style changes. Safe to use from any thread.
 */
object Icons {
    private val cache = HashMap<String, Bitmap?>()
    private var cachedFor: Any? = null

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "icons").apply { priority = Thread.MIN_PRIORITY + 1 } }
    private val main = Handler(Looper.getMainLooper())

    /** Which version of each app the icons in memory are from. */
    private var versions: Map<String, String> = emptyMap()

    /** Takes note of the installed [apps] with their versions, and saves every icon. [first] also stay in memory. */
    fun prepare(context: Context, apps: Map<String, String>, first: List<String>) {
        pack = Store.get(context).iconPack.let { it to version(context, it) }
        synchronized(this) {
            val icons = current(context)
            for ((component, version) in versions) if (apps[component] != version) icons.remove(component)
            versions = apps
        }
        load(context, first)
        worker.execute {
            val folder = folder(context)
            // Other styles, and apps that were updated or removed.
            folder.parentFile?.listFiles()?.forEach { if (it != folder) it.deleteRecursively() }
            val wanted = apps.entries.associate { (component, version) -> fileName(component, version) to component }
            val saved = folder.list().orEmpty().toSet()
            for (name in saved - wanted.keys) File(folder, name).delete()
            for (name in wanted.keys - saved) make(context, wanted.getValue(name))
        }
    }

    /** The icon pack in use and its version. */
    @Volatile private var pack: Pair<String, String>? = null
    private fun version(context: Context, name: String) = if (name.isEmpty()) "" else IconPack.version(context, name)

    /** Everything that decides how an icon is drawn. */
    private fun look(context: Context): String {
        val store = Store.get(context)
        val colors = if (store.iconStyle == IconStyle.ORIGINAL) "" else store.iconColors.code.toString(16)
        // This is asked for every frame, so the version is only looked up now and then.
        if (pack?.first != store.iconPack) pack = store.iconPack to version(context, store.iconPack)
        return "${store.iconStyle} $colors ${pack?.second}"
    }

    // The number goes up when the drawing of icons changes.
    private fun folder(context: Context) =
        File(context.cacheDir, "icons/2-${fileName(look(context), "")}-${context.dp(SIZE)}")

    private fun fileName(component: String, version: String) =
        MessageDigest.getInstance("SHA-256").digest("$component $version".toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    /** From storage, or else drawn and saved. */
    private fun make(context: Context, component: String): Bitmap? {
        val version = synchronized(this) { versions[component] }
        val file = version?.let { File(folder(context), fileName(component, it)) }
        if (file != null && file.exists()) BitmapFactory.decodeFile(file.path)?.let { return it }
        val store = Store.get(context)
        val look = look(context)
        val made = Apps.icon(context, component)?.let { runCatching { draw(it, context.dp(SIZE), store.iconStyle, store.iconColors) }.getOrNull() }
        // Not being able to save only means drawing it again next time.
        if (made != null && file != null && look == look(context)) runCatching {
            file.parentFile?.mkdirs()
            val part = File.createTempFile("icon", null, context.cacheDir)
            part.outputStream().use { made.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!part.renameTo(file)) part.delete()
        }
        return made
    }

    /** The icon if it is at hand, without waiting for it. */
    fun ready(context: Context, component: String): Bitmap? = synchronized(this) { current(context)[component] }

    /** Loads what isn't at hand yet, in this order, and calls [each] on the main thread as icons arrive. */
    fun load(context: Context, components: List<String>, each: () -> Unit = {}) {
        val missing = synchronized(this) { current(context).let { c -> components.filter { it !in c } } }
        for (component in missing) worker.execute {
            get(context, component)
            main.post(each)
        }
    }

    fun get(context: Context, component: String): Bitmap? {
        val look = look(context)
        synchronized(this) { current(context).let { if (component in it) return it[component] } }
        // Not inside the lock, as that would hold up drawing.
        val made = make(context, component)
        synchronized(this) { if (look == look(context)) current(context)[component] = made }
        return made
    }

    /** The icons in the present style. Call while holding the lock. */
    private fun current(context: Context): HashMap<String, Bitmap?> {
        val now = look(context)
        if (cachedFor != now) cache.clear()
        cachedFor = now
        return cache
    }

    fun draw(icon: Drawable, size: Int, style: IconStyle, colors: Palette): Bitmap {
        val plain = picture(size) { canvas ->
            icon.setBounds(0, 0, size, size)
            icon.draw(canvas)
        }
        return when (style) {
            IconStyle.ORIGINAL -> plain
            IconStyle.COLORIZED -> round(colorized(plain, colors))
            IconStyle.SINGLE -> {
                val symbol = (if (Build.VERSION.SDK_INT >= 33) (icon as? AdaptiveIconDrawable)?.monochrome else null)
                    ?.let { layer(it, size) } ?: symbol(plain)
                picture(size) { canvas ->
                    val half = size / 2f
                    canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.symbolBack })
                    canvas.drawBitmap(symbol.extractAlpha(), 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { color = colors.symbol })
                }
            }
        }
    }

    private inline fun picture(size: Int, draw: (Canvas) -> Unit) =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    /** Layers of an adaptive icon are drawn half as large again as the icon that shows. */
    private fun layer(d: Drawable, size: Int) = picture(size) { canvas ->
        d.mutate().setBounds(-size / 4, -size / 4, size + size / 4, size + size / 4)
        d.draw(canvas)
    }

    private fun round(b: Bitmap) = picture(b.width) { canvas ->
        canvas.drawCircle(b.width / 2f, b.width / 2f, b.width / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        })
    }

    private fun light(c: Int) = (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /**
     * The icon's shading in one colour of the palette. Which one depends on the icon's own colour, so
     * that apps still differ.
     */
    private fun colorized(b: Bitmap, colors: Palette): Bitmap {
        val px = pixels(b)
        val main = closest(px, colors)
        val dark = blend(main, colors.deep, 0.65f)
        val pale = blend(main, Color.WHITE, 0.85f)
        for (i in px.indices) {
            val t = light(px[i])
            val tone = if (t < 0.5f) blend(dark, main, t * 2) else blend(main, pale, t * 2 - 1)
            // Whatever doesn't reach the edge of the disc gets a dark one behind it.
            px[i] = blend(dark, tone, Color.alpha(px[i]) / 255f)
        }
        return Bitmap.createBitmap(px, b.width, b.height, Bitmap.Config.ARGB_8888)
    }

    /** One of the palette's colours for the icon's usual hue: each gets its own part of the colour wheel. */
    private fun closest(px: IntArray, colors: Palette): Int {
        val hues = FloatArray(HUES.size)
        val hsv = FloatArray(3)
        for (c in px) {
            Color.colorToHSV(c, hsv)
            if (Color.alpha(c) < 128 || hsv[1] < 0.25f || hsv[2] < 0.2f) continue
            hues[HUES.indexOfFirst { hsv[0] < it }] += hsv[1]
        }
        val most = hues.indices.maxBy { hues[it] }
        // Black, white and grey icons.
        if (hues[most] < px.size * 0.03f) return blend(colors.near, colors.deep, 0.35f)
        return when (most) {
            0, 5 -> colors.accent
            1 -> colors.second
            2 -> colors.low
            3 -> colors.near
            else -> blend(colors.accent, colors.deep, 0.35f)
        }
    }

    /** Red, yellow, green, blue, purple, and red again. */
    private val HUES = floatArrayOf(28f, 70f, 170f, 245f, 335f, 361f)

    /** For icons without a single-colour version: whatever stands out from the icon's background. */
    private fun symbol(b: Bitmap): Bitmap {
        val size = b.width
        val px = pixels(b)
        val half = size / 2f
        // The background is the usual colour just inside the edge.
        val edge = ArrayList<Int>()
        for (y in 0 until size) for (x in 0 until size) {
            val r = hypot(x - half, y - half) / half
            if (r in 0.84f..0.92f && Color.alpha(px[y * size + x]) > 200) edge += px[y * size + x]
        }
        fun middle(part: (Int) -> Int) = edge.map(part).sorted()[edge.size / 2]
        // An icon that hardly reaches the edge is a shape of its own, without a background.
        val back = if (edge.size > size) Color.rgb(middle(Color::red), middle(Color::green), middle(Color::blue)) else null
        fun apart(c: Int): Float = if (back == null) 1f else
            (abs(Color.red(c) - Color.red(back)) + abs(Color.green(c) - Color.green(back)) + abs(Color.blue(c) - Color.blue(back))) / 765f
        val inside = px.indices.filter { Color.alpha(px[it]) > 128 && hypot(it % size - half, it / size - half) < 0.84f * half }
        val far = inside.map { apart(px[it]) }.sorted().let { it.getOrElse(it.size * 97 / 100) { 1f } }.coerceAtLeast(0.08f)
        for (i in px.indices) {
            val r = hypot(i % size - half, i / size - half) / half
            val fade = ((0.9f - r) / 0.06f).coerceIn(0f, 1f).let { if (back == null) 1f else it }
            val strength = ((apart(px[i]) / far - 0.12f) / 0.6f).coerceIn(0f, 1f) * fade * Color.alpha(px[i]) / 255f
            px[i] = Color.argb((255 * strength).toInt(), 255, 255, 255)
        }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    private const val SIZE = 88
}
