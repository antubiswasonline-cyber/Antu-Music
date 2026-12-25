package com.example.audio.engine

import com.example.core.model.AudioEngineId
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.EngineStatusSnapshot

enum class FfmpegPcmFormat(val ordinalValue: Int, val label: String) {
    PCM_S16(0, "PCM 16-bit Int"),
    PCM_S24_PACKED(1, "PCM 24-bit Packed"),
    PCM_S32(2, "PCM 32-bit Int"),
    PCM_FLOAT32(3, "PCM 32-bit Float")
}

data class FfmpegOpenResult(
    val sampleRateHz: Int,
    val channels: Int,
    val sourceBitDepth: Int,
    val durationMs: Long,
    val codecName: String
)

/**
 * Phase 4: Kotlin JNI bridge to `libantu_ffmpeg.so` (native C++ libavformat/libavcodec/libswresample pipeline).
 *
 * Honestly distinguishes:
 * - `AVAILABLE`: Prebuilt LGPL FFmpeg `.so` libraries and headers were linked at build time (`ANTU_HAS_FFMPEG=1`).
 * - `NOT_INSTALLED`: Prebuilt FFmpeg binaries were absent at build time (`ANTU_HAS_FFMPEG=0`) or JNI failed to load.
 */
class FfmpegNativeBridge {

    private var nativeHandle: Long = 0L

    init {
        if (!isNativeLibraryLoaded()) {
            throw UnsatisfiedLinkError("libantu_ffmpeg.so not loaded: ${loadError ?: "unknown"}")
        }
        if (!isFfmpegLinked()) {
            throw IllegalStateException("FFmpeg prebuilt shared libraries are not linked (ANTU_HAS_FFMPEG=0)")
        }
        nativeHandle = nativeCreate()
    }

    fun open(
        pathOrUrl: String,
        targetSampleRateHz: Int = 0,
        outputFormat: FfmpegPcmFormat = FfmpegPcmFormat.PCM_FLOAT32
    ): FfmpegOpenResult {
        check(nativeHandle != 0L) { "FFmpeg native handle already released" }
        val raw = nativeOpen(nativeHandle, pathOrUrl, targetSampleRateHz, outputFormat.ordinalValue)
        if (!raw.startsWith("OK|")) {
            throw IllegalStateException(raw.removePrefix("ERR|").ifBlank { "FFmpeg open failed" })
        }
        // Format: OK|sampleRate|channels|bitDepth|durationMs|codecName
        val parts = raw.split("|")
        return FfmpegOpenResult(
            sampleRateHz = parts.getOrNull(1)?.toIntOrNull() ?: 48000,
            channels = parts.getOrNull(2)?.toIntOrNull() ?: 2,
            sourceBitDepth = parts.getOrNull(3)?.toIntOrNull() ?: 16,
            durationMs = parts.getOrNull(4)?.toLongOrNull() ?: 0L,
            codecName = parts.getOrNull(5) ?: "ffmpeg"
        )
    }

    fun decodeStereoFloat(outBuffer: FloatArray, maxFrames: Int): Int {
        if (nativeHandle == 0L || maxFrames <= 0) return -1
        return nativeDecodeStereoFloat(nativeHandle, outBuffer, maxFrames)
    }

    fun decodePcmBytes(outBuffer: ByteArray, maxFrames: Int): Int {
        if (nativeHandle == 0L || maxFrames <= 0) return -1
        return nativeDecodePcmBytes(nativeHandle, outBuffer, maxFrames)
    }

    fun seekToMs(targetMs: Long): Boolean {
        if (nativeHandle == 0L) return false
        return nativeSeekToMs(nativeHandle, targetMs.coerceAtLeast(0L))
    }

    fun release() {
        val h = nativeHandle
        nativeHandle = 0L
        if (h != 0L) {
            runCatching { nativeDestroy(h) }
        }
    }

    protected fun finalize() {
        release()
    }

    private external fun nativeOpen(
        handle: Long,
        pathOrUrl: String,
        targetSampleRateHz: Int,
        outputFormatOrdinal: Int
    ): String

    private external fun nativeDecodeStereoFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    private external fun nativeDecodePcmBytes(handle: Long, outBuffer: ByteArray, maxFrames: Int): Int
    private external fun nativeSeekToMs(handle: Long, targetMs: Long): Boolean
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
                    // Load prebuilt FFmpeg libs first when present so symbol dependencies resolve cleanly
                    listOf("avutil", "swresample", "avcodec", "avformat").forEach { lib ->
                        runCatching { System.loadLibrary(lib) }
                    }
                    System.loadLibrary("antu_ffmpeg")
                    loaded = true
                    loadError = null
                } catch (t: Throwable) {
                    loaded = false
                    loadError = t.message ?: t::class.java.simpleName
                }
                return loaded
            }
        }

        fun isFfmpegLinked(): Boolean {
            if (!isNativeLibraryLoaded()) return false
            return runCatching { nativeIsLinked() }.getOrDefault(false)
        }

        fun checkAvailability(): EngineStatusSnapshot {
            if (!isNativeLibraryLoaded()) {
                return EngineStatusSnapshot(
                    id = AudioEngineId.FFMPEG_CUSTOM,
                    status = EngineRuntimeStatus.NOT_INSTALLED,
                    detail = "libantu_ffmpeg.so not loaded (${loadError ?: "missing ABI"})",
                    lastError = loadError
                )
            }
            return try {
                val report = nativeProbeInfo()
                if (nativeIsLinked() && report.startsWith("OK|")) {
                    EngineStatusSnapshot(
                        id = AudioEngineId.FFMPEG_CUSTOM,
                        status = EngineRuntimeStatus.AVAILABLE,
                        detail = "INSTALLED · ${report.removePrefix("OK|")}"
                    )
                } else {
                    EngineStatusSnapshot(
                        id = AudioEngineId.FFMPEG_CUSTOM,
                        status = EngineRuntimeStatus.NOT_INSTALLED,
                        detail = report.removePrefix("NOT_INSTALLED|")
                    )
                }
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                EngineStatusSnapshot(
                    id = AudioEngineId.FFMPEG_CUSTOM,
                    status = EngineRuntimeStatus.ERROR,
                    detail = "FFmpeg JNI probe error",
                    lastError = msg
                )
            }
        }

        /**
         * Saves current process stdout/stderr descriptors before loading third-party native
         * libraries (such as libvlcjni.so) whose JNI_OnLoad redirects fd 1/2 to logcat ERROR tags.
         */
        fun saveStdio(): Boolean {
            if (!isNativeLibraryLoaded()) return false
            return runCatching { nativeSaveStdio() }.getOrDefault(false)
        }

        /**
         * Restores previously saved stdout/stderr descriptors so normal debug prints
         * (e.g., emulator GLES shader logs) stop being emitted as E/VLC-std errors.
         */
        fun restoreStdio() {
            if (!isNativeLibraryLoaded()) return
            runCatching { nativeRestoreStdio() }
        }

        @JvmStatic
        private external fun nativeIsLinked(): Boolean

        @JvmStatic
        private external fun nativeProbeInfo(): String

        @JvmStatic
        private external fun nativeCreate(): Long

        @JvmStatic
        private external fun nativeSaveStdio(): Boolean

        @JvmStatic
        private external fun nativeRestoreStdio()
    }
}
