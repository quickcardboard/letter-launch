package com.quickcardboard.letterlaunch

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Searches apps as you draw and rings the drawing with them. Lifting the finger opens the best match,
 * or the app under the finger after sliding out to it.
 */
@SuppressLint("ViewConstructor")
class SearchPad(context: Context) : InkView(context, { Store.get(context).waitMs }) {
    /** Called after an app opens. */
    var onOpened: () -> Unit = {}

    private val store = Store.get(context)
    private val worker = Executors.newSingleThreadExecutor()
    private var recognizer: Recognizer? = null
    private var search: Search? = null

    private var results: List<SearchApp> = emptyList()
    private var searched = false
    private val icons = HashMap<String, Drawable?>()

    /** Counts changes to the ink, so late answers to old ink are dropped. */
    private var version = 0
    private var busy = false
    private var next: (() -> Unit)? = null
    private var openWhenReady = false

    private var ring = Ring(1, 1, 1f)
    /** The result under the finger. */
    private var picked: Int? = null
    /** When the finger came to rest on a result, and whether it stayed long enough to mean it. */
    private var pickedAt = 0L
    private var considered = false

    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 0, 0, 0) }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 18 * resources.displayMetrics.scaledDensity
    }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    init {
        onDrawing = { openTop() }
    }

    override fun onInk(strokes: List<Stroke>, unfinished: Boolean) {
        // A new drawing began before the last one could open its app, so let that one go.
        if (openWhenReady) reset()
        if (unfinished && reaching(strokes.last())) return
        picked = null
        surround(strokes)
        search(strokes, unfinished)
    }

    private fun surround(strokes: List<Stroke>) {
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (s in strokes) for (i in 1 until s.size step 2) {
            top = minOf(top, s[i])
            bottom = maxOf(bottom, s[i])
        }
        ring = Ring(width, height, resources.displayMetrics.density, (top + bottom) / 2)
    }

    /** True while the finger is on its way to a result or on one, when the ring has to hold still. */
    private fun reaching(stroke: Stroke): Boolean {
        val x = stroke[stroke.size - 2]
        val y = stroke.last()
        val density = resources.displayMetrics.density
        if (picked != null && SystemClock.uptimeMillis() - pickedAt > CONSIDER_MS) considered = true
        // Once choosing, the way from one result to the next isn't ink.
        val under = ring.at(x, y, results.size)
        val choosing = considered || (picked != null && under != null)
        val heading = choosing || (ring.towards(x, y, results.size) != null &&
            Reach.outward(stroke, ring.cx, ring.cy, 16 * density, 8 * density))
        val now = if (heading) under else null
        if (now != null && now != picked) {
            pickedAt = SystemClock.uptimeMillis()
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        picked = now
        return heading
    }

    override fun onLift(): Boolean {
        val i = picked
        if (i != null) open(results[i])
        // Looking at a result and then coming back means none of them.
        return i != null || considered
    }

    private fun search(strokes: List<Stroke>, unfinished: Boolean) {
        val asked = ++version
        val finder = store.recognizer.let { r ->
            search?.takeIf { recognizer === r } ?: Search(r, store.joinedRecognizer).also { recognizer = r; search = it }
        }
        val apps = Apps.all
        val assigned = store.assigned()
        // Only the newest request waits its turn; a finger moves faster than anyone can read.
        next = {
            busy = true
            worker.execute {
                val found = finder.find(strokes, apps, assigned, unfinished)
                post {
                    busy = false
                    if (asked >= shownFrom && picked == null) {
                        results = found
                        searched = true
                        invalidate()
                    }
                    if (openWhenReady && asked == version) openTop() else runNext()
                }
            }
        }
        if (!busy) runNext()
    }

    /** Answers about ink from before this were asked for a drawing that has been cleared. */
    private var shownFrom = 0

    private fun runNext() {
        val job = next ?: return
        next = null
        job()
    }

    /** The finger has been up long enough. The search may still be catching up. */
    private fun openTop() {
        if (busy || next != null) {
            openWhenReady = true
            return
        }
        val top = results.firstOrNull()
        if (top != null) open(top) else Toast.makeText(context, R.string.no_match, Toast.LENGTH_SHORT).show()
        reset()
    }

    private fun open(app: SearchApp) {
        if (Apps.open(context, app.component)) onOpened()
    }

    override fun clear() {
        super.clear()
        // While waiting for the search to finish, its result still has to be opened.
        if (!openWhenReady) reset()
    }

    private fun reset() {
        openWhenReady = false
        picked = null
        considered = false
        next = null
        results = emptyList()
        searched = false
        shownFrom = ++version
        search?.let { s -> worker.execute(s::reset) }
        invalidate()
    }

    override fun onDot(x: Float, y: Float): Boolean {
        val i = ring.at(x, y, results.size) ?: return super.onDot(x, y)
        open(results[i])
        return false
    }

    override fun onDraw(canvas: Canvas) {
        if (results.isNotEmpty() || searched) drawResults(canvas)
        super.onDraw(canvas)
    }

    private fun drawResults(canvas: Canvas) {
        val chosen = picked ?: 0
        for (i in minOf(results.size, Ring.COUNT) - 1 downTo 0) {
            val x = ring.x(i)
            val y = ring.y(i)
            // The app that would open now has a white edge, and grows under the finger.
            val size = ring.size(i) * if (i == picked) 1.25f else 1f
            val edge = context.dp(if (i == chosen) 4 else 3)
            canvas.drawCircle(x, y, size / 2 + edge, if (i == chosen) halo else shade)
            icons.getOrPut(results[i].component) { Apps.icon(context, results[i].component) }?.run {
                val half = (size / 2).toInt()
                setBounds(x.toInt() - half, y.toInt() - half, x.toInt() + half, y.toInt() + half)
                draw(canvas)
            }
        }
        val name = results.getOrNull(chosen)?.label ?: context.getString(R.string.no_match)
        val fitted = TextUtils.ellipsize(name, label, ring.radius * 1.4f, TextUtils.TruncateAt.END).toString()
        val y = minOf(ring.cy + ring.radius, height - context.dp(24).toFloat())
        val half = label.measureText(fitted) / 2 + context.dp(16)
        val tall = context.dp(18).toFloat()
        canvas.drawRoundRect(RectF(ring.cx - half, y - tall, ring.cx + half, y + tall), tall, tall, shade)
        canvas.drawText(fitted, ring.cx, y - (label.ascent() + label.descent()) / 2, label)
    }

    private companion object { const val CONSIDER_MS = 250L }
}
