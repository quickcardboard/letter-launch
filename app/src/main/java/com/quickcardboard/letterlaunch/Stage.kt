package com.quickcardboard.letterlaunch

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

/**
 * Shows what [pad] draws, including what goes past its edges. It never takes touches, so the pad can
 * have a ring larger than the widget while everything around the widget still works.
 */
@SuppressLint("ViewConstructor")
class Stage(private val pad: SearchPad, private val wholeScreen: Boolean) : View(pad.context) {
    private val here = IntArray(2)
    private val there = IntArray(2)

    /** Where there is room to draw, as seen from the pad; null if that isn't known yet. */
    fun area(pad: View): RectF? {
        if (width == 0 || !isAttachedToWindow) return null
        locate()
        val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
        if (wholeScreen) {
            // A layer over everything isn't told about the bars itself.
            if (Build.VERSION.SDK_INT >= 30) context.getSystemService(WindowManager::class.java).maximumWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let {
                    area.set(it.left.toFloat(), it.top.toFloat(), area.right - it.right, area.bottom - it.bottom)
                }
            else @Suppress("DEPRECATION") rootWindowInsets?.let {
                area.set(it.systemWindowInsetLeft.toFloat(), it.systemWindowInsetTop.toFloat(),
                    area.right - it.systemWindowInsetRight, area.bottom - it.systemWindowInsetBottom)
            }
        }
        area.offset((here[0] - there[0]).toFloat(), (here[1] - there[1]).toFloat())
        // The widget itself is always fine to draw on.
        area.union(0f, 0f, pad.width.toFloat(), pad.height.toFloat())
        return area
    }

    private fun locate() {
        getLocationOnScreen(here)
        pad.getLocationOnScreen(there)
    }

    override fun onDraw(canvas: Canvas) {
        locate()
        canvas.translate((there[0] - here[0]).toFloat(), (there[1] - here[1]).toFloat())
        pad.paint(canvas)
    }
}
