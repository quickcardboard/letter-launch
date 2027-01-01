package com.quickcardboard.letterlaunch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReachTest {
    private fun ink(vararg xy: Int): Stroke {
        val out = mutableListOf(xy[0].toFloat(), xy[1].toFloat())
        for (i in 2 until xy.size step 2) for (k in 1..20) {
            out += xy[i - 2] + (xy[i] - xy[i - 2]) * k / 20f
            out += xy[i - 1] + (xy[i + 1] - xy[i - 1]) * k / 20f
        }
        return out.toFloatArray()
    }
    private fun outward(s: Stroke) = Reach.outward(s, 200f, 400f, margin = 16f) != null

    @Test fun `leaving the ink behind is a reach`() {
        assertTrue("L then up", outward(ink(160, 330, 160, 470, 240, 470, 200, 260)))
        assertTrue("L then right", outward(ink(160, 330, 160, 470, 240, 470, 340, 390)))
    }

    @Test fun `both guesses at the end of the drawing are found`() {
        // An L, whose foot turns into the slide, and a U, whose last upstroke carries on into it.
        val l = Reach.outward(ink(160, 330, 160, 470, 240, 470, 240, 250), 200f, 400f, 16f)!!
        assertEquals("after the foot", 41, l.bend, 4)
        val u = Reach.outward(ink(150, 330, 160, 470, 240, 470, 250, 330, 262, 160), 200f, 400f, 16f)!!
        assertEquals("before the upstroke", 41, u.bend, 4)
        assertTrue("after most of the upstroke", u.exit in 52..66)
    }
    private fun assertEquals(what: String, want: Int, got: Int, slack: Int) =
        assertTrue("$what: $got", got in want - slack..want + slack)

    @Test fun `staying within the ink is not`() {
        assertFalse("a single line out", outward(ink(210, 390, 330, 300)))
        assertFalse("a long I", outward(ink(200, 300, 201, 560)))
        assertFalse("coming back", outward(ink(160, 330, 160, 470, 240, 470, 200, 260, 200, 380)))
    }

    @Test fun `ring is largest at the top and shrinks down the sides`() {
        val ring = Ring(400, 800, 1f)
        assertEquals(200f, ring.x(0), 0.5f)
        for (i in 1 until Ring.COUNT) {
            assertTrue(ring.size(i) < ring.size(i - 1))
            if (i > 1) assertTrue(ring.y(i) >= ring.y(i - 1) - 0.5f)
        }
        for (i in 0 until Ring.COUNT) assertEquals(i, ring.at(ring.x(i), ring.y(i), Ring.COUNT))
        // It follows the ink, but only as far as it fits.
        assertEquals(320f, Ring(400, 800, 1f, inkY = 320f).cy, 0.5f)
        val high = Ring(400, 800, 1f, inkY = 0f)
        assertEquals(52f, high.y(0) - high.size(0) / 2, 1f)
        assertNull("inside", ring.at(200f, 360f, Ring.COUNT))
        assertEquals(Ring.MORE, ring.at(ring.x(Ring.MORE), 560f, 0))
        assertEquals(Ring.CANCEL, ring.at(ring.x(Ring.CANCEL), 560f, 0))
        assertNull("the gap between them", ring.at(200f, 560f, 0))
        assertNull("no such result", ring.at(ring.x(3), ring.y(3), 1))
    }
}
