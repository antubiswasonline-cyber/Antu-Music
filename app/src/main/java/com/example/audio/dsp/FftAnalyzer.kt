package com.example.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time 1024-point Hann-windowed Radix-2 FFT analyzer computed directly from live PCM samples.
 * Never produces fake/simulated bars — decays cleanly to floor when audio stops.
 */
class FftAnalyzer(
    private val fftSize: Int = 1024,
    val bandCount: Int = 40
) {
    private val window = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val sampleRing = FloatArray(fftSize)
    private var ringPos = 0

    private val lock = Any()
    private val latestMagnitudes = FloatArray(bandCount)
    private val latestWaveform = FloatArray(128)
    private val tempWave = FloatArray(128)

    @Volatile private var latestPeakLeftDb = -96f
    @Volatile private var latestPeakRightDb = -96f
    @Volatile private var latestRmsLeftDb = -96f
    @Volatile private var latestRmsRightDb = -96f
    @Volatile private var latestClippedSamples = 0L

    fun pushStereo(
        stereoBuffer: FloatArray,
        frameCount: Int,
        meters: SignalMeterReading? = null,
        sampleRateHz: Int = 48000
    ) {
        if (frameCount <= 0) return
        val safeFrames = frameCount.coerceAtMost(stereoBuffer.size / 2)
        if (safeFrames <= 0) return
        val sr = sampleRateHz.coerceIn(8000, 384000).toDouble()

        synchronized(lock) {
            for (i in 0 until safeFrames) {
                val l = stereoBuffer[i * 2]
                val r = stereoBuffer[i * 2 + 1]
                val mono = if (l.isFinite() && r.isFinite()) 0.5f * (l + r) else 0f
                sampleRing[ringPos] = mono
                ringPos = (ringPos + 1) % fftSize
            }

            // Build a stabilized, anti-aliased 128-point oscilloscope window from sampleRing.
            // Use a rising zero-crossing trigger in the first 256 samples for rock-steady phase lock.
            val viewSpan = 512.coerceAtMost(fftSize - 1)
            val triggerSearchMax = (fftSize - viewSpan - 1).coerceIn(1, 256)
            var triggerOffset = 0
            for (s in 1 until triggerSearchMax) {
                val prev = sampleRing[(ringPos + s - 1) % fftSize]
                val curr = sampleRing[(ringPos + s) % fftSize]
                if (prev <= 0f && curr > 0f) {
                    triggerOffset = s
                    break
                }
            }

            // Box-average each 4-sample window into 128 points to eliminate aliasing spikes
            val samplesPerPoint = (viewSpan / 128).coerceAtLeast(1)
            for (p in 0 until 128) {
                var sum = 0f
                val baseIdx = triggerOffset + p * samplesPerPoint
                for (k in 0 until samplesPerPoint) {
                    sum += sampleRing[(ringPos + baseIdx + k) % fftSize]
                }
                tempWave[p] = (sum / samplesPerPoint).coerceIn(-1f, 1f)
            }

            // Apply gentle 3-tap spatial smoothing + temporal damping for organic analog motion
            for (p in 0 until 128) {
                val left = tempWave[(p - 1).coerceAtLeast(0)]
                val mid = tempWave[p]
                val right = tempWave[(p + 1).coerceAtMost(127)]
                val smoothed = left * 0.20f + mid * 0.60f + right * 0.20f
                latestWaveform[p] = latestWaveform[p] * 0.42f + smoothed * 0.58f
            }

            // Run FFT
            for (i in 0 until fftSize) {
                val src = (ringPos + i) % fftSize
                real[i] = sampleRing[src] * window[i]
                imag[i] = 0f
            }
            computeFft(real, imag)

            val half = fftSize / 2
            val magScale = fftSize * 0.25f
            val nyquist = sr * 0.5
            val binHz = sr / fftSize
            val minFreq = 30.0.coerceAtMost(nyquist * 0.25)
            val maxFreq = 20000.0.coerceAtMost(nyquist).coerceAtLeast(minFreq * 2.0)
            val freqRatio = maxFreq / minFreq

            for (b in 0 until bandCount) {
                val fLo = minFreq * freqRatio.pow(b.toDouble() / bandCount)
                val fHi = minFreq * freqRatio.pow((b + 1).toDouble() / bandCount)
                val loBinF = (fLo / binHz).coerceIn(1.0, (half - 1).toDouble())
                val hiBinF = (fHi / binHz).coerceIn(loBinF, (half - 1).toDouble())

                var maxMag = 0f
                if (hiBinF - loBinF < 1.0) {
                    // Interpolate smoothly between adjacent FFT bins so low-end bands remain distinct
                    val midBinF = 0.5 * (loBinF + hiBinF)
                    val k0 = midBinF.toInt().coerceIn(1, half - 2)
                    val k1 = k0 + 1
                    val frac = (midBinF - k0).toFloat()
                    val m0 = sqrt(real[k0] * real[k0] + imag[k0] * imag[k0]) / magScale
                    val m1 = sqrt(real[k1] * real[k1] + imag[k1] * imag[k1]) / magScale
                    maxMag = m0 + (m1 - m0) * frac
                } else {
                    val loBin = loBinF.toInt().coerceIn(1, half - 1)
                    val hiBin = kotlin.math.ceil(hiBinF).toInt().coerceIn(loBin + 1, half)
                    for (k in loBin until hiBin) {
                        val m = sqrt(real[k] * real[k] + imag[k] * imag[k]) / magScale
                        if (m > maxMag) maxMag = m
                    }
                }
                val db = if (maxMag <= 1e-5f) -72f else (20f * log10(maxMag)).coerceIn(-72f, 0f)
                val norm = ((db + 72f) / 72f).coerceIn(0f, 1f)
                // Smooth attack/decay
                val prev = latestMagnitudes[b]
                latestMagnitudes[b] = if (norm > prev) norm else prev * 0.80f + norm * 0.20f
            }

            if (meters != null) {
                latestPeakLeftDb = meters.peakLeftDb
                latestPeakRightDb = meters.peakRightDb
                latestRmsLeftDb = meters.rmsLeftDb
                latestRmsRightDb = meters.rmsRightDb
                latestClippedSamples = meters.clippedSamples
            }
        }
    }

    fun decay() {
        synchronized(lock) {
            for (b in 0 until bandCount) {
                latestMagnitudes[b] *= 0.84f
                if (latestMagnitudes[b] < 0.01f) latestMagnitudes[b] = 0f
            }
            for (i in latestWaveform.indices) {
                latestWaveform[i] *= 0.84f
                if (abs(latestWaveform[i]) < 0.002f) latestWaveform[i] = 0f
            }
            latestPeakLeftDb = if (latestPeakLeftDb <= -95f) -96f else max(-96f, latestPeakLeftDb - 4.5f)
            latestPeakRightDb = if (latestPeakRightDb <= -95f) -96f else max(-96f, latestPeakRightDb - 4.5f)
            latestRmsLeftDb = if (latestRmsLeftDb <= -95f) -96f else max(-96f, latestRmsLeftDb - 4.5f)
            latestRmsRightDb = if (latestRmsRightDb <= -95f) -96f else max(-96f, latestRmsRightDb - 4.5f)
        }
    }

    fun reset() {
        synchronized(lock) {
            sampleRing.fill(0f)
            ringPos = 0
            latestMagnitudes.fill(0f)
            latestWaveform.fill(0f)
            tempWave.fill(0f)
            latestPeakLeftDb = -96f
            latestPeakRightDb = -96f
            latestRmsLeftDb = -96f
            latestRmsRightDb = -96f
            latestClippedSamples = 0L
        }
    }

    fun snapshotSpectrum(): FloatArray = synchronized(lock) { latestMagnitudes.copyOf() }
    fun snapshotWaveform(): FloatArray = synchronized(lock) { latestWaveform.copyOf() }

    fun snapshotMeters(): SignalMeterReading = SignalMeterReading(
        peakLeftDb = latestPeakLeftDb,
        peakRightDb = latestPeakRightDb,
        rmsLeftDb = latestRmsLeftDb,
        rmsRightDb = latestRmsRightDb,
        clippedSamples = latestClippedSamples
    )

    private fun computeFft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenRe = cos(ang).toFloat()
            val wLenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
