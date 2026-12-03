package app.gamenative.ui.screen.xserver

import org.junit.Assert.assertEquals
import org.junit.Test

class EdgeStripSizeTest {
    @Test
    fun auto_followsTheGestureArea_butNeverUnder20dp() {
        assertEquals(32f, edgeStripDp(AUTO_EDGE, 32f), 0f)
        assertEquals(20f, edgeStripDp(AUTO_EDGE, 0f), 0f)
    }

    @Test
    fun aSetSize_isUsedAsIs_evenBelowTheAutoMinimum() {
        assertEquals(60f, edgeStripDp(60, 32f), 0f)
        assertEquals(0f, edgeStripDp(0, 32f), 0f)
        assertEquals(8f, edgeStripDp(8, 32f), 0f)
    }

    @Test
    fun aSetSize_staysWithinTheSliderRange() {
        assertEquals(MAX_EDGE_DP.toFloat(), edgeStripDp(999, 32f), 0f)
        assertEquals(0f, edgeStripDp(-5, 32f), 0f)
    }
}
