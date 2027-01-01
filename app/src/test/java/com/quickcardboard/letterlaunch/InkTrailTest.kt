package com.quickcardboard.letterlaunch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InkTrailTest {
    private val trail = InkTrail(2f)

    private fun frame(): Pair<Bitmap, Boolean> {
        val b = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        return b to trail.draw(Canvas(b))
    }

    @Test fun `ink fades from its oldest end and then is gone`() {
        trail.begin(20f, 50f, SystemClock.uptimeMillis())
        for (x in 25..380 step 5) { SystemClock.sleep(12); trail.add(x.toFloat(), 50f, SystemClock.uptimeMillis()) }
        val (b, more) = frame()
        val along = listOf(60, 150, 250, 370).map { Color.alpha(b.getPixel(it, 50)) }
        assertTrue("$along", along == along.sorted() && along.first() < 150 && along.last() > 220)
        assertEquals("soft edge", true, Color.alpha(b.getPixel(370, 50 + 5)) in 1..200)
        assertTrue(more)
        SystemClock.sleep(1300)
        val (empty, later) = frame()
        assertFalse(later)
        assertEquals(0, Color.alpha(empty.getPixel(370, 50)))
    }

    @Test fun `very long drawings are fine`() {
        trail.begin(0f, 0f, SystemClock.uptimeMillis())
        for (i in 1..20000) trail.add((i * 37 % 400).toFloat(), (i * 23 % 100).toFloat(), SystemClock.uptimeMillis())
        assertTrue(frame().second)
    }
}
