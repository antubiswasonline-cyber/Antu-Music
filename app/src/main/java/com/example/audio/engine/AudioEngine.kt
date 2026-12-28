package com.example.audio.engine

import android.media.AudioDeviceInfo
import com.example.core.model.AudioEngineId
import com.example.core.model.BitDepthEncoding

data class EngineOutputConfig(
    val sampleRateHz: Int,
    val channels: Int = 2,
    val preferredBitDepth: BitDepthEncoding = BitDepthEncoding.AUTO,
    val sourceBitDepth: Int = 16,
    val preferredDevice: AudioDeviceInfo? = null,
    val lowLatency: Boolean = false
)

data class EngineCapabilities(
    val id: AudioEngineId,
    val actualEncodingLabel: String,
    val bufferFrames: Int,
    val sampleRateHz: Int,
    val latencyEstimateMs: Int
)

interface AudioEngine {
    val id: AudioEngineId

    fun configureOutput(config: EngineOutputConfig): EngineCapabilities
    fun play()
    fun pause()
    fun stop()
    fun flush()
    fun setVolume(volume: Float)
    fun setPreferredDevice(device: AudioDeviceInfo?)

    /**
     * Writes [frameCount] interleaved stereo Float32 frames in [-1f, 1f].
     * Returns number of frames accepted.
     */
    fun writeStereoFloat(buffer: FloatArray, frameCount: Int): Int

    fun getUnderrunCount(): Int
    fun getPlaybackHeadFrames(): Long
    /** Number of frames currently buffered ahead of the audio callback / hardware output. */
    fun getQueuedFrames(): Int = 0
    fun release()
}
