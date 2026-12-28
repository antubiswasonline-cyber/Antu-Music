package com.example.ui.components.gl

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.exp

/**
 * Selectable GPU-accelerated OpenGL ES visualization modes for the FFT spectrum analyzer.
 */
enum class SpectrumViewMode(val id: Int, val label: String, val shortLabel: String) {
    BARS(0, "Bars", "BARS"),
    WATERFALL(1, "Waterfall", "WF"),
    PEAK_METER(2, "Peak", "PEAK");

    companion object {
        fun fromId(id: Int): SpectrumViewMode =
            entries.firstOrNull { it.id == id } ?: BARS
    }
}

/**
 * RGBA float color palette extracted from MaterialTheme.colorScheme so the OpenGL shaders
 * harmonize seamlessly with Dark, Black, White, Dynamic Color, and Accent Palette themes.
 */
data class GlSpectrumTheme(
    val background: FloatArray,
    val grid: FloatArray,
    val primary: FloatArray,
    val secondary: FloatArray,
    val tertiary: FloatArray,
    val peakCap: FloatArray,
    val emerald: FloatArray,
    val amber: FloatArray,
    val crimson: FloatArray,
    val isLight: Boolean
) {
    companion object {
        fun fromColors(
            background: Color,
            onSurface: Color,
            primary: Color,
            secondary: Color,
            tertiary: Color,
            emerald: Color,
            amber: Color,
            crimson: Color
        ): GlSpectrumTheme {
            val lum = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
            val isLight = lum > 0.5f
            return GlSpectrumTheme(
                background = floatArrayOf(background.red, background.green, background.blue, 1f),
                grid = floatArrayOf(onSurface.red, onSurface.green, onSurface.blue, if (isLight) 0.14f else 0.12f),
                primary = floatArrayOf(primary.red, primary.green, primary.blue, 1f),
                secondary = floatArrayOf(secondary.red, secondary.green, secondary.blue, 1f),
                tertiary = floatArrayOf(tertiary.red, tertiary.green, tertiary.blue, 1f),
                peakCap = floatArrayOf(
                    (primary.red * 0.45f + onSurface.red * 0.55f).coerceIn(0f, 1f),
                    (primary.green * 0.45f + onSurface.green * 0.55f).coerceIn(0f, 1f),
                    (primary.blue * 0.45f + onSurface.blue * 0.55f).coerceIn(0f, 1f),
                    0.95f
                ),
                emerald = floatArrayOf(emerald.red, emerald.green, emerald.blue, 1f),
                amber = floatArrayOf(amber.red, amber.green, amber.blue, 1f),
                crimson = floatArrayOf(crimson.red, crimson.green, crimson.blue, 1f),
                isLight = isLight
            )
        }
    }
}

/**
 * Zero-allocation frame-rate-independent ballistics & waterfall spectrogram ring buffer.
 * Uses an O(bandCount) GPU ring buffer with sub-row scroll phase so the OpenGL ES 3.0 renderer
 * never shifts full texture arrays on the CPU or uploads unchanged rows.
 */
