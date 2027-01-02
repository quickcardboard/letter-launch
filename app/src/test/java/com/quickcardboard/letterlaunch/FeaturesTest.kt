package com.quickcardboard.letterlaunch

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.media.AudioManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.TextView
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import org.xmlpull.v1.XmlPullParserFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeaturesTest {
    private lateinit var activity: Activity
    private val store get() = Store.get(activity)

    @Before fun setUp() {
        Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        Tones.forget()
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    private fun add(name: String, out: Boolean = true) = ComponentName("app.$name", "app.$name.Main").also {
        shadowOf(activity.packageManager).addOrUpdateActivity(ActivityInfo().apply {
            packageName = it.packageName; this.name = it.className; nonLocalizedLabel = name; exported = out
        })
        shadowOf(activity.packageManager).addIntentFilterForActivity(it, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private fun refresh() {
        var done = false
        Apps.refresh(activity) { done = true }
        val until = System.nanoTime() + 5_000_000_000
        while (!done && System.nanoTime() < until) { Thread.sleep(5); shadowOf(android.os.Looper.getMainLooper()).idle() }
        assertTrue(done)
    }

    private fun search() = Search(Recognizer(emptyList()), Recognizer(emptyList()))
    private val right = listOf(floatArrayOf(0f, 50f, 100f, 50f))

    @Test fun `a swipe can run an action`() {
        store.assign(Keys.SWIPE_RIGHT, Action.PLAY.id)
        val found = search().find(right, Apps.forSearch(activity, store.assigned().values), store.assigned())
        assertEquals(listOf(Action.PLAY.id), found.map { it.component })
        assertTrue(Apps.open(activity, found[0].component))
        val keys = shadowOf(activity.getSystemService(AudioManager::class.java)).dispatchedMediaKeyEvents
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), keys.map { it.keyCode })
        for (a in Action.entries) assertNotNull(a.name, Apps.icon(activity, a.id))
    }

    @Test fun `an action can be given a swipe from its own list`() {
        val a = Robolectric.buildActivity(GesturesActivity::class.java).setup().get()
        fun tap() {
            val name = all(a.window.decorView).filterIsInstance<TextView>().first { it.text == a.getString(R.string.action_torch) }
            (name.parent as View).performClick()
        }
        fun pick(words: String) {
            val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
            val at = (0 until dialog.listView.adapter.count).first { dialog.listView.adapter.getItem(it) == words }
            shadowOf(dialog.listView).performItemClick(at)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        val swipe = store.label(Keys.SWIPE_RIGHT)
        tap(); pick(swipe)
        assertEquals(Action.TORCH.id, store.appFor(Keys.SWIPE_RIGHT))
        tap(); pick(a.getString(R.string.stop_using, swipe))
        assertNull(store.appFor(Keys.SWIPE_RIGHT))
        tap(); pick(a.getString(R.string.draw_new))
        val key = store.customKeys().single()
        assertEquals(Action.TORCH.id, store.appFor(key))
        assertEquals(key, shadowOf(a).nextStartedActivity.getStringExtra(TeachActivity.KEY))
    }

    @Test fun `an action that needs access says so`() {
        assertFalse(Apps.open(activity, Action.LOCK.id))
        assertEquals(activity.getString(R.string.action_needs_access), ShadowToast.getTextOfLatestToast())
        assertEquals(0f, store.uses(Action.LOCK.id))
    }

    private fun made(intent: Intent) = Shortcut.from(activity, Intent().putExtra(Intent.EXTRA_SHORTCUT_INTENT, intent).putExtra(Intent.EXTRA_SHORTCUT_NAME, "Ana"))

    @Test fun `a shortcut is kept and opens`() {
        val chat = add("chat")
        val id = store.addShortcut(made(Intent("open").setComponent(chat).putExtra("who", "ana").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))!!)
        store.assign(Keys.SWIPE_RIGHT, id)
        assertEquals("Ana", Apps.label(activity, id))
        assertTrue(Apps.open(activity, id))
        val started = shadowOf(activity).nextStartedActivity
        assertEquals(chat, started.component)
        assertEquals("ana", started.getStringExtra("who"))
        assertEquals("nothing extra is granted", Intent.FLAG_ACTIVITY_NEW_TASK, started.flags)
        store.assign(Keys.SWIPE_RIGHT, null)
        assertNull("unused ones are dropped", store.shortcut(id))
    }

    @Test fun `a shortcut can't reach closed parts of this or other apps`() {
        assertNull(made(Intent().setClassName(activity, TeachActivity::class.java.name)))
        assertNull(made(Intent().setComponent(add("closed", out = false))))
        assertNull("only for launchers", Shortcut.from(activity, Intent()))
    }

    @Test fun `hidden apps don't come up, and nicknames do`() {
        val bank = add("Northern").flattenToString()
        val game = add("Zebra").flattenToString()
        store.setNickname(bank, "Bank")
        refresh()
        fun starts() = Apps.forSearch(activity, store.assigned().values).associate { it.component to it.starts }
        assertEquals(listOf("BANK", "NORTHERN"), starts()[bank])
        store.hide(game, true)
        assertFalse(game in starts())
        store.assign(Keys.SWIPE_RIGHT, game)
        assertEquals("only by its gesture", emptyList<String>(), starts()[game])
    }

    @Test fun `icon packs name a picture for each app`() {
        val xml = """<resources><iconback img1="x"/><item component="ComponentInfo{app.chat/app.chat.Main}" drawable="chat"/>
            <item component="ComponentInfo{app.mail/.Main}" drawable="mail"/><item component=":BROWSER" drawable="b"/><item drawable="c"/></resources>"""
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(xml.reader()) }
        assertEquals(mapOf("app.chat/app.chat.Main" to "chat", "app.mail/app.mail.Main" to "mail"), IconPack.parse(parser))
        store.iconPack = "not.installed"
        val app = add("plain").flattenToString()
        assertNotNull("apps keep their own icons", Apps.icon(activity, app))
    }

    @Test fun `a backup brings everything back, and a broken one changes nothing`() {
        val drawing = Recognizer.normalize(listOf(floatArrayOf(0f, 0f, 0f, 100f, 60f, 100f)))!! + 1f
        store.assign("letter:P", "app.phone/Main")
        store.learn("app.phone/Main", drawing)
        store.look = Look.GLOW.copy(ink = Color.RED, names = false)
        store.circleColor = 0x40FF0000
        store.showCircle = true
        store.iconStyle = IconStyle.SINGLE
        store.hide("app.game/Main", true)
        store.countUse("app.phone/Main")
        val saved = store.backup()

        store.assign("letter:P", null)
        store.forgetLearned()
        store.look = Look.BARE
        store.showCircle = false
        store.countUse("app.other/Main")
        for (bad in listOf("", "{}", saved.dropLast(5), saved.replace("\"version\":1", "\"version\":9"), saved.replace("[[", "[[\"x\","))) {
            assertFalse(store.restore(bad))
            assertEquals(Look.BARE, store.look)
        }
        assertTrue(store.restore(saved))
        assertEquals("app.phone/Main", store.appFor("letter:P"))
        assertTrue(store.hasLearned())
        assertEquals(Look.GLOW.copy(ink = Color.RED, names = false), store.look)
        assertEquals(0x40FF0000, store.circleColor)
        assertTrue(store.showCircle && store.isHidden("app.game/Main"))
        assertEquals(IconStyle.SINGLE, store.iconStyle)
        assertEquals(1f, store.uses("app.phone/Main"), 0.01f)
        assertEquals(0f, store.uses("app.other/Main"))
        store.recognizer.match(listOf(floatArrayOf(0f, 0f, 0f, 100f, 60f, 100f)))
    }

    private fun contrast(a: Int, b: Int) = (Color.luminance(a) + 0.05).let { x -> (Color.luminance(b) + 0.05).let { y -> maxOf(x, y) / minOf(x, y) } }

    @Test fun `ink and icons can be read whatever the wallpaper's colours`() {
        val random = Random(5)
        repeat(3000) {
            val (a, b, c) = List(3) { random.nextInt() or (0xFF shl 24) }
            val p = Palette.from(a, b, c)
            assertTrue("icon ${contrast(p.symbol, p.symbolBack)}", contrast(p.symbol, p.symbolBack) >= 4.5)
            assertTrue("dark ink on light", contrast(Tones(true, p).ink(Look.GLOW), Color.rgb(225, 225, 225)) >= 3)
            assertTrue("light ink on dark", contrast(Tones(false, p).ink(Look.GLOW), Color.rgb(30, 30, 30)) >= 4.5)
        }
        assertTrue(contrast(Tones(true, Palette.ALL[0]).ink(Look.SOFT), Color.WHITE) > 10)
        assertEquals(Color.WHITE, Tones(true, Palette.ALL[0]).dark().ink(Look.SOFT))
    }

    @Test fun `only the inside of the circle takes touches`() {
        val r = Circle.region(800, 1200)
        for ((x, y) in listOf(400 to 600, 10 to 600, 790 to 600, 400 to 210)) assertTrue("$x $y", r.contains(x, y))
        for ((x, y) in listOf(5 to 5, 400 to 190, 60 to 300, 795 to 1195)) assertFalse("$x $y", r.contains(x, y))
    }

    @Test fun `every clock shows in the chosen colour and opens the clock app`() {
        val clock = add("clock")
        shadowOf(activity.packageManager).addIntentFilterForActivity(clock, IntentFilter(android.provider.AlarmClock.ACTION_SHOW_ALARMS).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        assertEquals(clock, ClockWidget.opens(activity).component)
        store.clockColor = Color.RED
        store.clockDate = true
        for (style in ClockStyle.entries) {
            store.clockStyle = style
            val frame = android.widget.FrameLayout(activity)
            val view = ClockWidget.views(activity, style, 560, 320).apply(activity, frame)
            val texts = all(view).filterIsInstance<android.widget.TextClock>()
            if (style.drawn) assertTrue("read aloud", ":" in view.findViewById<View>(R.id.picture).contentDescription)
            else assertEquals(View.VISIBLE, view.findViewById<View>(R.id.date).visibility)
            for (t in texts) assertEquals("$style", Color.RED, t.currentTextColor)
            if (style == ClockStyle.HANDS) assertEquals(Color.RED, view.findViewById<android.widget.AnalogClock>(R.id.hands).hourHandTintList!!.defaultColor)
            view.performClick()
            assertEquals("$style", clock, shadowOf(activity).nextStartedActivity.component)
        }
    }

    @Test fun `the time in words`() {
        fun said(h: Int, m: Int) = ClockArt.said(h * 60 + m).let { "${it.first} ${it.second}" }
        assertEquals("ten twenty-four", said(10, 24))
        assertEquals("three forty-five", said(15, 45))
        assertEquals("seven o’clock", said(19, 0))
        assertEquals("twelve oh one", said(0, 1))
        assertEquals("twelve thirty", said(12, 30))
        assertEquals("eleven twelve", said(23, 12))
        assertEquals("every minute has its own words", 720, (0 until 1440).map(ClockArt::said).toSet().size)
    }

    @Test fun `drawn clocks stay inside the widget at every minute`() {
        for (style in ClockStyle.entries.filter { it.drawn }) for ((w, h) in listOf(300 to 150, 150 to 300)) for (minute in 0 until 1440 step if (style == ClockStyle.WORDS) 1 else 7) {
            val b = ClockArt(Color.WHITE, Color.RED, minute % 2 == 0).draw(style, w, h, minute, "WED 30 SEP", 14f)
            val row = IntArray(w); val column = IntArray(h)
            for (y in listOf(0, h - 1)) { b.getPixels(row, 0, w, 0, y, w, 1); assertTrue("$style $minute", row.all { it == 0 }) }
            // A hairline may reach the sides, but not text.
            if (style != ClockStyle.HORIZON) for (x in listOf(0, w - 1)) { b.getPixels(column, 0, 1, x, 0, 1, h); assertTrue("$style $minute", column.all { it == 0 }) }
        }
    }

    @Test fun `a drawn clock is replaced every minute, and never left standing`() {
        val widgets = shadowOf(android.appwidget.AppWidgetManager.getInstance(activity))
        store.clockStyle = ClockStyle.LINE
        val id = widgets.createWidget(ClockWidget::class.java, R.layout.clock_thin)
        fun picture() = widgets.getViewFor(id).findViewById<View>(R.id.picture)
        assertNull("without the service it is a clock that runs by itself", picture())

        val service = Robolectric.buildService(PadService::class.java).create().get()
        PadService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        assertFalse(", " in picture().contentDescription)
        fun later(event: String) {
            activity.sendBroadcast(Intent(event))
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        // The date shows that it was drawn anew.
        store.clockDate = true
        later(Intent.ACTION_TIME_TICK)
        assertTrue(", " in picture().contentDescription)

        val power = shadowOf(activity.getSystemService(android.os.PowerManager::class.java))
        power.setIsInteractive(false)
        store.clockDate = false
        later(Intent.ACTION_TIME_TICK)
        assertTrue("not while the screen is off", ", " in picture().contentDescription)
        power.setIsInteractive(true)
        later(Intent.ACTION_SCREEN_ON)
        assertFalse("but as soon as it is on", ", " in picture().contentDescription)

        service.onUnbind(null)
        assertNull(picture())
    }

    @Test fun `a launcher that adds the clock is told to keep it`() {
        val a = Robolectric.buildActivity(ClockActivity::class.java, Intent().putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 7)).setup().get()
        assertEquals(Activity.RESULT_OK, shadowOf(a).resultCode)
        assertEquals(7, shadowOf(a).resultIntent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
    }

    private fun all(v: View): List<View> = if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } + v else listOf(v)

    @Test fun `every page shows, with all its options`() {
        add("chat")
        store.iconStyle = IconStyle.COLORIZED
        store.assign("letter:F", Action.TORCH.id)
        store.hide("app.chat/app.chat.Main", true)
        refresh()
        for (page in listOf(MainActivity::class.java, LookActivity::class.java, GesturesActivity::class.java, ClockActivity::class.java)) {
            val a = Robolectric.buildActivity(page).setup().get()
            fun texts() = all(a.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            if (page == LookActivity::class.java) {
                all(a.window.decorView).filterIsInstance<Switch>().last().isChecked = true
                all(a.window.decorView).filterIsInstance<Switch>().first().isChecked = true
                assertTrue(store.showCircle)
                assertTrue(a.getString(R.string.circle_color) in texts() && a.getString(R.string.ring_names) in texts())
            }
            if (page == GesturesActivity::class.java) assertTrue("Flashlight" in texts())
            if (page == MainActivity::class.java) assertTrue("chat" in texts())
            assertTrue(texts().none { "%1" in it || "%2" in it })
        }
    }
}
