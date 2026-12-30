package com.quickcardboard.letterlaunch

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real touches on the real pad: 400 x 800, with 56 px rows from y = 8. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class SearchPadTest {
    private lateinit var activity: Activity
    private lateinit var pad: SearchPad

    @Before fun setUp() {
        // Apps opened by one test mustn't change the order in the next.
        Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val packages = shadowOf(activity.packageManager)
        for (name in listOf("Lens", "LinkedIn", "Lyft", "Zoom", "LZ Tool")) {
            val app = ComponentName("app." + name.filter { it.isLetter() }.lowercase(), "Main")
            packages.addOrUpdateActivity(ActivityInfo().apply {
                packageName = app.packageName; this.name = app.className; nonLocalizedLabel = name; exported = true
            })
            packages.addIntentFilterForActivity(app,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        var loaded = false
        Apps.refresh(activity) { loaded = true }
        waitFor { loaded }
        pad = SearchPad(activity)
        activity.setContentView(pad)
        pad.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY))
        pad.layout(0, 0, 400, 800)
    }

    private fun waitFor(ok: () -> Boolean) {
        val until = System.nanoTime() + 5_000_000_000
        while (!ok() && System.nanoTime() < until) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }
    }

    private fun touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        pad.dispatchTouchEvent(MotionEvent.obtain(now, now, action, x, y, 0))
    }

    /** Draws through [points] without lifting, letting the search keep up. */
    private fun down(vararg points: Pair<Int, Int>) {
        touch(MotionEvent.ACTION_DOWN, points[0].first.toFloat(), points[0].second.toFloat())
        slide(*points)
    }

    private fun slide(vararg points: Pair<Int, Int>) {
        for ((a, b) in points.toList().zipWithNext()) for (i in 1..12) {
            touch(MotionEvent.ACTION_MOVE, a.first + (b.first - a.first) * i / 12f, a.second + (b.second - a.second) * i / 12f)
            Thread.sleep(4)
            shadowOf(Looper.getMainLooper()).idle()
        }
        repeat(20) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }
        at = points.last()
    }
    private var at = 0 to 0

    /** Lifts, and returns the package of the app that opened, if any. */
    private fun lift(): String? {
        touch(MotionEvent.ACTION_UP, at.first.toFloat(), at.second.toFloat())
        repeat(40) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }
        return shadowOf(activity).nextStartedActivity?.component?.packageName
    }

    // Finds Lens, Letter Launch (this app), LinkedIn, Lyft and LZ Tool, in that order.
    private val l = arrayOf(150 to 450, 150 to 650, 260 to 650)
    private val lThenZ = l + arrayOf(140 to 450, 270 to 450, 140 to 650, 270 to 650)

    @Test fun `lifting opens the top app at once`() {
        down(*l)
        assertNull(shadowOf(activity).peekNextStartedActivity())
        assertEquals("app.lens", lift())
    }

    @Test fun `letters joined without lifting narrow the search`() {
        down(*lThenZ)
        assertEquals("app.lztool", lift())
    }

    @Test fun `sliding up to a result opens that one`() {
        down(*l)
        slide(260 to 650, 200 to 8 + 2 * 56 + 28)
        assertEquals("app.linkedin", lift())
    }

    @Test fun `an opened app moves up`() {
        down(*l)
        slide(260 to 650, 200 to 8 + 3 * 56 + 28)
        assertEquals("app.lyft", lift())
        var loaded = false
        Apps.refresh(activity) { loaded = true }
        waitFor { loaded }
        down(*l)
        assertEquals("app.lyft", lift())
    }

    @Test fun `the finger can move between results before lifting`() {
        down(*l)
        slide(260 to 650, 200 to 30)
        slide(200 to 30, 210 to 8 + 3 * 56 + 28)
        assertEquals("app.lyft", lift())
    }

    @Test fun `sliding back off the list opens nothing`() {
        down(*l)
        slide(260 to 650, 200 to 60)
        slide(200 to 60, 200 to 500)
        assertNull(lift())
        // And the next drawing starts afresh.
        down(140 to 450, 270 to 450, 140 to 650, 270 to 650)
        assertEquals("app.zoom", lift())
    }

    @Test fun `with a wait, letters can have separate strokes`() {
        Store.get(activity).waitMs = 1000
        try {
            down(*l)
            assertNull(lift())
            down(140 to 450, 270 to 450, 140 to 650, 270 to 650)
            assertNull(lift())
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1100))
            assertEquals("app.lztool", lift())
        } finally {
            Store.get(activity).waitMs = 0
        }
    }

    @Test fun `an upward swipe opens nothing`() {
        down(200 to 700, 205 to 300)
        assertNull(lift())
    }
}
