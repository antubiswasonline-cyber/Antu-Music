package com.example.audio.engine

import android.media.AudioDeviceInfo
import android.os.Build
import com.example.core.model.AudioEngineId
import com.example.core.model.BitDepthEncoding
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.EngineStatusSnapshot

/**
 * Phase 3: Standalone Android AAudio Direct Native C++ Engine (via NDK, CMake, dlopen/dlsym, and JNI).
 *
 * Uses dynamic `dlopen("libaaudio.so")` inside `libantu_aaudio.so` so devices on API 24–25
 * gracefully report UNSUPPORTED without crashing on missing symbols, while Android 8.0+ (API 26+)
 * devices get direct AAudio Exclusive/Low-Latency streams with a lock-free SPSC ring buffer.
 */
class AAudioNativeEngine : AudioEngine {
    override val id: AudioEngineId = AudioEngineId.AAUDIO_NATIVE

    @Volatile
    private var nativeHandle: Long = 0L
    private val handleLock = Any()
    private var activeSampleRate: Int = 48000
    private var activeBufferFrames: Int = 0
    private var activeEncodingLabel: String = "PCM 32-bit Float"
    private var activeBackendDetail: String = "AAudio"
    private var volume: Float = 1.0f

    init {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw UnsupportedOperationException("AAudio requires Android 8.0 (API 26+); device is API ${Build.VERSION.SDK_INT}")
        }
        if (isNativeLibraryLoaded()) {
            nativeHandle = nativeCreate()
        } else {
            throw UnsatisfiedLinkError("libantu_aaudio.so failed to load: ${loadError ?: "unknown"}")
        }
    }

    override fun configureOutput(config: EngineOutputConfig): EngineCapabilities {
        check(nativeHandle != 0L) { "AAudio native handle already released" }
        val requestFloat = config.preferredBitDepth != BitDepthEncoding.PCM_16
        val deviceId = config.preferredDevice?.id ?: 0

        val raw = nativeOpen(
            handle = nativeHandle,
            sampleRateHz = config.sampleRateHz.coerceIn(8000, 384000),
            deviceId = deviceId,
            lowLatency = config.lowLatency,
            requestFloat = requestFloat
        )
        if (!raw.startsWith("OK|")) {
            val err = raw.removePrefix("ERR|").ifBlank { "Unknown AAudio open error" }
            throw IllegalStateException(err)
        }

        // Format: OK|sampleRate|bufferFrames|framesPerBurst|sharingMode|formatLabel
        val parts = raw.split("|")
        val sr = parts.getOrNull(1)?.toIntOrNull() ?: config.sampleRateHz
        val bufFrames = parts.getOrNull(2)?.toIntOrNull() ?: 0
        val burst = parts.getOrNull(3)?.toIntOrNull() ?: 0
        val sharing = parts.getOrNull(4) ?: "Shared"
        val fmtLabel = parts.getOrNull(5) ?: "PCM 32-bit Float"

        activeSampleRate = sr
        activeBufferFrames = bufFrames
        activeEncodingLabel = "$fmtLabel (AAudio/$sharing)"
        activeBackendDetail = "AAudio Direct · $sharing · burst=${burst}f"

        nativeSetVolume(nativeHandle, volume)

        val latencyMs = if (sr > 0) ((bufFrames.toDouble() / sr) * 1000.0).toInt() else 0
        return EngineCapabilities(
            id = id,
            actualEncodingLabel = activeEncodingLabel,
            bufferFrames = bufFrames,
            sampleRateHz = sr,
            latencyEstimateMs = latencyMs
        )
    }

    override fun play() {
        if (nativeHandle != 0L) nativePlay(nativeHandle)
    }

    override fun pause() {
        if (nativeHandle != 0L) nativePause(nativeHandle)
    }

    override fun stop() {
        if (nativeHandle != 0L) nativeStop(nativeHandle)
    }

    override fun flush() {
        if (nativeHandle != 0L) nativeFlush(nativeHandle)
    }

    override fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        if (nativeHandle != 0L) nativeSetVolume(nativeHandle, this.volume)
    }

    override fun setPreferredDevice(device: AudioDeviceInfo?) {
        if (nativeHandle != 0L) nativeSetDevice(nativeHandle, device?.id ?: 0)
    }

    override fun writeStereoFloat(buffer: FloatArray, frameCount: Int): Int {
        if (nativeHandle == 0L || frameCount <= 0) return 0
        return nativeWriteStereoFloat(nativeHandle, buffer, frameCount)
    }

    override fun getUnderrunCount(): Int =
        if (nativeHandle != 0L) nativeGetUnderrunCount(nativeHandle) else 0

    override fun getPlaybackHeadFrames(): Long =
        if (nativeHandle != 0L) nativeGetPlaybackHeadFrames(nativeHandle) else 0L

    override fun getQueuedFrames(): Int =
        if (nativeHandle != 0L) nativeGetQueuedFrames(nativeHandle).coerceAtLeast(0) else 0

    fun getBackendDetail(): String = activeBackendDetail

    override fun release() {
        val h = synchronized(handleLock) {
            val cur = nativeHandle
            nativeHandle = 0L
            cur
        }
        if (h != 0L) {
            runCatching { nativeDestroy(h) }
        }
    }

    protected fun finalize() {
        release()
    }

    private external fun nativeOpen(
        handle: Long,
        sampleRateHz: Int,
        deviceId: Int,
        lowLatency: Boolean,
        requestFloat: Boolean
    ): String

    private external fun nativePlay(handle: Long)
    private external fun nativePause(handle: Long)
    private external fun nativeStop(handle: Long)
    private external fun nativeFlush(handle: Long)
    private external fun nativeSetVolume(handle: Long, volume: Float)
    private external fun nativeSetDevice(handle: Long, deviceId: Int)
    private external fun nativeWriteStereoFloat(handle: Long, buffer: FloatArray, frameCount: Int): Int
    private external fun nativeGetUnderrunCount(handle: Long): Int
    private external fun nativeGetPlaybackHeadFrames(handle: Long): Long
    private external fun nativeGetQueuedFrames(handle: Long): Int
    private external fun nativeDestroy(handle: Long)

    companion object {
        @Volatile
        private var loadAttempted = false

        @Volatile
        private var loaded = false

        @Volatile
        private var loadError: String? = null

        fun isNativeLibraryLoaded(): Boolean {
            if (loadAttempted) return loaded
            synchronized(this) {
                if (loadAttempted) return loaded
                loadAttempted = true
                try {
                    System.loadLibrary("antu_aaudio")
                    loaded = true
                    loadError = null
                } catch (t: Throwable) {
                    loaded = false
                    loadError = t.message ?: t::class.java.simpleName
                }
                return loaded
            }
        }

        fun checkAvailability(): EngineStatusSnapshot {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return EngineStatusSnapshot(
                    id = AudioEngineId.AAUDIO_NATIVE,
                    status = EngineRuntimeStatus.UNSUPPORTED,
                    detail = "AAudio requires Android 8.0 (API 26+); device is API ${Build.VERSION.SDK_INT}"
                )
            }
            if (!isNativeLibraryLoaded()) {
                return EngineStatusSnapshot(
                    id = AudioEngineId.AAUDIO_NATIVE,
                    status = EngineRuntimeStatus.NOT_INSTALLED,
                    detail = "libantu_aaudio.so not loaded (${loadError ?: "missing native ABI"})",
                    lastError = loadError
                )
            }
            return try {
                val report = nativeProbeCapabilities()
                when {
                    report.startsWith("OK|") -> EngineStatusSnapshot(
                        id = AudioEngineId.AAUDIO_NATIVE,
                        status = EngineRuntimeStatus.AVAILABLE,
                        detail = report.removePrefix("OK|")
                    )
                    report.startsWith("UNSUPPORTED|") -> EngineStatusSnapshot(
                        id = AudioEngineId.AAUDIO_NATIVE,
                        status = EngineRuntimeStatus.UNSUPPORTED,
                        detail = report.removePrefix("UNSUPPORTED|")
                    )
                    else -> {
                        val err = report.removePrefix("ERROR|").trim()
                        EngineStatusSnapshot(
                            id = AudioEngineId.AAUDIO_NATIVE,
                            status = EngineRuntimeStatus.ERROR,
                            detail = "AAudio probe failed: $err",
                            lastError = err
                        )
                    }
                }
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                EngineStatusSnapshot(
                    id = AudioEngineId.AAUDIO_NATIVE,
                    status = EngineRuntimeStatus.ERROR,
                    detail = "AAudio JNI probe error",
                    lastError = msg
                )
            }
        }

        @JvmStatic
        private external fun nativeProbeCapabilities(): String

        @JvmStatic
        private external fun nativeCreate(): Long
    }
}
