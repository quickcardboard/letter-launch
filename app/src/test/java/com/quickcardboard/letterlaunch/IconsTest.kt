package com.quickcardboard.letterlaunch

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import java.io.File
import java.util.concurrent.ExecutorService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconsTest {
    private fun disc(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
    /** A disc with a smaller one in the middle. */
    private fun icon(back: Int, front: Int) = LayerDrawable(arrayOf(disc(back), InsetDrawable(disc(front), 28)))

    @Test fun `single colour gives every icon the same two colours`() {
        for (colors in Palette.ALL) for ((back, front) in listOf(Color.RED to Color.WHITE, Color.WHITE to Color.BLUE, Color.BLACK to Color.GREEN)) {
            val b = Icons.draw(icon(back, front), 88, IconStyle.SINGLE, colors)
            assertEquals(colors.symbol, b.getPixel(44, 44))
            assertEquals(colors.symbolBack, b.getPixel(6, 44))
            val contrast = (Color.luminance(colors.symbol) + 0.05) / (Color.luminance(colors.symbolBack) + 0.05)
            assertTrue("$contrast", contrast >= 4.5)
        }
    }

    @Test fun `colorized icons keep apart, and originals stay as they are`() {
        val red = icon(Color.RED, Color.WHITE)
        val blue = icon(Color.BLUE, Color.WHITE)
        for (colors in Palette.ALL) {
            val a = Icons.draw(red, 88, IconStyle.COLORIZED, colors).getPixel(6, 44)
            val b = Icons.draw(blue, 88, IconStyle.COLORIZED, colors).getPixel(6, 44)
            assertTrue(a != b && a != Color.RED)
        }
        assertEquals(Color.RED, Icons.draw(red, 88, IconStyle.ORIGINAL, Palette.ALL[0]).getPixel(6, 44))
    }

    @Test fun `icons are kept in storage until the app or the style changes`() {
        val app = RuntimeEnvironment.getApplication()
        val name = ComponentName("app.red", "Main")
        val id = name.flattenToString()
        fun look(color: Int) = shadowOf(app.packageManager).addActivityIcon(name, disc(color))
        shadowOf(app.packageManager).addOrUpdateActivity(ActivityInfo().apply { packageName = name.packageName; this.name = name.className })
        /** What a fresh start of the app would show. */
        fun restarted(version: String): Int {
            Icons.prepare(app, mapOf(id to "nothing"), emptyList())
            settle()
            Icons.prepare(app, mapOf(id to version), emptyList())
            settle()
            return Icons.get(app, id)!!.getPixel(44, 44)
        }
        fun files() = File(app.cacheDir, "icons").walk().filter { it.isFile }.toList()

        look(Color.RED)
        Icons.prepare(app, mapOf(id to "1"), emptyList())
        settle()
        assertEquals("saved without being asked for", 1, files().size)
        val saved = files().single()

        // Nothing is drawn again while the version is the same.
        look(Color.BLUE)
        Icons::class.java.getDeclaredField("cache").apply { isAccessible = true }.let { (it.get(Icons) as HashMap<*, *>).clear() }
        assertEquals(Color.RED, Icons.get(app, id)!!.getPixel(44, 44))
        assertEquals(Color.BLUE, restarted("2"))
        assertEquals(1, files().size)
        assertTrue(files().single() != saved)

        Store.get(app).iconStyle = IconStyle.SINGLE
        assertTrue(restarted("2") != Color.BLUE)
        assertEquals("the old style is gone", 1, files().size)
    }

    private fun settle() {
        val worker = Icons::class.java.getDeclaredField("worker").apply { isAccessible = true }.get(Icons) as ExecutorService
        worker.submit {}.get()
    }
}
