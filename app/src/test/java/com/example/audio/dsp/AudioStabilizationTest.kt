package com.example.audio.dsp

import com.example.core.model.DspSettings
import com.example.core.model.EqMode
import com.example.core.model.ResamplerMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AudioStabilizationTest {

    @Test
    fun `resampler preserves smooth waveform continuity across chunk boundaries`() {
        val resampler = AudioResampler()
        val srcRate = 96000
        val dstRate = 48000
        val freq = 1000.0
        val chunkFrames = 512

        val outputs = ArrayList<Float>()
        for (chunk in 0 until 4) {
            val input = FloatArray(chunkFrames * 2)
            for (i in 0 until chunkFrames) {
                val frame = chunk * chunkFrames + i
                val s = (sin(2.0 * PI * freq * frame / srcRate) * 0.5).toFloat()
                input[i * 2] = s
                input[i * 2 + 1] = s
            }
            val (outBuf, outFrames) = resampler.resample(input, chunkFrames, srcRate, dstRate, ResamplerMethod.CUBIC_HERMITE)
            for (i in 0 until outFrames) {
                outputs.add(outBuf[i * 2])
            }
        }

        // Verify no sudden discontinuity / click (max sample-to-sample step for 1kHz @ 48kHz * 0.5 amp is ~0.065)
        var maxStep = 0f
        for (i in 10 until outputs.size) {
            val diff = abs(outputs[i] - outputs[i - 1])
            if (diff > maxStep) maxStep = diff
        }
        assertTrue("Expected smooth resampled output across chunks, got maxStep=$maxStep", maxStep < 0.12f)
        assertTrue(outputs.all { it.isFinite() })
    }

    @Test
    fun `resampler bypass returns input untouched when rates match or method is NONE`() {
        val resampler = AudioResampler()
        val input = FloatArray(128 * 2) { 0.25f }
        val (buf1, frames1) = resampler.resample(input, 128, 48000, 48000, ResamplerMethod.CUBIC_HERMITE)
        val (buf2, frames2) = resampler.resample(input, 128, 96000, 48000, ResamplerMethod.NONE)
        assertEquals(128, frames1)
        assertEquals(128, frames2)
        assertTrue(buf1 === input)
        assertTrue(buf2 === input)
    }

    @Test
    fun `biquad recovers cleanly from NaN input and resets state on bypass`() {
        val bq = StereoBiquad()
        bq.setPeaking(48000.0, 1000.0, 6.0, 1.4)
        assertEquals(0.0, bq.processLeft(Double.NaN), 0.0)
        assertEquals(0.0, bq.processRight(Double.POSITIVE_INFINITY), 0.0)
        val recoveredL = bq.processLeft(0.5)
        val recoveredR = bq.processRight(0.5)
        assertTrue(recoveredL.isFinite() && recoveredR.isFinite())

        // Entering bypass should clear delay lines and pass finite signals straight through
        bq.setPeaking(48000.0, 1000.0, 0.0, 1.4)
        assertEquals(0.3, bq.processLeft(0.3), 1e-12)
        assertEquals(0.0, bq.processLeft(Double.NaN), 0.0)
    }

    @Test
    fun `dsp processor handles concurrent EQ mode switching without exceptions or NaN`() {
        val dsp = DspProcessor()
        val modes = listOf(EqMode.BAND_10, EqMode.BAND_20, EqMode.BAND_31, EqMode.PARAMETRIC)
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())

        val configThread = Thread {
            runCatching {
                repeat(100) { i ->
                    val mode = modes[i % modes.size]
                    dsp.configure(DspSettings(enabled = true, eqEnabled = true, eqMode = mode), 48000)
                }
            }.onFailure { errors.add(it) }
        }
        val audioThread = Thread {
            val buf = FloatArray(512 * 2) { idx ->
                sin(2.0 * PI * 440.0 * (idx / 2) / 48000.0).toFloat() * 0.25f
            }
            runCatching {
                repeat(100) {
                    dsp.process(buf, 512, 0f, false)
                    assertTrue(buf.all { it.isFinite() })
                }
            }.onFailure { errors.add(it) }
        }

        configThread.start()
        audioThread.start()
        configThread.join()
        audioThread.join()

        assertTrue("Unexpected concurrency errors: $errors", errors.isEmpty())
    }
}