class SpectrumHistoryBuffer(
    val bandCount: Int = 40,
    val historyRows: Int = 96,
    private val maintainLinearWaterfall: Boolean = true
) {
    val smoothed = FloatArray(bandCount)
    val peaks = FloatArray(bandCount)
    val peakHoldTimers = FloatArray(bandCount)

    // Stereo L/R peak + RMS meter ballistics normalized in [0f, 1f]
    var leftPeak = 0f
        private set
    var rightPeak = 0f
        private set
    var leftRms = 0f
        private set
    var rightRms = 0f
        private set
    var leftPeakHold = 0f
        private set
    var rightPeakHold = 0f
        private set
    private var leftHoldTimer = 0f
    private var rightHoldTimer = 0f

    // Zero-copy single-channel GPU ring buffer (0..255). headRow = most recently committed row.
    val waterfallRingBytes = ByteArray(bandCount * historyRows)
    val latestRowBytes = ByteArray(bandCount)
    var headRow: Int = 0
        private set
    val liveRow: Int
        get() = (headRow + 1) % historyRows
    var scrollPhase: Float = 0f
        private set
    var pendingRingUploads: Int = 0
        private set

    // Legacy linear buffer (top row = newest frame), maintained only when requested (e.g. unit tests)
    val waterfallBytes = ByteArray(if (maintainLinearWaterfall) bandCount * historyRows else 0)
    private var waterfallPushAccum = 0f

    /**
     * Advances FFT bar smoothing, peak-hold caps with gravity, stereo VU ballistics,
     * and pushes a new spectrogram row at a steady ~45 rows/sec independent of display Hz.
     */
    fun step(
        rawSpectrum: FloatArray,
        leftPeakDb: Float,
        rightPeakDb: Float,
        leftRmsDb: Float,
        rightRmsDb: Float,
        dtSeconds: Float
    ): Boolean {
        val dt = dtSeconds.coerceIn(0.001f, 0.08f)
        val attackFactor = (1f - exp(-26f * dt)).coerceIn(0f, 1f)
        val decayFactor = (1f - exp(-7.5f * dt)).coerceIn(0f, 1f)

        val srcSize = rawSpectrum.size
        for (i in 0 until bandCount) {
            val target = if (srcSize == 0) {
                0f
            } else if (srcSize == bandCount) {
                sanitize(rawSpectrum[i])
            } else {
                val fIdx = (i.toFloat() / (bandCount - 1).coerceAtLeast(1)) * (srcSize - 1)
                val lo = fIdx.toInt().coerceIn(0, srcSize - 1)
                val hi = (lo + 1).coerceIn(0, srcSize - 1)
                val frac = fIdx - lo
                sanitize(rawSpectrum[lo] * (1f - frac) + rawSpectrum[hi] * frac)
            }

            val cur = smoothed[i]
            val next = if (target > cur) {
                cur + (target - cur) * attackFactor
            } else {
                cur + (target - cur) * decayFactor
            }
            val clean = if (next < 0.002f) 0f else next
            smoothed[i] = clean
            latestRowBytes[i] = (clean.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255).toByte()

            // Peak-hold with short hang time followed by smooth gravity drop
            if (clean >= peaks[i]) {
                peaks[i] = clean
                peakHoldTimers[i] = PEAK_HOLD_SECONDS
            } else if (peakHoldTimers[i] > 0f) {
                peakHoldTimers[i] = (peakHoldTimers[i] - dt).coerceAtLeast(0f)
            } else {
                val fallen = peaks[i] - PEAK_FALL_PER_SEC * dt
                peaks[i] = fallen.coerceAtLeast(clean)
            }
        }

        // Update stereo L/R VU ladders
        val lpTarget = dbToNorm(leftPeakDb)
        val rpTarget = dbToNorm(rightPeakDb)
        val lrTarget = dbToNorm(leftRmsDb)
        val rrTarget = dbToNorm(rightRmsDb)

        leftPeak = stepMeter(leftPeak, lpTarget, attackFactor, decayFactor)
        rightPeak = stepMeter(rightPeak, rpTarget, attackFactor, decayFactor)
        leftRms = stepMeter(leftRms, lrTarget, attackFactor, decayFactor)
        rightRms = stepMeter(rightRms, rrTarget, attackFactor, decayFactor)

        if (leftPeak >= leftPeakHold) {
            leftPeakHold = leftPeak
            leftHoldTimer = PEAK_HOLD_SECONDS
        } else if (leftHoldTimer > 0f) {
            leftHoldTimer -= dt
        } else {
            leftPeakHold = (leftPeakHold - PEAK_FALL_PER_SEC * dt).coerceAtLeast(leftPeak)
        }

        if (rightPeak >= rightPeakHold) {
            rightPeakHold = rightPeak
            rightHoldTimer = PEAK_HOLD_SECONDS
        } else if (rightHoldTimer > 0f) {
            rightHoldTimer -= dt
        } else {
            rightPeakHold = (rightPeakHold - PEAK_FALL_PER_SEC * dt).coerceAtLeast(rightPeak)
        }

        // Advance waterfall ring buffer at a consistent time scale across 60/90/120 Hz screens
        waterfallPushAccum += dt
        val rowInterval = 1f / WATERFALL_ROWS_PER_SEC
        var pushedCount = 0
        while (waterfallPushAccum >= rowInterval && pushedCount < 3) {
            waterfallPushAccum -= rowInterval
            pushRingRow()
            if (maintainLinearWaterfall) {
                pushWaterfallRow()
            }
            pushedCount++
        }
        if (waterfallPushAccum >= rowInterval) {
            waterfallPushAccum %= rowInterval
        }
        scrollPhase = (waterfallPushAccum / rowInterval).coerceIn(0f, 0.9999f)
        return pushedCount > 0
    }

    /**
     * O(bandCount) ring-buffer append: advances [headRow] and writes only the newest row.
     */
    fun pushRingRow() {
        headRow = (headRow + 1) % historyRows
        val dstOffset = headRow * bandCount
        for (i in 0 until bandCount) {
            val b = (smoothed[i].coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255).toByte()
            latestRowBytes[i] = b
            waterfallRingBytes[dstOffset + i] = b
        }
        pendingRingUploads = (pendingRingUploads + 1).coerceAtMost(historyRows)
    }

    fun consumePendingRingUploads(): Int {
        val count = pendingRingUploads
        pendingRingUploads = 0
        return count
    }

    fun pushWaterfallRow() {
        if (waterfallBytes.isEmpty()) return
        // Shift existing rows down by 1 row (row 0 stays at top as newest spectrum)
        val rowBytes = bandCount
        System.arraycopy(
            waterfallBytes,
            0,
            waterfallBytes,
            rowBytes,
            rowBytes * (historyRows - 1)
        )
        for (i in 0 until bandCount) {
            val v = (smoothed[i].coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            waterfallBytes[i] = v.toByte()
        }
    }

    fun reset() {
        smoothed.fill(0f)
        peaks.fill(0f)
        peakHoldTimers.fill(0f)
        waterfallRingBytes.fill(0)
        latestRowBytes.fill(0)
        if (waterfallBytes.isNotEmpty()) waterfallBytes.fill(0)
        headRow = 0
        scrollPhase = 0f
        pendingRingUploads = historyRows
        leftPeak = 0f; rightPeak = 0f
        leftRms = 0f; rightRms = 0f
        leftPeakHold = 0f; rightPeakHold = 0f
        leftHoldTimer = 0f; rightHoldTimer = 0f
        waterfallPushAccum = 0f
    }

    private fun stepMeter(cur: Float, target: Float, atk: Float, dec: Float): Float {
        val next = if (target > cur) cur + (target - cur) * atk else cur + (target - cur) * dec
        return if (abs(next) < 0.002f) 0f else next.coerceIn(0f, 1f)
    }

    private fun sanitize(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f

    companion object {
        const val PEAK_HOLD_SECONDS = 0.42f
        const val PEAK_FALL_PER_SEC = 0.38f
        const val WATERFALL_ROWS_PER_SEC = 45f

        fun dbToNorm(db: Float): Float = if (!db.isFinite()) 0f else ((db + 60f) / 60f).coerceIn(0f, 1f)
    }
}
