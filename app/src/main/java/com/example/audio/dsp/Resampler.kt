package com.example.audio.dsp

import com.example.core.model.ResamplerMethod
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Stateful pure-Kotlin stereo resampler supporting Linear, Cubic Hermite (4-point),
 * and Blackman-windowed Sinc (16-tap) interpolation.
 *
 * Maintains a continuous fractional phase accumulator and tail history overlap
 * across consecutive chunks to prevent boundary clicks, drift, and zipper noise.
 */
class AudioResampler {

    private var outScratch = FloatArray(32768)
    private var histL = FloatArray(HISTORY_FRAMES)
    private var histR = FloatArray(HISTORY_FRAMES)
    private var hasHistory = false
    private var phase = 0.0 // Fractional frame offset relative to start of current input block
    private var lastSrcRate = 0
    private var lastDstRate = 0
    private var lastMethod: ResamplerMethod = ResamplerMethod.NONE

    fun reset() {
        histL.fill(0f)
        histR.fill(0f)
        hasHistory = false
        phase = 0.0
        lastSrcRate = 0
        lastDstRate = 0
        lastMethod = ResamplerMethod.NONE
    }

    /**
     * Resamples [inFrames] interleaved stereo frames from [srcRate] to [dstRate].
     * Returns a pair of (buffer, outputFrameCount).
     */
    fun resample(
        input: FloatArray,
        inFrames: Int,
        srcRate: Int,
        dstRate: Int,
        method: ResamplerMethod
    ): Pair<FloatArray, Int> {
        if (method == ResamplerMethod.NONE || srcRate <= 0 || dstRate <= 0 || srcRate == dstRate || inFrames <= 0) {
            return input to inFrames
        }

        if (srcRate != lastSrcRate || dstRate != lastDstRate || method != lastMethod) {
            histL.fill(0f)
            histR.fill(0f)
            hasHistory = false
            phase = 0.0
            lastSrcRate = srcRate
            lastDstRate = dstRate
            lastMethod = method
        }

        if (!hasHistory) {
            val l0 = input[0]
            val r0 = input[1]
            histL.fill(l0)
            histR.fill(r0)
            hasHistory = true
        }

        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val maxOutFrames = ((inFrames * dstRate.toLong()) / srcRate).toInt() + 16
        if (outScratch.size < maxOutFrames * 2) {
            outScratch = FloatArray(maxOutFrames * 2 + 2048)
        }

        var pos = phase
        var outCount = 0

        when (method) {
            ResamplerMethod.LINEAR -> {
                val limit = inFrames - 1.0
                while (pos < limit && outCount < maxOutFrames) {
                    val idx = floor(pos).toInt()
                    val frac = (pos - idx).toFloat()
                    val l0 = sampleLeft(input, inFrames, idx)
                    val l1 = sampleLeft(input, inFrames, idx + 1)
                    val r0 = sampleRight(input, inFrames, idx)
                    val r1 = sampleRight(input, inFrames, idx + 1)
                    outScratch[outCount * 2] = sanitize(l0 * (1f - frac) + l1 * frac)
                    outScratch[outCount * 2 + 1] = sanitize(r0 * (1f - frac) + r1 * frac)
                    outCount++
                    pos += ratio
                }
            }
            ResamplerMethod.CUBIC_HERMITE -> {
                val limit = inFrames - 2.0
                while (pos < limit && outCount < maxOutFrames) {
                    val idx = floor(pos).toInt()
                    val t = (pos - idx).toFloat()
                    outScratch[outCount * 2] = sanitize(
                        hermite(
                            sampleLeft(input, inFrames, idx - 1),
                            sampleLeft(input, inFrames, idx),
                            sampleLeft(input, inFrames, idx + 1),
                            sampleLeft(input, inFrames, idx + 2),
                            t
                        )
                    )
                    outScratch[outCount * 2 + 1] = sanitize(
                        hermite(
                            sampleRight(input, inFrames, idx - 1),
                            sampleRight(input, inFrames, idx),
                            sampleRight(input, inFrames, idx + 1),
                            sampleRight(input, inFrames, idx + 2),
                            t
                        )
                    )
                    outCount++
                    pos += ratio
                }
            }
            ResamplerMethod.WINDOWED_SINC -> {
                val halfTaps = 8
                val cutoff = if (dstRate < srcRate) (dstRate.toDouble() / srcRate.toDouble()) * 0.92 else 0.92
                val limit = (inFrames - halfTaps).toDouble().coerceAtLeast(1.0)
                while (pos < limit && outCount < maxOutFrames) {
                    val center = floor(pos).toInt()
                    var sumL = 0.0
                    var sumR = 0.0
                    var wSum = 0.0
                    for (k in -halfTaps + 1..halfTaps) {
                        val sIdx = center + k
                        val x = pos - sIdx
                        val sinc = if (abs(x) < 1e-6) cutoff else sin(PI * cutoff * x) / (PI * x)
                        val n = (x + halfTaps) / (2.0 * halfTaps)
                        val window = 0.42 - 0.5 * cos(2.0 * PI * n) + 0.08 * cos(4.0 * PI * n)
                        val w = sinc * window
                        sumL += sampleLeft(input, inFrames, sIdx) * w
                        sumR += sampleRight(input, inFrames, sIdx) * w
                        wSum += w
                    }
                    val inv = if (abs(wSum) > 1e-9) 1.0 / wSum else 1.0
                    outScratch[outCount * 2] = sanitize((sumL * inv).toFloat())
                    outScratch[outCount * 2 + 1] = sanitize((sumR * inv).toFloat())
                    outCount++
                    pos += ratio
                }
            }
            ResamplerMethod.NONE -> Unit
        }

        // Advance phase into the next input chunk and retain trailing history samples
        phase = pos - inFrames
        pushHistory(input, inFrames)

        return outScratch to outCount
    }

