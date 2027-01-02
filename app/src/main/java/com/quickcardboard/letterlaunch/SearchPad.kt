package com.quickcardboard.letterlaunch

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.widget.Toast
import java.util.concurrent.Executors
import kotlin.math.hypot

/**
 * Searches apps as you draw and rings the drawing with them. Lifting the finger opens the best match,
 * or the app under the finger after sliding out to it.
 *
 * The ring only changes when the finger pauses. While it moves, nothing under it may move or change,
 * as it could be on its way to an app.
 */
@SuppressLint("ViewConstructor")
class SearchPad(context: Context) : InkView(context, { Store.get(context).waitMs }) {
    /** Called after an app opens. */
    var onOpened: () -> Unit = {}

    /** For trying things out: nothing opens and nothing is remembered. */
    var trial = false

    /** Leaves touches outside the circle to what is behind, if there is a circle. */
    var followsCircle = false

    /** Where to draw instead, as the ring may be larger than this. */
    var stage: Stage? = null

    private val store = Store.get(context)
    private val worker = Executors.newSingleThreadExecutor()
    private var recognizer: Recognizer? = null
    private var search: Search? = null

    private var results: List<SearchApp> = emptyList()
    private var searched = false
    /** What would come first if no app had stepped aside. */
    private var best: String? = null

    /** Counts changes to the ink, so late answers to old ink are dropped. */
    private var version = 0
    private var busy = false
    private var next: (() -> Unit)? = null
    private var openWhenReady = false

    private var ring = Ring(1, 1, 1f)
    private var inkY = 0f
    /** The result under the finger. */
    private var picked: Int? = null
    /** Where and since when the finger has been still. */
    private var stillX = 0f
    private var stillY = 0f
    private var stillSince = 0L
    /** How many points of the last stroke there were when the finger last paused; 0 if it hasn't. */
    private var pausedAt = 0
    private var drawing: List<Stroke> = emptyList()
    private val pause = Runnable { onPause() }
    /** The finger rested on a result, so from then on it is choosing and no longer drawing. */
    private var considered = false
    /** What was drawn before the finger set off for a result: the possible extents of the ink. */
    private var guesses: List<List<Stroke>> = emptyList()

    private val painter = RingPainter(context)

    init {
        onDrawing = { openTop() }
    }

    override fun onBegin() {
        if (demo) endDemo.run()
        super.onBegin()
        painter.look = look
        painter.edge = tones().plain
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (followsCircle && Build.VERSION.SDK_INT >= 33)
            rootSurfaceControl?.setTouchableRegion(if (store.showCircle) Circle.region(width, height) else null)
    }

    override fun onInk(strokes: List<Stroke>, unfinished: Boolean) {
        // A new drawing began before the last one could open its app, so let that one go.
        if (openWhenReady) reset()
        if (drawing.isEmpty() && !trial) Retry.begin(context)
        drawing = strokes
        if (unfinished) {
            follow(strokes)
            return
        }
        removeCallbacks(pause)
        picked = null
        guesses = listOf(strokes)
        // Lifting right after a pause opens what the ring showed, without second thoughts.
        if (pausedAt == 0 || !still(strokes.last())) {
            surround(strokes)
            search(strokes)
        }
        pausedAt = 0
    }

    private fun still(s: Stroke) = hypot(s[s.size - 2] - stillX, s.last() - stillY) <= STILL * resources.displayMetrics.density

    /** The finger has stopped for a moment: time to show what the drawing means so far. */
    private fun onPause() {
        if (picked != null || considered || leaving) return
        pausedAt = drawing.last().size / 2
        surround(drawing)
        search(drawing)
    }

    private fun surround(strokes: List<Stroke>) {
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (s in strokes) for (i in 1 until s.size step 2) {
            top = minOf(top, s[i])
            bottom = maxOf(bottom, s[i])
        }
        inkY = (top + bottom) / 2
        placeRing()
    }

    private fun placeRing() {
        ring = Ring(width, height, resources.displayMetrics.density, inkY, look.ringSize / 100f, look.iconSize / 100f, results.size,
            stage?.area(this) ?: RectF(0f, 0f, width.toFloat(), height.toFloat()))
    }

    private var demo = false
    private val endDemo = Runnable { demo = false; reset() }

    /** Shows what the ring looks like for a moment, without any drawing. */
    fun demo() {
        if (drawing.isNotEmpty()) return
        removeCallbacks(endDemo)
        demo = false
        onBegin()
        demo = true
        results = Apps.all.sortedByDescending { it.uses }.take(look.ringCount)
        Icons.load(context, results.map { it.component }, ::invalidate)
        inkY = height / 2f
        placeRing()
        searched = true
        invalidate()
        postDelayed(endDemo, DEMO_MS)
    }

    /** The finger has left the drawing and is most of the way to the ring. */
    private var leaving = false

