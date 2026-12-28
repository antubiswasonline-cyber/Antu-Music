package com.example.audio.engine

/**
 * Metadata returned by any native C/C++ audio decoder bridge when opening a file.
 */
data class NativeDecodedHeader(
    val sampleRateHz: Int,
    val channels: Int,
    val bitDepth: Int,
    val durationMs: Long,
    val codecLabel: String
)

private fun parseNativeOpenResult(raw: String, decoderName: String): NativeDecodedHeader {
    val parts = raw.split('|')
    if (parts.firstOrNull() != "OK" || parts.size < 6) {
        val msg = parts.drop(1).joinToString("|").ifBlank { raw }
        throw IllegalStateException("$decoderName error: $msg")
    }
    return NativeDecodedHeader(
        sampleRateHz = parts[1].toIntOrNull()?.coerceAtLeast(8000) ?: 44100,
        channels = parts[2].toIntOrNull()?.coerceAtLeast(1) ?: 2,
        bitDepth = parts[3].toIntOrNull()?.coerceAtLeast(8) ?: 16,
        durationMs = parts[4].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
        codecLabel = parts[5].ifBlank { decoderName }
    )
}

/**
 * Real JNI bridge for bundled libFLAC 1.5.0 (BSD-3-Clause).
 */
class FlacNativeBridge {
    private var handle: Long = 0L

