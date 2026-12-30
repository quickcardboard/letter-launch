package com.quickcardboard.letterlaunch

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Searches apps as you draw and lists them at the top. Lifting the finger opens the first, or the one
 * under the finger after sliding up to the list.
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

    /** The finger has slid into the list. From then on it picks rather than draws. */
    private var picking = false
    private var finger = 0f

    private val row = context.dp(56)
    private val margin = context.dp(16)
    private var topInset = 0
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    init {
        onDrawing = { openTop() }
        setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION") // The replacement needs Android 11.
            topInset = insets.systemWindowInsetTop
            insets
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onInk(strokes: List<Stroke>, unfinished: Boolean) {
        // A new drawing began before the last one could open its app, so let that one go.
        if (openWhenReady) reset()
        val stroke = strokes.last()
        finger = stroke.last()
        if (picking) return invalidate()
        val end = if (unfinished) Reach.drawingEnd(stroke, margin * 2f, margin / 2f) else null
        if (end == null) return search(strokes, unfinished)
        // Sliding up to the list mustn't change what's in it.
        search(strokes.dropLast(1) + stroke.copyOf(2 * end), unfinished = true)
        if (results.isNotEmpty() && finger < listTop() + visibleRows() * row) {
            picking = true
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /** The row under the finger, or null. */
    private fun rowAt(y: Float): Int? =
        ((y - listTop()) / row).takeIf { it >= 0 && it < visibleRows() }?.toInt()

    override fun onLift(): Boolean {
        if (!picking) return false
        rowAt(finger)?.let { open(results[it]) } // Sliding back out of the list cancels.
        return true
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
                    if (asked >= shownFrom && !picking) {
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
        picking = false
        next = null
        results = emptyList()
        searched = false
        shownFrom = ++version
        search?.let { s -> worker.execute(s::reset) }
        invalidate()
    }

    override fun onDot(x: Float, y: Float): Boolean {
        val i = rowAt(y) ?: return super.onDot(x, y)
        open(results[i])
        return false
    }

    private fun listTop() = topInset + margin / 2
    private fun visibleRows() = minOf(results.size, MAX_ROWS, maxOf(1, height * 2 / 5 / row))

    override fun onDraw(canvas: Canvas) {
        if (results.isNotEmpty() || searched) drawResults(canvas)
        super.onDraw(canvas)
    }

    private fun drawResults(canvas: Canvas) {
        val top = listTop().toFloat()
        val rows = visibleRows()
        val left = margin / 2f
        val right = width - margin / 2f
        val round = context.dp(20).toFloat()
        canvas.drawRoundRect(RectF(left, top, right, top + maxOf(1, rows) * row), round, round, shade)
        if (rows == 0) {
            drawLabel(canvas, context.getString(R.string.no_match), left + margin, top, right, first = false)
            return
        }
        // The app that would open now stands out.
        val chosen = if (picking) rowAt(finger) else 0
        if (chosen != null) {
            shade.alpha = 110
            val y = top + chosen * row
            canvas.drawRoundRect(RectF(left, y, right, y + row), round, round, shade)
            shade.alpha = 150
        }
        val size = context.dp(36)
        for (i in 0 until rows) {
            val y = top + i * row
            val x = (left + margin).toInt()
            icons.getOrPut(results[i].component) { Apps.icon(context, results[i].component) }?.run {
                val inset = (row - size) / 2
                setBounds(x, y.toInt() + inset, x + size, y.toInt() + inset + size)
                draw(canvas)
            }
            drawLabel(canvas, results[i].label, x + size + margin.toFloat(), y, right, first = i == chosen)
        }
    }

    private fun drawLabel(canvas: Canvas, text: String, x: Float, y: Float, right: Float, first: Boolean) {
        label.textSize = (if (first) 20 else 16) * resources.displayMetrics.scaledDensity
        label.isFakeBoldText = first
        val fitted = TextUtils.ellipsize(text, label, right - x - margin, TextUtils.TruncateAt.END)
        canvas.drawText(fitted.toString(), x, y + row / 2f - (label.ascent() + label.descent()) / 2, label)
    }

    private companion object { const val MAX_ROWS = 5 }
}
