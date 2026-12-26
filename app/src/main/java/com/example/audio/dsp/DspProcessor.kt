package com.example.audio.dsp

import com.example.core.model.DspSettings
import com.example.core.model.EqFrequencies
import com.example.core.model.EqMode
import com.example.core.model.FilterKind
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

data class SignalMeterReading(
    val peakLeftDb: Float = -96f,
    val peakRightDb: Float = -96f,
    val rmsLeftDb: Float = -96f,
    val rmsRightDb: Float = -96f,
    val clippedSamples: Long = 0L
)

/**
 * Real-time float32 stereo DSP processor:
 * Preamp -> ReplayGain -> HPF -> GEQ/PEQ Biquad Bank -> LPF -> Crossfeed -> M/S Stereo Width -> Balance -> Limiter -> Meter.
 * Fully bypassed with zero distortion when disabled or Bit-Perfect Mode is active.
 */
class DspProcessor {

    private val lock = Any()

    @Volatile
    private var settings: DspSettings = DspSettings()

    @Volatile
    private var sampleRate: Double = 48000.0

    @Volatile
    private var dirty = true

    private var eqFilters: Array<StereoBiquad> = emptyArray()
    private val hpf = StereoBiquad()
    private val lpf = StereoBiquad()
    private val bassBoostFilter = StereoBiquad()
    private val virtualizerAirFilter = StereoBiquad()
    private val crossfeedLpf = StereoBiquad()
    private var crossfeedDelayL = FloatArray(32)
    private var crossfeedDelayR = FloatArray(32)
    private var crossfeedDelayIdx = 0
    private var virtDelayL = FloatArray(336)
    private var virtDelayR = FloatArray(336)
    private var virtDelayIdx = 0

    @Volatile
    private var totalClippedSamples = 0L

    fun configure(newSettings: DspSettings, newSampleRateHz: Int) {
        synchronized(lock) {
            val sr = newSampleRateHz.coerceAtLeast(8000).toDouble()
            if (settings != newSettings || sampleRate != sr) {
                settings = newSettings
                sampleRate = sr
                dirty = true
            }
        }
    }

    fun resetState() {
        synchronized(lock) {
            eqFilters.forEach { it.reset() }
            hpf.reset()
            lpf.reset()
            bassBoostFilter.reset()
            virtualizerAirFilter.reset()
            crossfeedLpf.reset()
            crossfeedDelayL.fill(0f)
            crossfeedDelayR.fill(0f)
            crossfeedDelayIdx = 0
            virtDelayL.fill(0f)
            virtDelayR.fill(0f)
            virtDelayIdx = 0
            totalClippedSamples = 0L
        }
    }