    fun open(path: String): NativeDecodedHeader {
        if (!isBundled()) throw IllegalStateException("libFLAC native library is not loaded.")
        release()
        handle = nativeCreate()
        if (handle == 0L) throw IllegalStateException("Failed to create libFLAC decoder instance.")
        return try {
            parseNativeOpenResult(nativeOpen(handle, path), "libFLAC")
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun readStereoFloat(outBuffer: FloatArray, maxFrames: Int): Int {
        if (handle == 0L) return -1
        return nativeReadStereoFloat(handle, outBuffer, maxFrames)
    }

    fun seekToMs(targetMs: Long): Boolean = handle != 0L && nativeSeekToMs(handle, targetMs)

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeOpen(handle: Long, path: String): String
    private external fun nativeReadStereoFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    private external fun nativeSeekToMs(handle: Long, targetMs: Long): Boolean
    private external fun nativeDestroy(handle: Long)

    companion object {
        private var loaded = false
        private var loadAttempted = false
        private var cachedVersion: String? = null

        @JvmStatic
        private external fun nativeGetVersion(): String

        @JvmStatic
        private external fun nativeCreate(): Long

        @Synchronized
        private fun ensureLoaded(): Boolean {
            if (!loadAttempted) {
                loadAttempted = true
                loaded = runCatching {
                    System.loadLibrary("FLAC")
                    System.loadLibrary("antu_flac")
                    true
                }.getOrDefault(false)
            }
            return loaded
        }

        fun isBundled(): Boolean = ensureLoaded()

        fun version(): String {
            if (!ensureLoaded()) return "Not Linked"
            cachedVersion?.let { return it }
            return runCatching { nativeGetVersion() }.getOrDefault("Unknown").also { cachedVersion = it }
        }
    }
}

/**
 * Real JNI bridge for bundled libsndfile 1.2.2 (LGPL-2.1+, linked with libFLAC for FLAC support).
 */
class SndfileNativeBridge {
    private var handle: Long = 0L

    fun open(path: String): NativeDecodedHeader {
        if (!isBundled()) throw IllegalStateException("libsndfile native library is not loaded.")
        release()
        handle = nativeCreate()
        if (handle == 0L) throw IllegalStateException("Failed to create libsndfile decoder instance.")
        return try {
            parseNativeOpenResult(nativeOpen(handle, path), "libsndfile")
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun readStereoFloat(outBuffer: FloatArray, maxFrames: Int): Int {
        if (handle == 0L) return -1
        return nativeReadStereoFloat(handle, outBuffer, maxFrames)
    }

    fun seekToMs(targetMs: Long): Boolean = handle != 0L && nativeSeekToMs(handle, targetMs)

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeOpen(handle: Long, path: String): String
    private external fun nativeReadStereoFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    private external fun nativeSeekToMs(handle: Long, targetMs: Long): Boolean
    private external fun nativeDestroy(handle: Long)

    companion object {
        private var loaded = false
        private var loadAttempted = false
        private var cachedVersion: String? = null

        @JvmStatic
        private external fun nativeGetVersion(): String

        @JvmStatic
        private external fun nativeCreate(): Long

        @Synchronized
        private fun ensureLoaded(): Boolean {
            if (!loadAttempted) {
                loadAttempted = true
                loaded = runCatching {
                    System.loadLibrary("FLAC")
                    System.loadLibrary("sndfile")
                    System.loadLibrary("antu_sndfile")
                    true
                }.getOrDefault(false)
            }
            return loaded
        }

        fun isBundled(): Boolean = ensureLoaded()

        fun version(): String {
            if (!ensureLoaded()) return "Not Linked"
            cachedVersion?.let { return it }
            return runCatching { nativeGetVersion() }.getOrDefault("Unknown").also { cachedVersion = it }
        }
    }
}

/**
 * Real JNI bridge for bundled WavPack 5.9.0 (BSD-3-Clause, DSD + Legacy enabled).
 */
class WavpackNativeBridge {
    private var handle: Long = 0L

    fun open(path: String): NativeDecodedHeader {
        if (!isBundled()) throw IllegalStateException("WavPack native library is not loaded.")
        release()
        handle = nativeCreate()
        if (handle == 0L) throw IllegalStateException("Failed to create WavPack decoder instance.")
        return try {
            parseNativeOpenResult(nativeOpen(handle, path), "WavPack")
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun readStereoFloat(outBuffer: FloatArray, maxFrames: Int): Int {
        if (handle == 0L) return -1
        return nativeReadStereoFloat(handle, outBuffer, maxFrames)
    }

    fun seekToMs(targetMs: Long): Boolean = handle != 0L && nativeSeekToMs(handle, targetMs)

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeOpen(handle: Long, path: String): String
    private external fun nativeReadStereoFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    private external fun nativeSeekToMs(handle: Long, targetMs: Long): Boolean
    private external fun nativeDestroy(handle: Long)

    companion object {
        private var loaded = false
        private var loadAttempted = false
        private var cachedVersion: String? = null

        @JvmStatic
        private external fun nativeGetVersion(): String

        @JvmStatic
        private external fun nativeCreate(): Long

        @Synchronized
        private fun ensureLoaded(): Boolean {
            if (!loadAttempted) {
                loadAttempted = true
                loaded = runCatching {
                    System.loadLibrary("wavpack")
                    System.loadLibrary("antu_wavpack")
                    true
                }.getOrDefault(false)
            }
            return loaded
        }

        fun isBundled(): Boolean = ensureLoaded()

        fun version(): String {
            if (!ensureLoaded()) return "Not Linked"
            cachedVersion?.let { return it }
            return runCatching { nativeGetVersion() }.getOrDefault("Unknown").also { cachedVersion = it }
        }
    }
}

/**
 * Real JNI bridge for bundled Monkey's Audio (APE) 13.72 SDK (3-Clause BSD License).
 */
class ApeNativeBridge {
    private var handle: Long = 0L

    fun open(path: String): NativeDecodedHeader {
        if (!isBundled()) throw IllegalStateException("Monkey's Audio native library is not loaded.")
        release()
        handle = nativeCreate()
        if (handle == 0L) throw IllegalStateException("Failed to create Monkey's Audio decoder instance.")
        return try {
            parseNativeOpenResult(nativeOpen(handle, path), "Monkey's Audio")
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun readStereoFloat(outBuffer: FloatArray, maxFrames: Int): Int {
        if (handle == 0L) return -1
        return nativeReadStereoFloat(handle, outBuffer, maxFrames)
    }

    fun seekToMs(targetMs: Long): Boolean = handle != 0L && nativeSeekToMs(handle, targetMs)

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeOpen(handle: Long, path: String): String
    private external fun nativeReadStereoFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    private external fun nativeSeekToMs(handle: Long, targetMs: Long): Boolean
    private external fun nativeDestroy(handle: Long)

    companion object {
        private var loaded = false
        private var loadAttempted = false
        private var cachedVersion: String? = null

        @JvmStatic
        private external fun nativeGetVersion(): String

        @JvmStatic
        private external fun nativeCreate(): Long

        @Synchronized
        private fun ensureLoaded(): Boolean {
            if (!loadAttempted) {
                loadAttempted = true
                loaded = runCatching {
                    System.loadLibrary("MAC")
                    System.loadLibrary("antu_ape")
                    true
                }.getOrDefault(false)
            }
            return loaded
        }

        fun isBundled(): Boolean = ensureLoaded()

        fun version(): String {
            if (!ensureLoaded()) return "Not Linked"
            cachedVersion?.let { return it }
            return runCatching { nativeGetVersion() }.getOrDefault("Unknown").also { cachedVersion = it }
        }
    }
}

/**
 * Real JNI bridge for bundled libopenmpt 0.8.9 (BSD-3-Clause, MOD/XM/S3M/IT/MPTM tracker modules).
 */
class OpenMptNativeBridge {
    private var handle: Long = 0L

    fun open(path: String): NativeDecodedHeader {
        if (!isBundled()) throw IllegalStateException("libopenmpt native library is not loaded.")
        release()
        handle = nativeCreate()
        if (handle == 0L) throw IllegalStateException("Failed to create libopenmpt decoder instance.")
        return try {
            parseNativeOpenResult(nativeOpen(handle, path), "libopenmpt")
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun readStereoFloat(outBuffer: FloatArray, maxFrames: Int): Int {
        if (handle == 0L) return -1
        return nativeReadStereoFloat(handle, outBuffer, maxFrames)
    }

    fun seekToMs(targetMs: Long): Boolean = handle != 0L && nativeSeekToMs(handle, targetMs)

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeOpen(handle: Long, path: String): String
    private external fun nativeReadStereoFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    private external fun nativeSeekToMs(handle: Long, targetMs: Long): Boolean
    private external fun nativeDestroy(handle: Long)

    companion object {
        private var loaded = false
        private var loadAttempted = false
        private var cachedVersion: String? = null

        @JvmStatic
        private external fun nativeGetVersion(): String

        @JvmStatic
        private external fun nativeCreate(): Long

        @Synchronized
        private fun ensureLoaded(): Boolean {
            if (!loadAttempted) {
                loadAttempted = true
                loaded = runCatching {
                    System.loadLibrary("openmpt")
                    System.loadLibrary("antu_openmpt")
                    true
                }.getOrDefault(false)
            }
            return loaded
        }

        fun isBundled(): Boolean = ensureLoaded()

        fun version(): String {
            if (!ensureLoaded()) return "Not Linked"
            cachedVersion?.let { return it }
            return runCatching { nativeGetVersion() }.getOrDefault("Unknown").also { cachedVersion = it }
        }
    }
}