    private fun sampleLeft(input: FloatArray, inFrames: Int, idx: Int): Float = when {
        idx < 0 -> {
            val hIdx = (HISTORY_FRAMES + idx).coerceIn(0, HISTORY_FRAMES - 1)
            histL[hIdx]
        }
        idx >= inFrames -> input[(inFrames - 1) * 2]
        else -> input[idx * 2]
    }

    private fun sampleRight(input: FloatArray, inFrames: Int, idx: Int): Float = when {
        idx < 0 -> {
            val hIdx = (HISTORY_FRAMES + idx).coerceIn(0, HISTORY_FRAMES - 1)
            histR[hIdx]
        }
        idx >= inFrames -> input[(inFrames - 1) * 2 + 1]
        else -> input[idx * 2 + 1]
    }

    private fun pushHistory(input: FloatArray, inFrames: Int) {
        if (inFrames >= HISTORY_FRAMES) {
            val start = inFrames - HISTORY_FRAMES
            for (i in 0 until HISTORY_FRAMES) {
                histL[i] = input[(start + i) * 2]
                histR[i] = input[(start + i) * 2 + 1]
            }
        } else {
            val keep = HISTORY_FRAMES - inFrames
            System.arraycopy(histL, inFrames, histL, 0, keep)
            System.arraycopy(histR, inFrames, histR, 0, keep)
            for (i in 0 until inFrames) {
                histL[keep + i] = input[i * 2]
                histR[keep + i] = input[i * 2 + 1]
            }
        }
    }

    private fun sanitize(v: Float): Float = if (v.isFinite()) v.coerceIn(-1f, 1f) else 0f

    private fun hermite(y0: Float, y1: Float, y2: Float, y3: Float, t: Float): Float {
        val c0 = y1
        val c1 = 0.5f * (y2 - y0)
        val c2 = y0 - 2.5f * y1 + 2f * y2 - 0.5f * y3
        val c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2)
        return ((c3 * t + c2) * t + c1) * t + c0
    }

    private companion object {
        const val HISTORY_FRAMES = 16
    }
}
