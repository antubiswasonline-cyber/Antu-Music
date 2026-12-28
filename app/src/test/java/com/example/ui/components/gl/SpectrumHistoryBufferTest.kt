package com.example.ui.components.gl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumHistoryBufferTest {

    @Test
    fun `smooth attack and decay ballistics respond faster on rise than fall`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 8, historyRows = 16)
        val high = FloatArray(8) { 1f }
        val zero = FloatArray(8) { 0f }

        buffer.step(high, -3f, -6f, -12f, -15f, dtSeconds = 0.016f)
        val afterAttack = buffer.smoothed[0]
        assertTrue("Attack should jump meaningfully above zero", afterAttack > 0.25f)

        // Drive close to 1.0 then drop to 0
        repeat(20) {
            buffer.step(high, -3f, -6f, -12f, -15f, dtSeconds = 0.016f)
        }
        val peakVal = buffer.smoothed[0]
        assertTrue("Should converge near 1.0", peakVal > 0.95f)

        buffer.step(zero, -60f, -60f, -60f, -60f, dtSeconds = 0.016f)
        val dropAmount = peakVal - buffer.smoothed[0]
        assertTrue("Decay should be slower than attack", dropAmount < afterAttack)
    }

    @Test
    fun `peak hold hangs before falling smoothly under gravity`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 8)
        val impulse = FloatArray(4) { 0.9f }
        val silence = FloatArray(4) { 0f }

        repeat(15) {
            buffer.step(impulse, -2f, -2f, -10f, -10f, dtSeconds = 0.016f)
        }
        val capturedPeak = buffer.peaks[0]
        assertTrue("Peak cap should capture impulse", capturedPeak > 0.85f)

        // Wait less than PEAK_HOLD_SECONDS (0.42s): e.g., 0.20s
        repeat(10) {
            buffer.step(silence, -60f, -60f, -60f, -60f, dtSeconds = 0.02f)
        }
        assertEquals("Peak cap should hang during hold period", capturedPeak, buffer.peaks[0], 0.001f)
        assertTrue("Smoothed bar should already have decayed", buffer.smoothed[0] < capturedPeak * 0.5f)

        // Advance past hang time so gravity drops the cap
        repeat(20) {
            buffer.step(silence, -60f, -60f, -60f, -60f, dtSeconds = 0.03f)
        }
        assertTrue("Peak cap should fall after hold expires", buffer.peaks[0] < capturedPeak)
    }

    @Test
    fun `waterfall shifts newest row to top and preserves prior rows downward`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 4)
        buffer.smoothed[0] = 0.5f
        buffer.smoothed[1] = 1.0f
        buffer.pushWaterfallRow()

        val firstRow0 = buffer.waterfallBytes[0].toInt() and 0xFF
        val firstRow1 = buffer.waterfallBytes[1].toInt() and 0xFF
        assertTrue("Expected ~127 for 0.5f, got $firstRow0", firstRow0 in 126..128)
        assertEquals(255, firstRow1)

        // Push a second distinct frame
        buffer.smoothed[0] = 0.2f
        buffer.smoothed[1] = 0.0f
        buffer.pushWaterfallRow()

        assertTrue("Row 0 should hold new value", (buffer.waterfallBytes[0].toInt() and 0xFF) in 50..52)
        assertEquals("Row 0 band 1 should be 0", 0, buffer.waterfallBytes[1].toInt() and 0xFF)
        assertTrue("Row 1 should hold shifted prior value", (buffer.waterfallBytes[4].toInt() and 0xFF) in 126..128)
        assertEquals("Row 1 band 1 should hold shifted 255", 255, buffer.waterfallBytes[5].toInt() and 0xFF)
    }

    @Test
    fun `step returns true only when waterfall interval elapses`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 8)
        val signal = FloatArray(4) { 0.7f }
        val pushedImmediately = buffer.step(signal, -6f, -6f, -12f, -12f, dtSeconds = 0.008f)
        assertFalse("Should not push at 8ms (< 22.2ms interval)", pushedImmediately)

        val pushedLater = buffer.step(signal, -6f, -6f, -12f, -12f, dtSeconds = 0.020f)
        assertTrue("Should push once accumulated dt exceeds ~22.2ms", pushedLater)
    }

    @Test
    fun `sanitizes non-finite and out-of-range inputs and clamps dbToNorm`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 4)
        val bad = floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 4.5f)
        buffer.step(bad, Float.NaN, -120f, 12f, Float.NEGATIVE_INFINITY, dtSeconds = 0.05f)

        assertEquals(0f, buffer.smoothed[0], 0.0001f)
        assertEquals(0f, buffer.smoothed[1], 0.0001f)
        assertEquals(0f, buffer.smoothed[2], 0.0001f)
        assertTrue("Clamped high input should stay <= 1.0", buffer.smoothed[3] in 0f..1f)

        assertEquals(0f, SpectrumHistoryBuffer.dbToNorm(Float.NaN), 0.0001f)
        assertEquals(0f, SpectrumHistoryBuffer.dbToNorm(-90f), 0.0001f)
        assertEquals(0.5f, SpectrumHistoryBuffer.dbToNorm(-30f), 0.0001f)
        assertEquals(1f, SpectrumHistoryBuffer.dbToNorm(6f), 0.0001f)
    }

    @Test
    fun `resampling handles mismatched spectrum array lengths cleanly`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 10, historyRows = 4)
        val shortSpec = floatArrayOf(0f, 1f)
        repeat(20) {
            buffer.step(shortSpec, -6f, -6f, -12f, -12f, dtSeconds = 0.016f)
        }
        assertEquals(0f, buffer.smoothed[0], 0.01f)
        assertTrue("Mid band should interpolate near 0.5", buffer.smoothed[4] in 0.35f..0.60f)
        assertTrue("Last band should converge near 1.0", buffer.smoothed[9] > 0.9f)
    }

    @Test
    fun `reset clears smoothed bands peaks waterfall bytes and stereo meters`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 4)
        val loud = FloatArray(4) { 0.95f }
        repeat(10) {
            buffer.step(loud, -1f, -2f, -6f, -8f, dtSeconds = 0.03f)
        }
        buffer.reset()

        assertTrue(buffer.smoothed.all { it == 0f })
        assertTrue(buffer.peaks.all { it == 0f })
        assertTrue(buffer.peakHoldTimers.all { it == 0f })
        assertTrue(buffer.waterfallBytes.all { it == 0.toByte() })
        assertEquals(0f, buffer.leftPeak, 0f)
        assertEquals(0f, buffer.rightPeak, 0f)
        assertEquals(0f, buffer.leftRms, 0f)
        assertEquals(0f, buffer.rightRms, 0f)
        assertEquals(0f, buffer.leftPeakHold, 0f)
        assertEquals(0f, buffer.rightPeakHold, 0f)
    }

    @Test
    fun `SpectrumViewMode fromId maps known ids and falls back to BARS`() {
        assertEquals(SpectrumViewMode.BARS, SpectrumViewMode.fromId(0))
        assertEquals(SpectrumViewMode.WATERFALL, SpectrumViewMode.fromId(1))
        assertEquals(SpectrumViewMode.PEAK_METER, SpectrumViewMode.fromId(2))
        assertEquals(SpectrumViewMode.BARS, SpectrumViewMode.fromId(99))
    }

    @Test
    fun `ring buffer wraps headRow and liveRow cleanly and tracks pending uploads without shifting`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 4, maintainLinearWaterfall = false)
        assertEquals(0, buffer.waterfallBytes.size)
        assertEquals(0, buffer.headRow)
        assertEquals(1, buffer.liveRow)

        // Push 5 rows into a 4-row ring so it wraps past index 3 back to 1
        for (step in 1..5) {
            buffer.smoothed[0] = step * 0.2f
            buffer.pushRingRow()
        }
        assertEquals(1, buffer.headRow)
        assertEquals(2, buffer.liveRow)
        assertEquals(4, buffer.consumePendingRingUploads())
        assertEquals(0, buffer.consumePendingRingUploads())
        val newestVal = buffer.waterfallRingBytes[buffer.headRow * 4].toInt() and 0xFF
        assertEquals(255, newestVal)
    }

    @Test
    fun `step updates scrollPhase smoothly inside unit interval`() {
        val buffer = SpectrumHistoryBuffer(bandCount = 4, historyRows = 8, maintainLinearWaterfall = false)
        val signal = FloatArray(4) { 0.5f }
        buffer.step(signal, -6f, -6f, -12f, -12f, dtSeconds = 0.011f)
        assertTrue("Expected scrollPhase in (0, 1), got ${buffer.scrollPhase}", buffer.scrollPhase > 0.4f && buffer.scrollPhase < 0.6f)
        assertEquals(0, buffer.pendingRingUploads)

        buffer.step(signal, -6f, -6f, -12f, -12f, dtSeconds = 0.015f)
        assertEquals(1, buffer.pendingRingUploads)
        assertTrue("scrollPhase should wrap below 1", buffer.scrollPhase in 0f..0.9999f)
    }

    @Test
    fun `isOpenGlEs3OrHigher parses driver version strings accurately`() {
        assertTrue(OpenGlSpectrumRenderer.isOpenGlEs3OrHigher("OpenGL ES 3.0 V@0530.0"))
        assertTrue(OpenGlSpectrumRenderer.isOpenGlEs3OrHigher("OpenGL ES 3.2 build 1.15"))
        assertFalse(OpenGlSpectrumRenderer.isOpenGlEs3OrHigher("OpenGL ES 2.0 (SwiftShader)"))
        assertFalse(OpenGlSpectrumRenderer.isOpenGlEs3OrHigher(""))
    }
}
