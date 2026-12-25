package com.example.audio.engine

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import com.example.core.model.AudioEngineId
import com.example.core.model.BitDepthEncoding
import kotlin.math.max

/**
 * Genuine Android AudioTrack PCM Engine supporting:
 * - Standard High-Precision mode and Low-Latency performance mode
 * - 16-bit, 24-bit packed (API 31+), 32-bit int (API 31+), and 32-bit IEEE Float output
 * - Explicit AudioDeviceInfo output routing
 * - Real underrun counter telemetry
 */
class AudioTrackEngine(
    override val id: AudioEngineId = AudioEngineId.AUDIOTRACK_PRO,
    private val forceLowLatency: Boolean = false
) : AudioEngine {

    private var track: AudioTrack? = null
    private var activeEncoding = AudioFormat.ENCODING_PCM_16BIT
    private var activeEncodingLabel = "PCM 16-bit"
    private var activeSampleRate = 48000
    private var activeBufferFrames = 0
    private var volume = 1.0f

    private var pcm16Scratch = ShortArray(8192)
    private var pcm24Scratch = ByteArray(16384)
    private var pcm32Scratch = ByteArray(16384)

    override fun configureOutput(config: EngineOutputConfig): EngineCapabilities {
        release()

        val sr = config.sampleRateHz.coerceIn(8000, 384000)
        val chMask = AudioFormat.CHANNEL_OUT_STEREO

        val targetEncoding = pickEncoding(config.preferredBitDepth, config.sourceBitDepth)
        val encodingsToTry = listOf(
            targetEncoding,
            AudioFormat.ENCODING_PCM_FLOAT,
            AudioFormat.ENCODING_PCM_16BIT
        ).distinct()

        var created: AudioTrack? = null
        var chosenEnc = AudioFormat.ENCODING_PCM_16BIT
        var bufFrames = 0

        for (enc in encodingsToTry) {
            val minBytes = AudioTrack.getMinBufferSize(sr, chMask, enc)
            if (minBytes <= 0) continue
            val multiplier = if (forceLowLatency || config.lowLatency) 2 else 4
            val bufferBytes = max(minBytes * multiplier, 4096)

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val fmt = AudioFormat.Builder()
                .setSampleRate(sr)
                .setChannelMask(chMask)
                .setEncoding(enc)
                .build()

            val builder = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && (forceLowLatency || config.lowLatency)) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }

            val candidate = runCatching { builder.build() }.getOrNull()
            if (candidate != null && candidate.state == AudioTrack.STATE_INITIALIZED) {
                created = candidate
                chosenEnc = enc
                val bps = bytesPerSample(enc)
                bufFrames = bufferBytes / (bps * 2)
                break
            } else {
                candidate?.release()
            }
        }

        val finalTrack = created ?: throw IllegalStateException("AudioTrack failed to initialize at ${sr}Hz")
        config.preferredDevice?.let { dev ->
            runCatching { finalTrack.setPreferredDevice(dev) }
        }
        finalTrack.setVolume(volume)

        track = finalTrack
        activeEncoding = chosenEnc
        activeEncodingLabel = encodingLabel(chosenEnc)
        activeSampleRate = sr
        activeBufferFrames = bufFrames

        val latencyMs = ((bufFrames.toDouble() / sr) * 1000.0).toInt()
        return EngineCapabilities(
            id = id,
            actualEncodingLabel = activeEncodingLabel,
            bufferFrames = bufFrames,
            sampleRateHz = sr,
            latencyEstimateMs = latencyMs
        )
    }

    override fun play() {
        runCatching {
            val t = track ?: return
            if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
        }
    }

    override fun pause() {
        runCatching {
            val t = track ?: return
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause()
        }
    }

    override fun stop() {
        runCatching {
            val t = track ?: return
            t.pause()
            t.flush()
        }
    }

    override fun flush() {
        runCatching { track?.flush() }
    }

    override fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        runCatching { track?.setVolume(this.volume) }
    }

    override fun setPreferredDevice(device: AudioDeviceInfo?) {
        runCatching { track?.setPreferredDevice(device) }
    }

    override fun writeStereoFloat(buffer: FloatArray, frameCount: Int): Int {
        val t = track ?: return 0
        if (frameCount <= 0) return 0
        val sampleCount = frameCount * 2

        val written = when (activeEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                t.write(buffer, 0, sampleCount, AudioTrack.WRITE_BLOCKING) / 2
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val byteCount = sampleCount * 3
                if (pcm24Scratch.size < byteCount) pcm24Scratch = ByteArray(byteCount)
                var bi = 0
                for (i in 0 until sampleCount) {
                    val v = (buffer[i].coerceIn(-1f, 1f) * 8388607f).toInt()
                    pcm24Scratch[bi++] = (v and 0xFF).toByte()
                    pcm24Scratch[bi++] = ((v ushr 8) and 0xFF).toByte()
                    pcm24Scratch[bi++] = ((v ushr 16) and 0xFF).toByte()
                }
                t.write(pcm24Scratch, 0, byteCount, AudioTrack.WRITE_BLOCKING) / 6
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val byteCount = sampleCount * 4
                if (pcm32Scratch.size < byteCount) pcm32Scratch = ByteArray(byteCount)
                var bi = 0
                for (i in 0 until sampleCount) {
                    val v = (buffer[i].coerceIn(-1f, 1f).toDouble() * 2147483647.0).toInt()
                    pcm32Scratch[bi++] = (v and 0xFF).toByte()
                    pcm32Scratch[bi++] = ((v ushr 8) and 0xFF).toByte()
                    pcm32Scratch[bi++] = ((v ushr 16) and 0xFF).toByte()
                    pcm32Scratch[bi++] = ((v ushr 24) and 0xFF).toByte()
                }
                t.write(pcm32Scratch, 0, byteCount, AudioTrack.WRITE_BLOCKING) / 8
            }
            else -> {
                if (pcm16Scratch.size < sampleCount) pcm16Scratch = ShortArray(sampleCount)
                for (i in 0 until sampleCount) {
                    pcm16Scratch[i] = (buffer[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                }
                t.write(pcm16Scratch, 0, sampleCount, AudioTrack.WRITE_BLOCKING) / 2
            }
        }
        return max(0, written)
    }

    override fun getUnderrunCount(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { track?.underrunCount ?: 0 }.getOrDefault(0)
        } else 0

    override fun getPlaybackHeadFrames(): Long =
        runCatching { track?.playbackHeadPosition?.toLong()?.and(0xFFFFFFFFL) ?: 0L }.getOrDefault(0L)

    override fun release() {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
        track = null
    }

    private fun pickEncoding(preferred: BitDepthEncoding, sourceBitDepth: Int): Int {
        return when (preferred) {
            BitDepthEncoding.PCM_16 -> AudioFormat.ENCODING_PCM_16BIT
            BitDepthEncoding.PCM_24_PACKED ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AudioFormat.ENCODING_PCM_24BIT_PACKED
                else AudioFormat.ENCODING_PCM_FLOAT
            BitDepthEncoding.PCM_32_INT ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AudioFormat.ENCODING_PCM_32BIT
                else AudioFormat.ENCODING_PCM_FLOAT
            BitDepthEncoding.PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
            BitDepthEncoding.AUTO -> when {
                forceLowLatency -> AudioFormat.ENCODING_PCM_FLOAT
                sourceBitDepth >= 24 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> AudioFormat.ENCODING_PCM_24BIT_PACKED
                sourceBitDepth >= 24 -> AudioFormat.ENCODING_PCM_FLOAT
                else -> AudioFormat.ENCODING_PCM_16BIT
            }
        }
    }

    private fun bytesPerSample(enc: Int): Int = when (enc) {
        AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        else -> 2
    }

    private fun encodingLabel(enc: Int): String = when (enc) {
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM 32-bit Float"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit Int"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit Packed"
        else -> "PCM 16-bit Int"
    }
}
