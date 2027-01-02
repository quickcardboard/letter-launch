package com.quickcardboard.letterlaunch

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

/**
 * Widgets never receive finger movement, so this service finds [PadWidget] on the home screen and
 * keeps an invisible touch surface exactly on top of it while it is showing. It reads the screen
 * only when the home app is in front, and only to look for the widget's own view id.
 */
@SuppressLint("AccessibilityPolicy")
class PadService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { place(findPad()) }
    private lateinit var pad: SearchPad
    private var shownAt: Rect? = null
    private var pausedUntil = 0L
    private var home: String? = null
    private val ticker = ClockWidget.Companion.Ticker()

    override fun onServiceConnected() {
        running = this
        ticker.start(this)
        ClockWidget.refresh(this)
        Apps.refresh(this)
        pad = SearchPad(this).apply {
            onTap = {
                startActivity(Intent(this@PadService, DrawActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            onHold = ::stepAside
            followsCircle = true
        }
        schedule()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED ->
                if (event.packageName == home) { place(null); schedule() }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (event.packageName == home) schedule()
            else -> {
                home = homePackage()
                schedule()
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        running = null
        runCatching { unregisterReceiver(ticker) } // May never have started.
        ClockWidget.refresh(this)
        handler.removeCallbacksAndMessages(null)
        place(null)
        return super.onUnbind(intent)
    }

    /** Lets the launcher have the touches for a while, so the widget can be moved or removed. */
    private fun stepAside() {
        pausedUntil = SystemClock.uptimeMillis() + STEP_ASIDE_MS
        place(null)
        handler.postDelayed(refresh, STEP_ASIDE_MS)
        Toast.makeText(this, R.string.step_aside, Toast.LENGTH_LONG).show()
    }

    private fun schedule() {
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, maxOf(SETTLE_MS, pausedUntil - SystemClock.uptimeMillis()))
    }

    private fun homePackage() = packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName

    private fun findPad(): Rect? {
        val root = rootInActiveWindow ?: return null
        if (home == null) home = homePackage()
        if (root.packageName != home) return null
        val bounds = search(root) ?: return null
        val covered = windows.any { w ->
            w.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && w.id != root.windowId &&
                w.layer > (root.window?.layer ?: 0) &&
                Rect().also(w::getBoundsInScreen).intersect(bounds)
        }
        return bounds.takeUnless { covered }
    }

    private fun search(node: AccessibilityNodeInfo): Rect? {
        if (node.viewIdResourceName == PAD_ID)
            return if (node.isVisibleToUser) Rect().also(node::getBoundsInScreen).takeUnless { it.isEmpty } else null
        for (i in 0 until node.childCount) node.getChild(i)?.let(::search)?.let { return it }
        return null
    }

    private fun place(bounds: Rect?) {
        if (bounds == shownAt) return
        val wm = getSystemService(WindowManager::class.java)
        if (bounds == null) {
            wm.removeView(pad)
            pad.stage?.let(wm::removeView)
            pad.stage = null
            Apps.refresh(this)
        } else {
            // Only a ring larger than the widget needs more room than the widget has.
            if (shownAt == null && Store.get(this).look.ringSize > 100)
                pad.stage = Stage(pad, wholeScreen = true).also { wm.addView(it, stageParams()) }
            size = bounds.width() to bounds.height()
            val params = WindowManager.LayoutParams(
                bounds.width(), bounds.height(), bounds.left, bounds.top,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                title = "LetterLaunchPad"
            }
            if (shownAt == null) wm.addView(pad, params) else wm.updateViewLayout(pad, params)
        }
        shownAt = bounds
    }

    /** All of the screen, but leaving every touch to what is below. */
    private fun stageParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        title = "LetterLaunchStage"
    }

    companion object {
        /** How large the widget was last seen, for previews. */
        var size: Pair<Int, Int>? = null
            private set

        /** For [Action]s, which only the service may do. */
        @SuppressLint("StaticFieldLeak") // Cleared when the service ends.
        var running: PadService? = null
            private set

        private const val PAD_ID = "com.quickcardboard.letterlaunch:id/pad"
        private const val SETTLE_MS = 120L
        private const val STEP_ASIDE_MS = 8_000L
    }
}