    /** Works out what the finger is on, and whether it came to choose or is just passing. */
    private fun follow(strokes: List<Stroke>) {
        val stroke = strokes.last()
        val x = stroke[stroke.size - 2]
        val y = stroke.last()
        val density = resources.displayMetrics.density
        if (picked != null && rested()) considered = true
        if (stroke.size <= 2 * pausedAt) pausedAt = 0 // Another stroke.
        if (stillSince == 0L || !still(stroke)) {
            stillX = x
            stillY = y
            stillSince = SystemClock.uptimeMillis()
            removeCallbacks(pause)
            postDelayed(pause, look.pauseMs.toLong())
        }
        // There is nothing to choose until the ring has been shown.
        if (!searched) return

        val under = ring.at(x, y, results.size)
        // Once choosing, the way from one result to the next isn't ink.
        val choosing = considered || (picked != null && (picked!! < Ring.MAX || under == picked))
        val margin = 16 * density
        val reach = if (choosing) null else Reach.outward(stroke, ring.cx, ring.cy, margin)
        // However crooked the way, it counts as sliding out if it left everything drawn by the last pause behind.
        val left = !choosing && pausedAt > 0 && Reach.beyond(stroke, pausedAt - 1, ring.cx, ring.cy, margin)
        leaving = (reach != null || left) && hypot(x - ring.cx, y - ring.cy) > 0.75f * ring.radius &&
            ring.towards(x, y, results.size).let { it != null && it < Ring.MAX }
        val now = if (choosing || reach != null || left) under else null
        if (now == Ring.MORE) postInvalidateDelayed(REST_MS + 20)
        else if (now != null && now != picked) tick()
        if (now != null && (reach != null || left)) {
            val ends = listOfNotNull(reach?.bend, reach?.exit, pausedAt.takeIf { left })
            guesses = ends.distinct().map { strokes.dropLast(1) + stroke.copyOf(2 * it) }
        }
        picked = now
    }

    private fun tick() = when (look.vibration) {
        0 -> false
        1 -> performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        else -> performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun rested() = SystemClock.uptimeMillis() - stillSince > REST_MS

    /** What would open now. Passing over [Ring.MORE] isn't enough, as letters can go there. */
    private fun chosen(): Int? = picked?.takeIf { it != Ring.MORE || considered || rested() }

    override fun onLift(): Boolean {
        val i = chosen()
        if (i != null) choose(i)
        if (i == Ring.CANCEL) return true
        // Looking at a result and then coming back means none of them.
        return i != null || (considered && picked == null)
    }

    private fun choose(i: Int) {
        if (i == Ring.CANCEL || trial) return
        Retry.chosen()
        if (i == Ring.MORE) {
            PickActivity.start(context, guesses, results.firstOrNull()?.component)
            onOpened()
        } else {
            Learning.picked(context, results[i].component, guesses, results.first().component)
            open(results[i])
        }
    }

    private fun search(strokes: List<Stroke>) {
        val asked = ++version
        val finder = store.recognizer.let { r ->
            search?.takeIf { recognizer === r } ?: Search(r, store.joinedRecognizer).also { recognizer = r; search = it }
        }
        val assigned = store.assigned()
        val apps = Apps.forSearch(context, assigned.values)
        // The stroke may still grow, so its readings can't be reused.
        val growing = pausedAt > 0
        next = {
            busy = true
            worker.execute {
                val found = finder.find(strokes, apps, assigned)
                if (growing) finder.reset()
                post {
                    busy = false
                    if (asked >= shownFrom && picked == null && !considered) {
                        results = Retry.order(found).take(look.ringCount)
                        best = found.firstOrNull()?.component
                        searched = apps.isNotEmpty()
                        placeRing()
                        // The ring doesn't wait for icons. Most are at hand anyway.
                        Icons.load(context, results.map { it.component }, ::invalidate)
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
        if (trial) Unit else if (top != null) {
            open(top)
            store.accepted(top.component)
            // Repeating an action soon is normal, such as to turn the flashlight off again.
            if (Action.of(top.component) != null) Retry.reset()
            else Retry.opened(top.component, best, listOf(drawing))
        } else Toast.makeText(context, R.string.no_match, Toast.LENGTH_SHORT).show()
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
        leaving = false
        pausedAt = 0
        stillSince = 0
        drawing = emptyList()
        removeCallbacks(pause)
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

    override fun invalidate() = stage?.invalidate() ?: super.invalidate()

    override fun postInvalidateOnAnimation() = stage?.postInvalidateOnAnimation() ?: super.postInvalidateOnAnimation()

    override fun postInvalidateDelayed(delay: Long) = stage?.postInvalidateDelayed(delay) ?: super.postInvalidateDelayed(delay)

    override fun onDraw(canvas: Canvas) {
        if (stage == null) paint(canvas)
    }

    fun paint(canvas: Canvas) {
        if (painter.draw(canvas, ring, results, chosen(), searched)) postInvalidateOnAnimation()
        super.onDraw(canvas)
    }

    private companion object {
        const val REST_MS = 250L
        const val DEMO_MS = 1_500L
        /** How far the finger may wander, in dp, and still count as having stopped. */
        const val STILL = 10f
    }
}
