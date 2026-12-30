package com.quickcardboard.letterlaunch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReachTest {
    /** Points every 10 px or so through [xy]. */
    private fun ink(vararg xy: Int): Stroke {
        val out = mutableListOf(xy[0].toFloat(), xy[1].toFloat())
        for (i in 2 until xy.size step 2) for (k in 1..20) {
            out += xy[i - 2] + (xy[i] - xy[i - 2]) * k / 20f
            out += xy[i - 1] + (xy[i + 1] - xy[i - 1]) * k / 20f
        }
        return out.toFloatArray()
    }
    private fun end(s: Stroke) = Reach.drawingEnd(s, margin = 32f, wobble = 8f)

    @Test fun `leaving the top of the ink is a reach`() {
        val s = ink(100, 400, 100, 600, 200, 600, 200, 100)
        val end = end(s)!!
        assertEquals("cut where the finger passed the top of the L", 400f, s[2 * end + 1], 30f)
    }

    @Test fun `drawing within the letter is not`() {
        assertNull("U", end(ink(100, 400, 120, 600, 180, 600, 200, 390)))
        assertNull("first stroke of an N", end(ink(100, 600, 100, 100)))
        assertNull("coming back down", end(ink(100, 400, 100, 600, 200, 100, 200, 300)))
    }
}
