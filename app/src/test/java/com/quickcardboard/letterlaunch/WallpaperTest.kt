package com.quickcardboard.letterlaunch

import android.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperTest {
    /** White text and ink need at least 4.5:1 against everything from the clock down to the ring. */
    @Test fun `white stays readable on every design and palette`() {
        val worst = HashMap<String, Double>()
        for (design in Wallpaper.entries) for ((n, colors) in Palette.ALL.withIndex()) {
            val b = design.render(108, 240, colors)
            for (y in 0 until 156 step 3) for (x in 0 until 108 step 3) {
                val contrast = 1.05 / (Color.luminance(b.getPixel(x, y)) + 0.05)
                if (contrast < 4.5) worst.merge("$design, palette $n", contrast, ::minOf)
            }
        }
        assertTrue("$worst", worst.isEmpty())
    }

    @Test fun `every part is covered on any screen shape`() {
        for (design in Wallpaper.entries) for ((w, h) in listOf(1080 to 1920, 1080 to 2400, 1600 to 2560, 900 to 2700)) {
            val b = design.render(w / 10, h / 10, Palette.ALL[0])
            for (y in 0 until b.height) for (x in 0 until b.width) assertTrue("$design $w x $h", Color.alpha(b.getPixel(x, y)) == 255)
        }
    }
}
