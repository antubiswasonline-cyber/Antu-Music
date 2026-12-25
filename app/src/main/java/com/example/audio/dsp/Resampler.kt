package com.example.audio.dsp

import com.example.core.model.ResamplerMethod
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Pure-Kotlin stereo resampler supporting Linear, Cubic Hermite (4-point),
 * and Blackman-windowed Sinc (16-tap) interpolation.
 */
class AudioResampler {

    private var outScratch = FloatArray(32768)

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
        if (method == ResamplerMethod.NONE || srcRate <= 0 || dstRate <= 0 || srcRate == dstRate || inFrames < 4) {
            return input to inFrames
        }

        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outFrames = ((inFrames * dstRate.toLong()) / srcRate).toInt().coerceAtLeast(1)
        if (outScratch.size < outFrames * 2) {
            outScratch = FloatArray(outFrames * 2 + 2048)
        }

        when (method) {
            ResamplerMethod.LINEAR -> {
                for (i in 0 until outFrames) {
                    val pos = i * ratio
                    val idx = floor(pos).toInt().coerceIn(0, inFrames - 2)
                    val frac = (pos - idx).toFloat()
                    outScratch[i * 2] = input[idx * 2] * (1f - frac) + input[(idx + 1) * 2] * frac
                    outScratch[i * 2 + 1] = input[idx * 2 + 1] * (1f - frac) + input[(idx + 1) * 2 + 1] * frac
                }
            }
            ResamplerMethod.CUBIC_HERMITE -> {
                for (i in 0 until outFrames) {
                    val pos = i * ratio
                    val idx = floor(pos).toInt()
                    val t = (pos - idx).toFloat()
                    val i0 = (idx - 1).coerceIn(0, inFrames - 1)
                    val i1 = idx.coerceIn(0, inFrames - 1)
                    val i2 = (idx + 1).coerceIn(0, inFrames - 1)
                    val i3 = (idx + 2).coerceIn(0, inFrames - 1)
                    outScratch[i * 2] = hermite(input[i0 * 2], input[i1 * 2], input[i2 * 2], input[i3 * 2], t)
                    outScratch[i * 2 + 1] = hermite(input[i0 * 2 + 1], input[i1 * 2 + 1], input[i2 * 2 + 1], input[i3 * 2 + 1], t)
                }
            }
            ResamplerMethod.WINDOWED_SINC -> {
                val halfTaps = 8
                val cutoff = if (dstRate < srcRate) (dstRate.toDouble() / srcRate.toDouble()) * 0.92 else 0.92
                for (i in 0 until outFrames) {
                    val pos = i * ratio
                    val center = floor(pos).toInt()
                    var sumL = 0.0
                    var sumR = 0.0
                    var wSum = 0.0
                    for (k in -halfTaps + 1..halfTaps) {
                        val sIdx = (center + k).coerceIn(0, inFrames - 1)
                        val x = pos - (center + k)
                        val sinc = if (kotlin.math.abs(x) < 1e-6) cutoff else sin(PI * cutoff * x) / (PI * x)
                        val n = (x + halfTaps) / (2.0 * halfTaps)
                        val window = 0.42 - 0.5 * cos(2.0 * PI * n) + 0.08 * cos(4.0 * PI * n)
                        val w = sinc * window
                        sumL += input[sIdx * 2] * w
                        sumR += input[sIdx * 2 + 1] * w
                        wSum += w
                    }
                    val inv = if (wSum != 0.0) 1.0 / wSum else 1.0
                    outScratch[i * 2] = (sumL * inv).toFloat().coerceIn(-1f, 1f)
                    outScratch[i * 2 + 1] = (sumR * inv).toFloat().coerceIn(-1f, 1f)
                }
            }
            ResamplerMethod.NONE -> Unit
        }
        return outScratch to outFrames
    }

    private fun hermite(y0: Float, y1: Float, y2: Float, y3: Float, t: Float): Float {
        val c0 = y1
        val c1 = 0.5f * (y2 - y0)
        val c2 = y0 - 2.5f * y1 + 2f * y2 - 0.5f * y3
        val c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2)
        return (((c3 * t + c2) * t + c1) * t + c0).coerceIn(-1f, 1f)
    }
}