    private fun rebuildFiltersLocked(s: DspSettings, sr: Double) {
        if (!dirty) return

        val freqs = when (s.eqMode) {
            EqMode.BAND_10 -> EqFrequencies.BAND_10
            EqMode.BAND_20 -> EqFrequencies.BAND_20
            EqMode.BAND_31 -> EqFrequencies.BAND_31
            EqMode.PARAMETRIC -> s.parametricBands.map { it.frequencyHz }
        }
        val qDefault = when (s.eqMode) {
            EqMode.BAND_10 -> 1.41
            EqMode.BAND_20 -> 2.87
            EqMode.BAND_31 -> 4.32
            EqMode.PARAMETRIC -> 1.0
        }

        val targetFilters = if (eqFilters.size == freqs.size) {
            eqFilters
        } else {
            Array(freqs.size) { StereoBiquad() }
        }

        if (s.eqMode == EqMode.PARAMETRIC) {
            s.parametricBands.forEachIndexed { idx, band ->
                if (idx < targetFilters.size) {
                    when (band.filterType) {
                        FilterKind.PEAKING -> targetFilters[idx].setPeaking(sr, band.frequencyHz.toDouble(), band.gainDb.toDouble(), band.q.toDouble())
                        FilterKind.LOW_SHELF -> targetFilters[idx].setLowShelf(sr, band.frequencyHz.toDouble(), band.gainDb.toDouble(), band.q.toDouble())
                        FilterKind.HIGH_SHELF -> targetFilters[idx].setHighShelf(sr, band.frequencyHz.toDouble(), band.gainDb.toDouble(), band.q.toDouble())
                    }
                }
            }
        } else {
            val gains = s.currentEqGains()
            freqs.forEachIndexed { idx, f ->
                val g = gains.getOrElse(idx) { 0f }.toDouble()
                targetFilters[idx].setPeaking(sr, f.toDouble(), g, qDefault)
            }
        }
        eqFilters = targetFilters

        if (s.highPassEnabled) hpf.setHighPass(sr, s.highPassFreqHz.toDouble())
        if (s.lowPassEnabled) lpf.setLowPass(sr, s.lowPassFreqHz.toDouble())

        // Real Bass Boost: RBJ low-shelf @ 85 Hz (0..12 dB)
        if (s.bassBoostEnabled && s.bassBoostDb > 0.05f) {
            bassBoostFilter.setLowShelf(sr, 85.0, s.bassBoostDb.coerceIn(0f, 12f).toDouble(), 0.85)
        } else {
            bassBoostFilter.setLowShelf(sr, 85.0, 0.0, 0.85)
        }

        // Real Headphone Virtualizer: subtle 4.5 kHz air lift + ~7 ms Haas ambience delay
        if (s.virtualizerEnabled && s.virtualizerLevel > 0.01f) {
            val airDb = s.virtualizerLevel.coerceIn(0f, 1f).toDouble() * 3.0
            virtualizerAirFilter.setHighShelf(sr, 4500.0, airDb, 0.7071)
        } else {
            virtualizerAirFilter.setHighShelf(sr, 4500.0, 0.0, 0.7071)
        }
        val virtDelaySamples = (sr * 0.007).toInt().coerceIn(32, 2048)
        if (virtDelayL.size != virtDelaySamples) {
            virtDelayL = FloatArray(virtDelaySamples)
            virtDelayR = FloatArray(virtDelaySamples)
            virtDelayIdx = 0
        }

        // Crossfeed delay (~300 microseconds) & ~700 Hz LPF
        val delaySamples = (sr * 0.0003).toInt().coerceIn(4, 128)
        if (crossfeedDelayL.size != delaySamples) {
            crossfeedDelayL = FloatArray(delaySamples)
            crossfeedDelayR = FloatArray(delaySamples)
            crossfeedDelayIdx = 0
        }
        crossfeedLpf.setLowPass(sr, 700.0, 0.7071)

        dirty = false
    }

