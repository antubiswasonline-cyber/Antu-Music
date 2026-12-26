package com.example.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Double-precision stereo RBJ Audio EQ Cookbook Biquad filter (Direct Form I).
 * Using Double state avoids low-frequency quantization noise and limit-cycle oscillations.
 */
class StereoBiquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var x1L = 0.0; private var x2L = 0.0; private var y1L = 0.0; private var y2L = 0.0
    private var x1R = 0.0; private var x2R = 0.0; private var y1R = 0.0; private var y2R = 0.0
    private var bypass = true

    fun setPeaking(sampleRate: Double, freqHz: Double, gainDb: Double, q: Double) {
        if (!sampleRate.isFinite() || sampleRate <= 0.0 || kotlin.math.abs(gainDb) < 0.02 || freqHz <= 10.0 || freqHz >= sampleRate * 0.48) {
            if (!bypass) reset()
            bypass = true; return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1))

        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosW0) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha / a) / a0
        bypass = false
    }

    fun setLowShelf(sampleRate: Double, freqHz: Double, gainDb: Double, q: Double = 0.7071) {
        if (!sampleRate.isFinite() || sampleRate <= 0.0 || kotlin.math.abs(gainDb) < 0.02 || freqHz <= 10.0 || freqHz >= sampleRate * 0.48) {
            if (!bypass) reset()
            bypass = true; return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.1))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        b0 = (a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
        b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
        b2 = (a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
        a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
        a2 = ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
        bypass = false
    }

    fun setHighShelf(sampleRate: Double, freqHz: Double, gainDb: Double, q: Double = 0.7071) {
        if (!sampleRate.isFinite() || sampleRate <= 0.0 || kotlin.math.abs(gainDb) < 0.02 || freqHz <= 10.0 || freqHz >= sampleRate * 0.48) {
            if (!bypass) reset()
            bypass = true; return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.1))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
        b0 = (a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
        b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
        b2 = (a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
        a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
        a2 = ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
        bypass = false
    }

    fun setHighPass(sampleRate: Double, freqHz: Double, q: Double = 0.7071) {
        val clamped = freqHz.coerceIn(10.0, sampleRate * 0.45)
        val w0 = 2.0 * PI * clamped / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosW0) / 2.0) / a0
        b1 = (-(1.0 + cosW0)) / a0
        b2 = ((1.0 + cosW0) / 2.0) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha) / a0
        bypass = false
    }

    fun setLowPass(sampleRate: Double, freqHz: Double, q: Double = 0.7071) {
        val clamped = freqHz.coerceIn(40.0, sampleRate * 0.48)
        val w0 = 2.0 * PI * clamped / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        b0 = ((1.0 - cosW0) / 2.0) / a0
        b1 = (1.0 - cosW0) / a0
        b2 = ((1.0 - cosW0) / 2.0) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha) / a0
        bypass = false
    }

    fun processLeft(x: Double): Double {
        if (bypass) return if (x.isFinite()) x else 0.0
        val safeX = if (x.isFinite()) x else 0.0
        var y = b0 * safeX + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L
        if (!y.isFinite()) {
            x1L = 0.0; x2L = 0.0; y1L = 0.0; y2L = 0.0
            return 0.0
        }
        if (kotlin.math.abs(y) < 1e-24) y = 0.0
        x2L = x1L; x1L = safeX; y2L = y1L; y1L = y
        return y
    }

    fun processRight(x: Double): Double {
        if (bypass) return if (x.isFinite()) x else 0.0
        val safeX = if (x.isFinite()) x else 0.0
        var y = b0 * safeX + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R
        if (!y.isFinite()) {
            x1R = 0.0; x2R = 0.0; y1R = 0.0; y2R = 0.0
            return 0.0
        }
        if (kotlin.math.abs(y) < 1e-24) y = 0.0
        x2R = x1R; x1R = safeX; y2R = y1R; y1R = y
        return y
    }

    fun reset() {
        x1L = 0.0; x2L = 0.0; y1L = 0.0; y2L = 0.0
        x1R = 0.0; x2R = 0.0; y1R = 0.0; y2R = 0.0
    }
}
