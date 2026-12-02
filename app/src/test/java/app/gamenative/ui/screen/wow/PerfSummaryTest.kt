package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerfSummaryTest {
    @Test
    fun loadingSeconds_areLeftOutOfTheFpsFigures() {
        val samples = listOf(PerfSample(1, 0f), PerfSample(2, 40f), PerfSample(3, 60f))
        val summary = PerfSummary.of(samples)
        assertEquals(3, summary.seconds)
        assertEquals(2, summary.playedSeconds)
        assertEquals(50f, summary.avgFps, 0.01f)
    }

    @Test
    fun lows_averageTheSlowestSeconds() {
        // 100 seconds at 1..100 FPS: the slowest 1% is the 1 FPS second, the slowest 5% averages 1..5.
        val samples = (1..100).map { PerfSample(it, it.toFloat()) }
        val summary = PerfSummary.of(samples)
        assertEquals(1f, summary.low1Fps, 0.01f)
        assertEquals(3f, summary.low5Fps, 0.01f)
        assertEquals(29f, summary.under30Percent, 0.01f)
    }

    @Test
    fun blocks_splitTheSessionIntoFiveMinutes() {
        val samples = listOf(
            PerfSample(10, 60f, gpuPercent = 90, gpuTempC = 50),
            PerfSample(310, 40f, gpuPercent = 100, gpuTempC = 70),
        )
        val blocks = PerfSummary.of(samples).blocks
        assertEquals(listOf(0, 5), blocks.map { it.startMin })
        assertEquals(listOf(60f, 40f), blocks.map { it.avgFps })
        assertEquals(70, blocks[1].maxGpuTempC)
    }

    @Test
    fun missingReadings_stayEmpty() {
        val sample = PerfSample(sec = 5, fps = 45.25f, fpsLimit = 45)
        assertEquals("5,45.3,45,,,,,,", sample.csvLine())
        assertNull(PerfSummary.of(listOf(sample)).avgGpuPercent)
    }
}
