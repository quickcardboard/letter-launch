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
import kotlin.math.hypot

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
    /** Where and since when the finger has been still. */
    private var stillX = 0f
    private var stillY = 0f
    private var stillSince = 0L
    /** The finger rested on a result, so from then on it is choosing and no longer drawing. */
    private var considered = false
    /** What was drawn before the finger set off for a result: the possible extents of the ink. */
    private var guesses: List<List<Stroke>> = emptyList()

    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 0, 0, 0) }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 18 * resources.displayMetrics.scaledDensity
    }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    init {
        onDrawing = { openTop() }
    }

    override fun onInk(strokes: List<Stroke>, unfinished: Boolean) {
        // A new drawing began before the last one could open its app, so let that one go.
        if (openWhenReady) reset()
        if (unfinished && reaching(strokes)) return
        if (!unfinished) {
            picked = null
            guesses = listOf(strokes)
        }
        // T, I and Y end on the way to the bottom, so keep searching but stop moving the ring.
        if (!sinking) surround(strokes)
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

    /** The finger is heading for [Ring.MORE], or is still drawing. */
    private var sinking = false

    /** True while the finger is on its way to a result or on one, when the ring has to hold still. */
    private fun reaching(strokes: List<Stroke>): Boolean {
        val stroke = strokes.last()
        val x = stroke[stroke.size - 2]
        val y = stroke.last()
        if (picked != null && rested()) considered = true
        val density = resources.displayMetrics.density
        if (hypot(x - stillX, y - stillY) > 10 * density) {
            stillX = x
            stillY = y
            stillSince = SystemClock.uptimeMillis()
        }
        // Once choosing, the way from one result to the next isn't ink.
        val under = ring.at(x, y, results.size)
        val choosing = considered || (picked != null && picked != Ring.MORE && under != null)
        val towards = ring.towards(x, y, results.size)
        val reach = if (choosing || towards == null) null
            else Reach.outward(stroke, ring.cx, ring.cy, 16 * density)
        val onMore = under == Ring.MORE && picked == Ring.MORE
        val now = if (choosing || onMore || reach != null) under else null
        sinking = now == Ring.MORE || (reach != null && towards == Ring.MORE)
        if (now == Ring.MORE) postInvalidateDelayed(REST_MS + 20)
        else if (now != null && now != picked) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (now != null && reach != null) guesses = listOf(reach.bend, reach.exit).distinct()
            .map { strokes.dropLast(1) + stroke.copyOf(2 * it) }
        picked = now
        return choosing || (reach != null && !sinking)
    }

    private fun rested() = SystemClock.uptimeMillis() - stillSince > REST_MS

    /** What would open now. Passing over [Ring.MORE] isn't enough, as letters can go there. */
    private fun chosen(): Int? = picked?.takeIf { it != Ring.MORE || considered || rested() }

    override fun onLift(): Boolean {
        val i = chosen()
        if (i != null) choose(i)
        // Looking at a result and then coming back means none of them.
        return i != null || (considered && picked == null)
    }

    private fun choose(i: Int) {
        if (i == Ring.MORE) {
            PickActivity.start(context, guesses)
            onOpened()
        } else {
            Learning.picked(context, results[i].component, guesses)
            open(results[i])
        }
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
                    if (asked >= shownFrom && (picked == null || picked == Ring.MORE) && !considered) {
                        results = found
                        searched = apps.isNotEmpty()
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
        sinking = false
        next = null
        results = emptyList()
        searched = false
        shownFrom = ++version
        search?.let { s -> worker.execute(s::reset) }
        invalidate()
    }

    override fun onDot(x: Float, y: Float): Boolean {
        val i = ring.at(x, y, results.size) ?: return super.onDot(x, y)
        choose(i)
        return false
    }

    override fun onDraw(canvas: Canvas) {
        if (results.isNotEmpty() || searched || chosen() != null) drawResults(canvas)
        super.onDraw(canvas)
    }

    private fun drawResults(canvas: Canvas) {
        val chosen = chosen()
        // The app that would open now has a white edge, and grows under the finger.
        val next = chosen ?: 0
        fun circle(i: Int): Float {
            val size = ring.size(i) * if (i == chosen) 1.25f else 1f
            canvas.drawCircle(ring.x(i), ring.y(i), size / 2 + context.dp(if (i == next) 4 else 3), if (i == next) halo else shade)
            return size / 2
        }
        for (i in minOf(results.size, Ring.COUNT) - 1 downTo 0) {
            val half = circle(i).toInt()
            val x = ring.x(i).toInt()
            val y = ring.y(i).toInt()
            icons.getOrPut(results[i].component) { Apps.icon(context, results[i].component) }?.run {
                setBounds(x - half, y - half, x + half, y + half)
                draw(canvas)
            }
        }
        val half = circle(Ring.MORE)
        dots.color = if (next == Ring.MORE) Color.BLACK else Color.WHITE
        for (d in -1..1) canvas.drawCircle(ring.x(Ring.MORE) + d * half * 0.5f, ring.y(Ring.MORE), half * 0.14f, dots)

        val name = if (next == Ring.MORE) context.getString(R.string.pick_title)
            else results.getOrNull(next)?.label ?: context.getString(R.string.no_match)
        val fitted = TextUtils.ellipsize(name, label, ring.radius * 1.8f, TextUtils.TruncateAt.END).toString()
        val wide = label.measureText(fitted) / 2 + context.dp(16)
        val tall = context.dp(18).toFloat()
        canvas.drawRoundRect(RectF(ring.cx - wide, ring.nameY - tall, ring.cx + wide, ring.nameY + tall), tall, tall, shade)
        canvas.drawText(fitted, ring.cx, ring.nameY - (label.ascent() + label.descent()) / 2, label)
    }

    private companion object { const val REST_MS = 250L }
}
