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

    @Test
    fun moving_keepsTheWidth_andStopsAtTheScreenSides() {
        assertEquals(0.3f to 0.7f, moveSpan(0.2f, 0.6f, 0.1f).round())
        assertEquals(0.6f to 1f, moveSpan(0.2f, 0.6f, 0.9f).round())
        assertEquals(0f to 0.4f, moveSpan(0.2f, 0.6f, -0.9f).round())
    }

    @Test
    fun stretching_neverLeavesTheScreen_orGoesNarrowerThanTheMinimum() {
        assertEquals(0f, stretchLeft(0.2f, 0.6f, -0.5f), 1e-4f)
        assertEquals(0.5f, stretchLeft(0.2f, 0.6f, 0.9f), 1e-4f)
        assertEquals(1f, stretchRight(0.2f, 0.6f, 0.9f), 1e-4f)
        assertEquals(0.3f, stretchRight(0.2f, 0.6f, -0.9f), 1e-4f)
    }

    private fun Pair<Float, Float>.round() = (Math.round(first * 1000) / 1000f) to (Math.round(second * 1000) / 1000f)
}
