package app.gamenative.ui.screen.xserver

import android.graphics.RectF
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The drag pad for WoW's radial menu, as the view feeds it (radius 150 px, cells from 1000,1300 to 2100,1900). */
@RunWith(RobolectricTestRunner::class)
class RadialStickPadTest {
    private val cells = RectF(1000f, 1300f, 2100f, 1900f)

    private fun shown() = RadialStickPad().apply { assertTrue(show(cells, 150f)) }

    @Test
    fun takesOnlyTouchesOnTheCells_andNotOnOtherButtons() {
        val pad = RadialStickPad()
        assertFalse(pad.down(0, 1500f, 1500f, onOtherButton = false))
        assertFalse(pad.show(RectF(), 150f))
        pad.show(cells, 150f)
        assertFalse(pad.down(0, 500f, 1500f, onOtherButton = false))
        assertFalse(pad.down(0, 1500f, 1500f, onOtherButton = true))
        assertTrue(pad.down(0, 1500f, 1500f, onOtherButton = false))
        // One finger at a time.
        assertFalse(pad.down(1, 1600f, 1500f, onOtherButton = false))
        assertTrue(pad.owns(0))
        assertFalse(pad.owns(1))
    }

    @Test
    fun aTap_goesThrough_andHidesThePad() {
        val pad = shown()
        pad.down(3, 1500f, 1500f, false)
        assertNull(pad.move(3, 1510f, 1505f))
        assertEquals(RadialStickPad.Release.TAP, pad.up(3))
        assertFalse(pad.shown)
        assertFalse(pad.owns(3))
    }

    @Test
    fun aDragPastHalf_isTheStick_andLettingGoPicks() {
        val pad = shown()
        pad.down(0, 1500f, 1500f, false)
        assertArrayEquals(floatArrayOf(0.2f, 0f), pad.move(0, 1530f, 1500f), 1e-4f)
        assertTrue(pad.dragging)
        // Up is negative y, like the on-screen stick; past a full push it stays at length 1.
        assertArrayEquals(floatArrayOf(0f, -1f), pad.move(0, 1500f, 1200f), 1e-4f)
        assertArrayEquals(floatArrayOf(0.6f, 0.8f), pad.move(0, 1590f, 1620f), 1e-4f)
        assertEquals(RadialStickPad.Release.PICK, pad.up(0))
        assertFalse(pad.shown)
    }

    @Test
    fun aShortDrag_picksNothing_andThePadStays() {
        val pad = shown()
        pad.down(0, 1500f, 1500f, false)
        pad.move(0, 1560f, 1500f) // 0.4 of a push: under the game's 0.5
        assertEquals(RadialStickPad.Release.CANCEL, pad.up(0))
        assertTrue(pad.shown)
        assertEquals(RadialStickPad.Release.NONE, pad.up(0))
    }

    @Test
    fun hideAndCancel_letTheFingerGo() {
        val pad = shown()
        pad.down(0, 1500f, 1500f, false)
        pad.cancelTouch()
        assertTrue(pad.shown)
        assertFalse(pad.owns(0))
        pad.down(1, 1500f, 1500f, false)
        pad.hide()
        assertFalse(pad.shown)
        assertFalse(pad.owns(1))
    }
}
