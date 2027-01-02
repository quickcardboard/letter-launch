package com.quickcardboard.letterlaunch

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/** Captures ink and reports a drawing once the finger has stayed up for [pauseMs]; 0 means at once. */
@SuppressLint("ViewConstructor")
open class InkView(context: Context, private val pauseMs: () -> Int) : View(context) {
    var onDrawing: (List<Stroke>) -> Unit = {}
    var onTap: () -> Unit = {}
    var onHold: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val slop = 12 * density
    private val done = mutableListOf<Stroke>()
    private var current = mutableListOf<Float>()
    private var pointer = -1
    private var moved = false
    private val trail = InkTrail(density)

    private val finish = Runnable { onDrawing(done.toList()); clear() }
    private val hold = Runnable { clear(); if (look.vibration > 0) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHold() }

    protected var look = Look()
        private set

    /** Whether this sits on something dark, rather than straight on the wallpaper. */
    var onDark = false
    protected fun tones() = Tones.get(context).let { if (onDark) it.dark() else it }

    /** The first touch of a drawing. */
    protected open fun onBegin() {
        look = Store.get(context).look
        trail.look = look
        trail.ink = tones().ink(look)
    }

    /** The ink changed. [unfinished] while the last stroke is still being drawn. */
    protected open fun onInk(strokes: List<Stroke>, unfinished: Boolean) = Unit

    /** The finger lifted after drawing. True if that was dealt with, which clears the ink. */
    protected open fun onLift(): Boolean = false

    /** A touch that didn't move, at [x], [y], with ink on screen. True to keep the drawing. */
    protected open fun onDot(x: Float, y: Float): Boolean = nearInk(x, y)

    open fun clear() {
        removeCallbacks(finish)
        removeCallbacks(hold)
        done.clear()
        current = mutableListOf()
        pointer = -1
        moved = false
        trail.clear()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (trail.draw(canvas)) postInvalidateOnAnimation()
    }

    @SuppressLint("ClickableViewAccessibility") // Drawing has no click equivalent.
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(finish)
                if (done.isEmpty()) onBegin()
                pointer = e.getPointerId(0)
                current = mutableListOf(e.x, e.y)
                moved = false
                if (done.isEmpty()) postDelayed(hold, HOLD_MS)
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointer)
                if (i < 0) return true
                for (h in 0 until e.historySize) add(e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalEventTime(h))
                add(e.getX(i), e.getY(i), e.eventTime)
                if (moved) onInk(done + current.toFloatArray(), unfinished = true)
            }
            MotionEvent.ACTION_UP -> {
                if (pointer < 0) return true
                pointer = -1
                removeCallbacks(hold)
                if (moved && onLift()) {
                    clear()
                } else if (moved) {
                    done += current.toFloatArray()
                    onInk(done.toList(), unfinished = false)
                    finishAfterPause()
                } else if (done.isEmpty()) {
                    clear()
                    onTap()
                } else if (onDot(current[0], current[1])) {
                    finishAfterPause()
                } else clear()
            }
            MotionEvent.ACTION_CANCEL -> clear()
        }
        invalidate()
        return true
    }

    private fun finishAfterPause() {
        val pause = pauseMs()
        if (pause == 0) finish.run() else postDelayed(finish, pause.toLong())
    }

    /** Close enough to be the dot of an i or j rather than a tap somewhere else. */
    private fun nearInk(x: Float, y: Float): Boolean {
        val s = done.last()
        val reach = 60 * density
        return (s.indices step 2).any { hypot(s[it] - x, s[it + 1] - y) < reach }
    }

    private fun add(x: Float, y: Float, time: Long) {
        if (!moved && hypot(x - current[0], y - current[1]) > slop) {
            moved = true
            removeCallbacks(hold)
            trail.begin(current[0], current[1], time)
            for (i in 2 until current.size step 2) trail.add(current[i], current[i + 1], time)
        }
        current += x
        current += y
        if (moved) trail.add(x, y, time)
    }

    private companion object {
        const val HOLD_MS = 600L
    }
}
