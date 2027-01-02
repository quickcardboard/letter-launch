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

/** Real touches on the real pad: 400 x 800, so the ring is centred on (200, 400). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class SearchPadTest {
    private lateinit var activity: Activity
    private lateinit var pad: SearchPad

    @Before fun setUp() {
        // Apps opened by one test mustn't change the order in the next.
        Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        Retry.reset()
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val packages = shadowOf(activity.packageManager)
        for (name in listOf("Lens", "Letterbox", "LinkedIn", "Lyft", "Zoom", "LZ Pro", "Uber", "TikTok", "Calculator")) {
            val app = ComponentName("app." + name.filter { it.isLetter() }.lowercase(), "Main")
            packages.addOrUpdateActivity(ActivityInfo().apply {
                packageName = app.packageName; this.name = app.className; nonLocalizedLabel = name; exported = true
            })
            packages.addIntentFilterForActivity(app,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        refresh()
        pad = SearchPad(activity)
        activity.setContentView(pad)
        pad.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY))
        pad.layout(0, 0, 400, 800)
    }

    private fun refresh() {
        var loaded = false
        Apps.refresh(activity) { loaded = true }
        waitFor { loaded }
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
        look()
    }

    /** Pauses just long enough for the ring to appear. */
    private fun look() {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(160))
        repeat(20) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }
    }

    /** The apps in the ring, as the user sees them. */
    private fun shown(): List<String> {
        val f = SearchPad::class.java.getDeclaredField("results").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") return (f.get(pad) as List<SearchApp>).map { it.label }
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

    // Finds Lens, Letterbox, LinkedIn, Lyft and LZ Pro, in that order.
    private val l = arrayOf(160 to 330, 160 to 470, 240 to 470)
    private val z = arrayOf(150 to 330, 245 to 330, 150 to 470, 245 to 470)
    private val lThenZ = l + z
    private val ring = Ring(400, 800, 1f)
    private fun spot(i: Int) = ring.x(i).toInt() to ring.y(i).toInt()

    @Test fun `lifting opens the top app at once`() {
        down(*l)
        assertNull(shadowOf(activity).peekNextStartedActivity())
        assertEquals("app.lens", lift())
    }

    @Test fun `letters joined without lifting narrow the search`() {
        down(*lThenZ)
        assertEquals("app.lzpro", lift())
    }

    @Test fun `sliding out to a result opens that one`() {
        val expected = listOf("app.lens", "app.letterbox", "app.linkedin", "app.lyft", "app.lzpro")
        for ((i, app) in expected.withIndex()) {
            setUp()
            down(*l)
            slide(at, spot(i))
            assertEquals(app, lift())
        }
    }

    @Test fun `an opened app moves to the top`() {
        down(*l)
        slide(at, spot(3))
        assertEquals("app.lyft", lift())
        refresh()
        down(*l)
        assertEquals("app.lyft", lift())
    }

    @Test fun `the finger can move between results before lifting`() {
        down(*l)
        slide(at, spot(3))
        slide(at, spot(1))
        slide(at, spot(0))
        slide(at, spot(2))
        assertEquals("app.linkedin", lift())
    }

    @Test fun `the finger can cross the ring to another result after resting`() {
        down(*l)
        slide(at, spot(3))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        slide(at, spot(4))
        assertEquals("app.lzpro", lift())
    }

    @Test fun `resting on a result and coming back opens nothing`() {
        down(*l)
        slide(at, spot(3))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        slide(at, 200 to 400)
        assertNull(lift())
        // And the next drawing starts afresh.
        down(*z)
        assertEquals("app.zoom", lift())
    }

    @Test fun `the ring follows a drawing made higher up`() {
        val up = l.map { (x, y) -> x to y - 150 }.toTypedArray()
        val moved = Ring(400, 800, 1f, inkY = 250f)
        down(*up)
        slide(at, moved.x(2).toInt() to moved.y(2).toInt())
        assertEquals("app.linkedin", lift())
    }

    @Test fun `an upstroke at the end is part of the letter`() {
        down(150 to 330, 152 to 430, 170 to 465, 200 to 475, 230 to 465, 248 to 430, 250 to 330)
        assertEquals("app.uber", lift())
    }

    @Test fun `a wide letter can cross the ring`() {
        down(60 to 300, 345 to 300, 60 to 500, 345 to 520)
        assertEquals("app.zoom", lift())
    }

    @Test fun `with a wait, letters can have separate strokes`() {
        Store.get(activity).waitMs = 1000
        try {
            down(*l)
            assertNull(lift())
            down(*z)
            assertNull(lift())
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1100))
            assertEquals("app.lzpro", lift())
        } finally {
            Store.get(activity).waitMs = 0
        }
    }

    @Test fun `an upward swipe opens nothing`() {
        down(200 to 700, 205 to 300)
        assertNull(lift())
    }

    // A plus without lifting: down, up to the left, and across.
    private val plus = arrayOf(200 to 335, 200 to 465, 135 to 400, 265 to 400)
    private fun rest() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))

    @Test fun `a shape can be taught by choosing its app`() {
        repeat(30) { Store.get(activity).countUse("app.tiktok/Main") }
        refresh()
        down(*plus)
        slide(at, spot(Ring.MORE))
        rest()
        assertEquals(activity.packageName, lift())
        // The list of all apps, answered with Calculator.
        val picker = Robolectric.buildActivity(PickActivity::class.java).setup().get()
        waitFor { org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog() != null }
        val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        val list = find(dialog.window!!.decorView)!!
        val row = (0 until list.adapter.count).first { (list.adapter.getItem(it) as SearchApp).label == "Calculator" }
        list.performItemClick(null, row, 0)
        assertEquals("app.calculator", shadowOf(picker).nextStartedActivity.component!!.packageName)
        waitFor { Store.get(activity).hasLearned() }

        down(*plus.map { (x, y) -> x + 6 to y + 10 }.toTypedArray())
        assertEquals("beats an app used far more", "app.calculator", lift())
        down(*l)
        assertEquals("other drawings are unaffected", "app.lens", lift())
    }

    private fun find(v: android.view.View): android.widget.ListView? = v as? android.widget.ListView
        ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    @Test fun `picking another app for a clear letter teaches nothing`() {
        down(*l)
        slide(at, spot(3))
        assertEquals("app.lyft", lift())
        Thread.sleep(300)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, Store.get(activity).hasLearned())
    }

    @Test fun `a long letter ending at the bottom is still a letter`() {
        // T: the bar, back to its middle, and a stem that runs right over the dots.
        down(130 to 300, 270 to 300, 200 to 300, 200 to 330)
        slide(at, 200 to 500)
        assertEquals("app.tiktok", lift())
    }

    @Test fun `large letters drawn slowly are not mistaken for choosing`() {
        for (tall in 200..360 step 40) {
            setUp()
            val c = (-45 downTo -315 step 15).map { Math.toRadians(it.toDouble()) }
                .map { 200 + (110 * Math.cos(it)).toInt() to 400 + (tall / 2 * Math.sin(it)).toInt() }
            touch(MotionEvent.ACTION_DOWN, c[0].first.toFloat(), c[0].second.toFloat())
            for ((x, y) in c) {
                touch(MotionEvent.ACTION_MOVE, x.toFloat(), y.toFloat())
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            }
            at = c.last()
            rest() // A look at the ring before lifting.
            assertEquals("$tall tall", "app.calculator", lift())
        }
    }

    @Test fun `a slip while lifting from the dots still offers every app`() {
        down(*l)
        slide(at, spot(Ring.MORE))
        rest()
        slide(at, at.first to 600)
        assertEquals(activity.packageName, lift())
    }

    @Test fun `the ring never changes while the finger moves to an app`() {
        for (target in 0..4) {
            setUp()
            down(*l)
            val ring0 = shown()
            assertEquals(5, ring0.size)
            // A hurried, crooked way out, in small steps.
            val (x0, y0) = at
            val (x1, y1) = spot(target)
            for (i in 1..30) {
                val t = i / 30f
                val bow = 35 * Math.sin(Math.PI * t).toFloat()
                touch(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * t + bow, y0 + (y1 - y0) * t + bow / 2)
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(12))
                Thread.sleep(3)
                assertEquals("target $target, step $i", ring0, shown())
            }
            at = spot(target)
            rest()
            assertEquals(ring0, shown())
            touch(MotionEvent.ACTION_MOVE, x1 + 4f, y1 + 3f)
            lift()
        }
    }

    @Test fun `a crooked slide opens the app it ends on`() {
        down(*l)
        slide(at, 290 to 440, 262 to 380, 300 to 330, spot(1))
        assertEquals("app.letterbox", lift())
    }

    @Test fun `lifting after a pause opens what the ring showed`() {
        for (letter in listOf(l, z, plus)) {
            setUp()
            down(*letter)
            val top = shown().firstOrNull()
            touch(MotionEvent.ACTION_MOVE, at.first + 7f, at.second - 5f) // A slip of the finger.
            assertEquals(top?.let { "app." + it.filter(Char::isLetter).lowercase() }, lift())
        }
    }

    @Test fun `after a pause the drawing can go on`() {
        down(*l)
        assertEquals("Lens", shown().first())
        slide(at, *z)
        look()
        assertEquals("LZ Pro", shown().first())
        assertEquals("app.lzpro", lift())
    }

    @Test fun `lifting on the cross opens nothing`() {
        down(*l)
        slide(at, spot(Ring.CANCEL))
        assertNull(lift())
        down(*z)
        assertEquals("app.zoom", lift())
    }

    @Test fun `the ring comes to rest and goes away`() {
        down(*l)
        val painter = RingPainter(activity)
        val canvas = android.graphics.Canvas(android.graphics.Bitmap.createBitmap(400, 800, android.graphics.Bitmap.Config.ARGB_8888))
        fun frames(visible: Boolean): Int {
            var n = 0
            while (painter.draw(canvas, ring, Apps.all.take(5), null, visible) && n < 200) {
                n++
                SystemClock.sleep(16)
            }
            return n
        }
        val (a, b) = frames(true) to frames(false)
        assertEquals("in $a frames, out $b", true, a in 10..50 && b in 5..40)
    }

    @Test fun `an app that opened by mistake steps aside`() {
        fun wait(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(seconds))
        val lens = Apps.all.first { it.label == "Lens" }.component
        down(*l)
        assertEquals("app.lens", lift())
        assertEquals(1f, Store.get(activity).uses(lens), 0.01f)
        wait(3)
        down(*l)
        assertEquals(0f, Store.get(activity).uses(lens), 0.01f)
        assertEquals("Lens last", "Lens", shown().last())
        assertEquals("app.letterbox", lift())
        wait(3)
        down(*l)
        assertEquals("nor the second one", "app.linkedin", lift())
        // Staying there means it was right, and everything is back to normal.
        wait(20)
        refresh()
        down(*l)
        assertEquals("app.linkedin", lift())
        wait(20)
        down(*l)
        assertEquals(5, shown().size)
        assertEquals("LinkedIn", shown().first())
    }

    @Test fun `the right app on the second try is remembered`() {
        Retry.opened("app.zoom/Main", "app.zoom/Main", emptyList())
        Retry.begin(activity)
        Retry.opened("app.lens/Main", "app.zoom/Main", listOf(listOf(floatArrayOf(0f, 0f, 0f, 50f, 0f, 100f, 60f, 100f))))
        assertEquals(false, Store.get(activity).hasLearned())
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(20))
        Retry.begin(activity)
        waitFor { Store.get(activity).hasLearned() }
        assertEquals(true, Store.get(activity).hasLearned())
    }

    @Test fun `the same first letter takes two picks in a row, and the latest choice wins`() {
        val store = Store.get(activity)
        assertEquals(false, store.pickedAgain("b", "a"))
        store.accepted("a")
        assertEquals(false, store.pickedAgain("b", "a"))
        assertEquals(false, store.pickedAgain("c", "a"))
        assertEquals(false, store.pickedAgain("b", "a"))
        assertEquals(true, store.pickedAgain("b", "a"))
        val shape = Recognizer.normalize(listOf(floatArrayOf(0f, 0f, 0f, 50f, 0f, 100f, 60f, 100f)))!! + 1f
        val other = Recognizer.normalize(listOf(floatArrayOf(0f, 0f, 80f, 0f, 0f, 90f, 80f, 90f)))!! + 1f
        store.learn("a", shape)
        store.learn("a", other)
        store.learn("b", shape)
        val prefs = activity.getSharedPreferences("letterlaunch", 0)
        assertEquals("only the other shape is left", 1, org.json.JSONArray(prefs.getString("learned/a", "[]")).length())
        assertEquals(1, org.json.JSONArray(prefs.getString("learned/b", "[]")).length())
    }

    @Test fun `the look decides how many apps and how long to pause`() {
        Store.get(activity).look = Look(ringCount = 2, pauseMs = 600)
        try {
            down(*l)
            assertEquals("not yet", 0, shown().size)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
            look()
            assertEquals(listOf("Lens", "Letterbox"), shown())
            slide(at, spot(1))
            assertEquals("app.letterbox", lift())
        } finally {
            Store.get(activity).look = Look.SOFT
        }
    }

    @Test fun `trying things out opens nothing`() {
        pad.trial = true
        down(*l)
        assertEquals(5, shown().size)
        assertNull(lift())
        down(*l)
        slide(at, spot(2))
        assertNull(lift())
        assertEquals(false, Store.get(activity).hasLearned())
    }

    @Test fun `an action can be repeated at once`() {
        val store = Store.get(activity)
        store.assign("letter:L", Action.NEXT.id)
        try {
            val audio = shadowOf(activity.getSystemService(android.media.AudioManager::class.java))
            for (n in 1..3) {
                down(*l)
                assertNull(lift())
                assertEquals(2 * n, audio.dispatchedMediaKeyEvents.size)
            }
        } finally {
            store.assign("letter:L", null)
        }
    }

    @Test fun `only the latest drawings are kept`() {
        val store = Store.get(activity)
        val shape = Recognizer.normalize(listOf(floatArrayOf(0f, 0f, 50f, 90f, 100f, 0f)))!! + 1f
        repeat(9) { store.learn("app.zoom/Main", shape) }
        val saved = activity.getSharedPreferences("letterlaunch", 0).getString("learned/app.zoom/Main", "[]")
        assertEquals(5, org.json.JSONArray(saved).length())
        store.forgetLearned()
        assertEquals(false, store.hasLearned())
    }
}
