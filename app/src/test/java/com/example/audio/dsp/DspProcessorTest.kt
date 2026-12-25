package com.example.audio.dsp

import com.example.core.model.DspSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class DspProcessorTest {

    @Test
    fun `bit-perfect bypass leaves stereo PCM samples bit-for-bit identical`() {
        val dsp = DspProcessor()
        dsp.configure(
            DspSettings(
                enabled = true,
                preampDb = 6f,
                bassBoostEnabled = true,
                bassBoostDb = 12f,
                virtualizerEnabled = true,
                virtualizerLevel = 1f,
                channelBalance = 0.8f
            ),
            48000
        )
        val input = FloatArray(512 * 2) { i ->
            sin(2.0 * PI * 100.0 * (i / 2) / 48000.0).toFloat() * 0.25f
        }
        val expected = input.copyOf()

        dsp.process(input, 512, trackReplayGainDb = -3f, bitPerfectBypass = true)

        assertTrue(input.contentEquals(expected))
    }

    @Test
    fun `bass boost genuinely increases 60 Hz low-frequency RMS energy`() {
        val frames = 4096
        val flat = FloatArray(frames * 2) { i ->
            sin(2.0 * PI * 60.0 * (i / 2) / 48000.0).toFloat() * 0.2f
        }
        val boosted = flat.copyOf()

        val dspFlat = DspProcessor().apply {
            configure(DspSettings(enabled = true, eqEnabled = false, bassBoostEnabled = false), 48000)
        }
        val dspBass = DspProcessor().apply {
            configure(DspSettings(enabled = true, eqEnabled = false, bassBoostEnabled = true, bassBoostDb = 10f), 48000)
        }

        dspFlat.process(flat, frames, 0f, false)
        dspBass.process(boosted, frames, 0f, false)

        val rmsFlat = rms(flat, startFrame = 1024)
        val rmsBass = rms(boosted, startFrame = 1024)
        assertTrue("Expected Bass Boost RMS ($rmsBass) > flat RMS ($rmsFlat)", rmsBass > rmsFlat * 1.4)
    }

    @Test
    fun `virtualizer processes stereo decorrelation without NaN or Inf`() {
        val frames = 2048
        val buf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / 48000.0) * 0.4).toFloat()
            buf[i * 2] = s
            buf[i * 2 + 1] = -s * 0.5f
        }
        val orig = buf.copyOf()
        val dsp = DspProcessor().apply {
            configure(DspSettings(enabled = true, eqEnabled = false, virtualizerEnabled = true, virtualizerLevel = 0.8f), 48000)
        }
        dsp.process(buf, frames, 0f, false)

        assertTrue(buf.all { it.isFinite() && abs(it) <= 1.0f })
        var diff = 0.0
        for (i in 1024 until frames * 2) diff += abs(buf[i] - orig[i])
        assertTrue("Expected Virtualizer to alter stereo field", diff > 1.0)
    }

    @Test
    fun `soft limiter prevents clipping under extreme gain`() {
        val frames = 512
        val buf = FloatArray(frames * 2) { 0.9f }
        val dsp = DspProcessor().apply {
            configure(DspSettings(enabled = true, eqEnabled = false, preampDb = 12f, limiterEnabled = true), 48000)
        }
        val meter = dsp.process(buf, frames, 0f, false)
        assertEquals(0L, meter.clippedSamples)
        assertTrue(buf.all { it.isFinite() && abs(it) <= 1.0f })
    }

    private fun rms(stereo: FloatArray, startFrame: Int): Double {
        var sum = 0.0
        var count = 0
        for (i in startFrame * 2 until stereo.size) {
            sum += stereo[i].toDouble() * stereo[i].toDouble()
            count++
        }
        return if (count > 0) sqrt(sum / count) else 0.0
    }
}
