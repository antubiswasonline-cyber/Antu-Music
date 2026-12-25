package com.example.audio.decoder

import android.content.Context
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem
import com.example.core.model.ReferenceSignals
import com.example.core.model.SignalType
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Mathematical IEEE-float reference signal generator for testing real engines,
 * DSP filters, resamplers, FFT spectrum, and output routes without requiring external files.
 */
class TestSignalDecoder : AudioDecoder {

    override val id: AudioDecoderId = AudioDecoderId.TEST_SIGNAL

    private var signalType = SignalType.SINE_1KHZ
    private var sampleRate = 48000
    private var totalFrames = 48000L * 60L
    private var framePos = 0L

    // Pink noise Voss-McCartney state
    private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0
    private var b3 = 0.0; private var b4 = 0.0; private var b5 = 0.0; private var b6 = 0.0
    private val rng = Random(42)

    override fun canDecode(track: AudioTrackItem): Boolean = track.isTestSignal

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        val def = ReferenceSignals.ALL.firstOrNull { it.id == track.testSignalId }
            ?: ReferenceSignals.ALL.first()
        signalType = def.signalType
        sampleRate = def.sampleRateHz
        totalFrames = def.durationSec.toLong() * sampleRate
        framePos = 0L

        return DecodedFormatInfo(
            decoderId = id,
            implementationName = "Antu Precision Signal Synthesizer (Float64)",
            container = "RAW",
            codec = "PCM ${def.bitDepth}",
            sampleRateHz = def.sampleRateHz,
            bitDepth = def.bitDepth,
            channels = 2,
            durationMs = def.durationSec * 1000L,
            isDsd = false,
            dsdOutputModeLabel = "PCM Direct (Generated)"
        )
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int {
        val rem = totalFrames - framePos
        if (rem <= 0) return -1
        val count = min(maxFrames.toLong(), rem).toInt()
        val twoPi = 2.0 * PI
        val sr = sampleRate.toDouble()
        val totalSec = totalFrames.toDouble() / sr

        for (i in 0 until count) {
            val idx = framePos + i
            val t = idx / sr
            val l: Double
            val r: Double

            when (signalType) {
                SignalType.SINE_1KHZ -> {
                    val v = 0.5 * sin(twoPi * 1000.0 * t)
                    l = v; r = v
                }
                SignalType.HI_RES_96K_HARMONIC -> {
                    // Warm A-major triad with gentle harmonic swell
                    val env = 0.72 + 0.18 * sin(twoPi * 0.25 * t)
                    val root = 0.20 * sin(twoPi * 220.0 * t) + 0.08 * sin(twoPi * 440.0 * t)
                    val fifth = 0.14 * sin(twoPi * 329.63 * t)
                    val third = 0.12 * sin(twoPi * 554.37 * t)
                    val shimmer = 0.05 * sin(twoPi * 880.0 * t + 0.4)
                    l = env * (root + fifth * 0.9 + third * 1.05 + shimmer)
                    r = env * (root + fifth * 1.08 + third * 0.85 + shimmer * 0.8)
                }
                SignalType.STEREO_CHANNEL_ID -> {
                    val phaseSec = (t % 2.0)
                    if (phaseSec < 1.0) {
                        val env = if (phaseSec < 0.04) phaseSec / 0.04 else if (phaseSec > 0.96) (1.0 - phaseSec) / 0.04 else 1.0
                        l = 0.48 * env * sin(twoPi * 440.0 * t)
                        r = 0.0
                    } else {
                        val p = phaseSec - 1.0
                        val env = if (p < 0.04) p / 0.04 else if (p > 0.96) (1.0 - p) / 0.04 else 1.0
                        l = 0.0
                        r = 0.48 * env * sin(twoPi * 660.0 * t)
                    }
                }
                SignalType.LOG_SWEEP -> {
                    val f0 = 20.0
                    val f1 = 20000.0
                    val k = (f1 / f0).pow(1.0 / totalSec)
                    val phase = twoPi * f0 * ((k.pow(t) - 1.0) / kotlin.math.ln(k))
                    val v = 0.45 * sin(phase)
                    l = v; r = v
                }
                SignalType.PINK_NOISE -> {
                    val whiteL = rng.nextDouble(-1.0, 1.0)
                    b0 = 0.99886 * b0 + whiteL * 0.0555179
                    b1 = 0.99332 * b1 + whiteL * 0.0750759
                    b2 = 0.96900 * b2 + whiteL * 0.1538520
                    b3 = 0.86650 * b3 + whiteL * 0.3104856
                    b4 = 0.55000 * b4 + whiteL * 0.5329522
                    b5 = -0.7616 * b5 - whiteL * 0.0168980
                    val p = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + whiteL * 0.5362) * 0.04
                    b6 = whiteL * 0.115926
                    l = p; r = p * 0.96 + (rng.nextDouble(-0.005, 0.005))
                }
                SignalType.DUAL_TONE_IMD -> {
                    val v = 0.32 * sin(twoPi * 60.0 * t) + 0.14 * sin(twoPi * 7000.0 * t)
                    l = v; r = v
                }
            }

            outStereo[i * 2] = l.toFloat().coerceIn(-1f, 1f)
            outStereo[i * 2 + 1] = r.toFloat().coerceIn(-1f, 1f)
        }

        framePos += count
        return count
    }

    override fun seekTo(positionMs: Long) {
        framePos = ((positionMs * sampleRate) / 1000L).coerceIn(0L, totalFrames)
    }

    override fun close() = Unit
}
