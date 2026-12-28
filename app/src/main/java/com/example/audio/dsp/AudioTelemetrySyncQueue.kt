package com.example.audio.dsp

/**
 * Fixed-capacity, pre-allocated ring queue that aligns computed FFT, oscilloscope waveform,
 * and dB meter snapshots with the actual audible playback frame across buffered native engines
 * (Oboe C++ NDK, AAudio Direct C++ NDK, AudioTrack, and FFmpeg).
 *
 * Producer pushes snapshots stamped with the cumulative written frame index;
 * UI ticker reads the latest snapshot whose frame index has reached the audio output head.
 */
class AudioTelemetrySyncQueue(
    private val capacity: Int = 256,
    private val bandCount: Int = 40,
    private val waveformSize: Int = 128
) {
    class SyncedFrameSnapshot(
        val spectrum: FloatArray,
        val waveform: FloatArray,
        val meters: SignalMeterReading
    )

    private val lock = Any()
    private val frameIndices = LongArray(capacity)
    private val spectrumSlots = Array(capacity) { FloatArray(bandCount) }
    private val waveformSlots = Array(capacity) { FloatArray(waveformSize) }
    private val meterSlots = Array(capacity) { SignalMeterReading() }

    private var head = 0 // oldest unread index
    private var count = 0
    private var hasLastEmitted = false
    private val lastSpectrum = FloatArray(bandCount)
    private val lastWaveform = FloatArray(waveformSize)
    private var lastMeters = SignalMeterReading()

    fun clear() {
        synchronized(lock) {
            head = 0
            count = 0
            hasLastEmitted = false
            lastSpectrum.fill(0f)
            lastWaveform.fill(0f)
            lastMeters = SignalMeterReading()
        }
    }

    fun push(
        endFrame: Long,
        spectrum: FloatArray,
        waveform: FloatArray,
        meters: SignalMeterReading
    ) {
        synchronized(lock) {
            val writeIdx = if (count < capacity) {
                (head + count) % capacity
            } else {
                // Drop oldest slot safely if producer ever outruns capacity
                val idx = head
                head = (head + 1) % capacity
                count--
                idx
            }
            frameIndices[writeIdx] = endFrame
            val dstSpec = spectrumSlots[writeIdx]
            dstSpec.fill(0f)
            System.arraycopy(spectrum, 0, dstSpec, 0, minOf(spectrum.size, bandCount))

            val dstWave = waveformSlots[writeIdx]
            dstWave.fill(0f)
            System.arraycopy(waveform, 0, dstWave, 0, minOf(waveform.size, waveformSize))

            meterSlots[writeIdx] = meters
            count++
        }
    }

    /**
     * Returns the latest telemetry snapshot whose frame index is <= [audibleFrame].
     * Advances the read pointer past older slots while preserving the current slot if
     * playback hasn't reached the next queued chunk yet.
     */
    fun pollAt(audibleFrame: Long): SyncedFrameSnapshot? {
        synchronized(lock) {
            var matched = false
            while (count > 0 && frameIndices[head] <= audibleFrame) {
                val idx = head
                System.arraycopy(spectrumSlots[idx], 0, lastSpectrum, 0, bandCount)
                System.arraycopy(waveformSlots[idx], 0, lastWaveform, 0, waveformSize)
                lastMeters = meterSlots[idx]
                hasLastEmitted = true
                matched = true
                head = (head + 1) % capacity
                count--
            }
            if (!hasLastEmitted && count > 0) {
                // Startup frame before the first chunk finishes draining
                val idx = head
                System.arraycopy(spectrumSlots[idx], 0, lastSpectrum, 0, bandCount)
                System.arraycopy(waveformSlots[idx], 0, lastWaveform, 0, waveformSize)
                lastMeters = meterSlots[idx]
                hasLastEmitted = true
                matched = true
            }
            if (!hasLastEmitted && !matched) return null
            return SyncedFrameSnapshot(
                spectrum = lastSpectrum.copyOf(),
                waveform = lastWaveform.copyOf(),
                meters = lastMeters
            )
        }
    }
}
