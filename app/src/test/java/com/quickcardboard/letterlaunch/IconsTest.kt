package com.quickcardboard.letterlaunch

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
}
