package com.quickcardboard.letterlaunch

import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/** Choose a design and its colours, and set it as wallpaper. */
class WallpaperActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val saved by lazy { getPreferences(MODE_PRIVATE) }
    private var design = Wallpaper.TIDE
    private var colors = Palette.ALL[0]
    private var wanted = 0

    private lateinit var preview: Preview
    private val designs = mutableListOf<Choice>()
    private val palettes = mutableListOf<Choice>()
    private lateinit var title: TextView
    private val buttons = mutableListOf<Button>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        design = Wallpaper.entries.find { it.name == saved.getString("design", null) } ?: design
        colors = Palette.ALL.getOrNull(saved.getInt("colors", 0)) ?: colors

        val screen = screenSize()
        preview = Preview(this, screen.x.toFloat() / screen.y)
        title = TextView(this).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(16), 0, dp(12))
            addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(title)
            addView(row(Wallpaper.entries.map { d ->
                Choice(context, getString(d.label), dp(14)) { design = d; show() }.also(designs::add)
            }, 48, 84))
            addView(row(Palette.ALL.map { p ->
                Choice(context, getString(p.name), dp(22)) { colors = p; show() }.also(palettes::add)
            }, 44, 44))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), 0)
                for ((text, where) in listOf(
                    R.string.wallpaper_home to WallpaperManager.FLAG_SYSTEM,
                    R.string.wallpaper_both to (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
                )) addView(Button(context).apply { setText(text); setOnClickListener { set(where) } }.also(buttons::add),
                    LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(page) })

        Palette.ALL.forEachIndexed { i, p -> palettes[i].picture = swatch(p) }
        show()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun row(choices: List<Choice>, wide: Int, tall: Int) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(4))
            for (c in choices) addView(c, LinearLayout.LayoutParams(dp(wide), dp(tall)).apply { setMargins(dp(5), dp(4), dp(5), dp(4)) })
        })
    }

    private fun show() {
        saved.edit().putString("design", design.name).putInt("colors", Palette.ALL.indexOf(colors)).apply()
        title.text = getString(R.string.wallpaper_title, getString(design.label), getString(colors.name))
        designs.forEachIndexed { i, c -> c.isSelected = Wallpaper.entries[i] == design }
        palettes.forEachIndexed { i, c -> c.isSelected = Palette.ALL[i] == colors }
        val asked = ++wanted
        val (d, p) = design to colors
        val screen = screenSize()
        worker.execute {
            if (asked != wanted) return@execute
            val big = d.render(screen.x * 2 / 3, screen.y * 2 / 3, p)
            runOnUiThread { if (asked == wanted) preview.show(big) }
            for ((i, w) in Wallpaper.entries.withIndex()) {
                if (asked != wanted) return@execute
                val small = w.render(dp(48), dp(84), p)
                runOnUiThread { if (asked == wanted) designs[i].picture = small }
            }
        }
    }

    private fun set(where: Int) {
        buttons.forEach { it.isEnabled = false }
        val (d, p) = design to colors
        val screen = screenSize()
        worker.execute {
            val done = runCatching {
                WallpaperManager.getInstance(this).setBitmap(d.render(screen.x, screen.y, p), null, true, where)
            }.getOrDefault(0) != 0
            runOnUiThread {
                buttons.forEach { it.isEnabled = true }
                if (done) Store.get(this).let {
                    it.palette = p
                    it.wallpaperId = WallpaperManager.getInstance(this).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                    Tones.forget()
                    ClockWidget.refresh(this)
                }
                Toast.makeText(this, if (done) R.string.wallpaper_done else R.string.wallpaper_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** The whole screen held upright, including what is behind the bars. */
    private fun screenSize(): Point {
        val size = Point()
        @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealSize(size)
        return Point(min(size.x, size.y), max(size.x, size.y))
    }

    private fun swatch(p: Palette): Bitmap {
        val size = dp(44)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(p.mid)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawRect(0f, size / 2f, size / 2f, size.toFloat(), paint.apply { color = p.near })
        canvas.drawRect(size / 2f, size / 2f, size.toFloat(), size.toFloat(), paint.apply { color = p.low })
        canvas.drawCircle(size / 2f, size / 2f, size * 0.17f, paint.apply { color = p.accent })
        return bitmap
    }

    /** A picture to tap, with a ring around it when selected. */
    private class Choice(context: Context, name: String, private val corner: Int, onPick: () -> Unit) : View(context) {
        var picture: Bitmap? = null
            set(value) { field = value; invalidate() }
        private val inner = context.dp(4)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.dp(2).toFloat()
            color = context.getColor(R.color.accent)
        }
        private val clip = android.graphics.Path()
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        init {
            contentDescription = name
            isClickable = true
            isFocusable = true
            setOnClickListener { onPick() }
        }

        override fun setSelected(selected: Boolean) {
            super.setSelected(selected)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val all = RectF(0f, 0f, width.toFloat(), height.toFloat())
            val box = RectF(all).apply { inset(inner.toFloat(), inner.toFloat()) }
            if (isSelected) canvas.drawRoundRect(RectF(all).apply { inset(edge.strokeWidth / 2, edge.strokeWidth / 2) },
                corner.toFloat(), corner.toFloat(), edge)
            val round = (corner - inner).toFloat()
            clip.reset()
            clip.addRoundRect(box, round, round, android.graphics.Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clip)
            picture?.let { canvas.drawBitmap(it, null, box, smooth) }
            canvas.restore()
        }
    }

    /** The wallpaper in the shape of this screen, with a clock and search bar to judge it by. */
    private class Preview(context: Context, private val shape: Float) : View(context) {
        private var old: Bitmap? = null
        private var new: Bitmap? = null
        private var mix = 1f
        private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        init {
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val b = box()
                    outline.setRoundRect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt(), b.width() * 0.08f)
                }
            }
        }

        fun show(bitmap: Bitmap) {
            old = new
            new = bitmap
            android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 250
                addUpdateListener { mix = it.animatedValue as Float; invalidate() }
            }.start()
        }

        private fun box(): RectF {
            val w = min(width.toFloat(), height * shape)
            val h = w / shape
            return RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        }

        override fun onDraw(canvas: Canvas) {
            val b = box()
            picture.alpha = 255
            old?.takeIf { mix < 1 }?.let { canvas.drawBitmap(it, null, b, picture) }
            picture.alpha = (255 * if (old == null) 1f else mix).toInt()
            new?.let { canvas.drawBitmap(it, null, b, picture) }
            val w = b.width()
            val now = Date()
            ink.color = Color.WHITE
            ink.textSize = w * 0.19f
            canvas.drawText(DateFormat.format(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", now).toString(),
                b.centerX(), b.top + w * 0.38f, ink)
            ink.textSize = w * 0.042f
            canvas.drawText(DateFormat.format("EEEE, MMMM d", now).toString(), b.centerX(), b.top + w * 0.46f, ink)
            ink.color = Color.argb(225, 240, 246, 246)
            val bar = RectF(b.left + w * 0.06f, b.bottom - w * 0.25f, b.right - w * 0.06f, b.bottom - w * 0.12f)
            canvas.drawRoundRect(bar, bar.height() / 2, bar.height() / 2, ink)
        }
    }
}