    /**
     * Processes [frameCount] interleaved stereo float frames in place.
     * When [bitPerfectBypass] is true, samples are left completely untouched and only metered.
     */
    fun process(
        stereoBuffer: FloatArray,
        frameCount: Int,
        trackReplayGainDb: Float,
        bitPerfectBypass: Boolean
    ): SignalMeterReading = synchronized(lock) {
        val s = settings
        val sr = sampleRate
        val active = !bitPerfectBypass && s.enabled
        if (active) rebuildFiltersLocked(s, sr)

        val bassHeadroomDb = if (active && s.bassBoostEnabled && s.bassBoostDb > 0.05f) {
            -s.bassBoostDb.coerceIn(0f, 12f) * 0.25f
        } else 0f
        val preampLinear = if (active) {
            val rg = if (s.replayGainEnabled) trackReplayGainDb + s.replayGainOffsetDb else 0f
            10.0.pow((s.preampDb + rg + bassHeadroomDb) / 20.0).toFloat()
        } else 1.0f

        val leftGain = if (active && s.channelBalance > 0f) 1f - s.channelBalance else 1f
        val rightGain = if (active && s.channelBalance < 0f) 1f + s.channelBalance else 1f
        val width = if (active) s.stereoWidth else 1f
        val useEq = active && s.eqEnabled
        val useBass = active && s.bassBoostEnabled && s.bassBoostDb > 0.05f
        val useVirt = active && s.virtualizerEnabled && s.virtualizerLevel > 0.01f
        val virtAmt = s.virtualizerLevel.coerceIn(0f, 1f).toDouble() * 0.28
        val useHpf = active && s.highPassEnabled
        val useLpf = active && s.lowPassEnabled
        val useCrossfeed = active && s.crossfeedEnabled && s.crossfeedLevel > 0.01f
        val cfAmt = s.crossfeedLevel.coerceIn(0f, 0.7f)
        val useLimiter = active && s.limiterEnabled
        val limThresh = 10.0.pow(s.limiterThresholdDb / 20.0).toFloat().coerceIn(0.25f, 0.999f)

        var peakL = 0f
        var peakR = 0f
        var sumSqL = 0.0
        var sumSqR = 0.0
        var clipped = 0L

        for (i in 0 until frameCount) {
            var l = stereoBuffer[i * 2].toDouble()
            var r = stereoBuffer[i * 2 + 1].toDouble()

            if (active) {
                l *= preampLinear
                r *= preampLinear

                if (useHpf) {
                    l = hpf.processLeft(l)
                    r = hpf.processRight(r)
                }
                if (useBass) {
                    l = bassBoostFilter.processLeft(l)
                    r = bassBoostFilter.processRight(r)
                }
                if (useEq) {
                    for (b in eqFilters) {
                        l = b.processLeft(l)
                        r = b.processRight(r)
                    }
                }
                if (useLpf) {
                    l = lpf.processLeft(l)
                    r = lpf.processRight(r)
                }

                // Crossfeed (delayed low-passed opposite channel)
                if (useCrossfeed) {
                    val dIdx = crossfeedDelayIdx
                    val prevL = crossfeedDelayL[dIdx].toDouble()
                    val prevR = crossfeedDelayR[dIdx].toDouble()
                    crossfeedDelayL[dIdx] = l.toFloat()
                    crossfeedDelayR[dIdx] = r.toFloat()
                    crossfeedDelayIdx = (dIdx + 1) % crossfeedDelayL.size
                    val bleedL = crossfeedLpf.processLeft(prevR) * cfAmt
                    val bleedR = crossfeedLpf.processRight(prevL) * cfAmt
                    val norm = 1.0 / (1.0 + cfAmt * 0.45)
                    l = (l + bleedL) * norm
                    r = (r + bleedR) * norm
                }

                // Headphone Virtualizer (Haas 7 ms decorrelated ambience + high-shelf air)
                if (useVirt) {
                    val vIdx = virtDelayIdx
                    val delayedL = virtDelayL[vIdx].toDouble()
                    val delayedR = virtDelayR[vIdx].toDouble()
                    virtDelayL[vIdx] = l.toFloat()
                    virtDelayR[vIdx] = r.toFloat()
                    virtDelayIdx = (vIdx + 1) % virtDelayL.size
                    val norm = 1.0 / (1.0 + virtAmt * 0.5)
                    l = virtualizerAirFilter.processLeft((l + delayedL * virtAmt - delayedR * virtAmt * 0.6) * norm)
                    r = virtualizerAirFilter.processRight((r + delayedR * virtAmt - delayedL * virtAmt * 0.6) * norm)
                }

                // Mid/Side stereo width
                if (width != 1.0f) {
                    val mid = 0.5 * (l + r)
                    val side = 0.5 * (l - r) * width
                    l = mid + side
                    r = mid - side
                }

                l *= leftGain
                r *= rightGain

                if (!l.isFinite()) l = 0.0
                if (!r.isFinite()) r = 0.0

                // Soft-knee limiter to protect headroom
                if (useLimiter) {
                    if (abs(l) > limThresh) {
                        val sign = if (l >= 0) 1.0 else -1.0
                        l = sign * (limThresh + (1.0 - limThresh) * tanh((abs(l) - limThresh) / (1.0 - limThresh)))
                    }
                    if (abs(r) > limThresh) {
                        val sign = if (r >= 0) 1.0 else -1.0
                        r = sign * (limThresh + (1.0 - limThresh) * tanh((abs(r) - limThresh) / (1.0 - limThresh)))
                    }
                }

                if (abs(l) > 1.0 || abs(r) > 1.0) clipped++
                l = l.coerceIn(-1.0, 1.0)
                r = r.coerceIn(-1.0, 1.0)

                stereoBuffer[i * 2] = l.toFloat()
                stereoBuffer[i * 2 + 1] = r.toFloat()
            }

            val al = abs(l).toFloat()
            val ar = abs(r).toFloat()
            if (al > peakL) peakL = al
            if (ar > peakR) peakR = ar
            sumSqL += l * l
            sumSqR += r * r
        }

        if (clipped > 0) totalClippedSamples += clipped

        val rmsL = if (frameCount > 0) sqrt(sumSqL / frameCount).toFloat() else 0f
        val rmsR = if (frameCount > 0) sqrt(sumSqR / frameCount).toFloat() else 0f

        return SignalMeterReading(
            peakLeftDb = linearToDb(peakL),
            peakRightDb = linearToDb(peakR),
            rmsLeftDb = linearToDb(rmsL),
            rmsRightDb = linearToDb(rmsR),
            clippedSamples = totalClippedSamples
        )
    }

    private fun linearToDb(v: Float): Float =
        if (v <= 0.000016f) -96f else max(-96f, 20f * log10(v))
}
