package com.example.audio.decoder

import android.content.Context
import android.net.Uri
import com.example.audio.engine.ApeNativeBridge
import com.example.audio.engine.FlacNativeBridge
import com.example.audio.engine.OpenMptNativeBridge
import com.example.audio.engine.SndfileNativeBridge
import com.example.audio.engine.WavpackNativeBridge
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem
import java.io.File
import java.io.FileOutputStream

private fun resolveNativePath(
    context: Context,
    uriString: String,
    prefix: String,
    extension: String
): Pair<String, File?> {
    val uri = Uri.parse(uriString)
    return when {
        uri.scheme == "file" -> (uri.path ?: throw IllegalArgumentException("Empty file URI")) to null
        uri.scheme.isNullOrBlank() && uriString.startsWith("/") -> uriString to null
        uri.scheme == "content" -> {
            val suffix = if (extension.isNotBlank()) ".$extension" else ".audio"
            val tmp = File.createTempFile(prefix, suffix, context.cacheDir)
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot read content URI: $uriString")
                input.use { src ->
                    FileOutputStream(tmp).use { output -> src.copyTo(output) }
                }
                tmp.absolutePath to tmp
            } catch (t: Throwable) {
                runCatching { tmp.delete() }
                throw t
            }
        }
        else -> uriString to null
    }
}

private fun trackExt(track: AudioTrackItem): String =
    track.fileName.substringAfterLast('.', "").lowercase()

/** Real AudioDecoder backed by bundled libFLAC 1.5.0 (NDK). */
class LibFlacNativeDecoder : AudioDecoder {
    override val id: AudioDecoderId = AudioDecoderId.LIBFLAC_NATIVE
    private var bridge: FlacNativeBridge? = null
    private var tempFile: File? = null

    override fun canDecode(track: AudioTrackItem): Boolean =
        !track.isTestSignal && FlacNativeBridge.isBundled() &&
            (trackExt(track) == "flac" || track.mimeType.lowercase().contains("flac"))

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        try {
            val (path, tmp) = resolveNativePath(context, track.uriString, "antu_flac_", "flac")
            tempFile = tmp
            val b = FlacNativeBridge()
            bridge = b
            val hdr = b.open(path)
            return DecodedFormatInfo(
                decoderId = id,
                implementationName = "libFLAC ${FlacNativeBridge.version()} (NDK)",
                container = "FLAC",
                codec = "FLAC",
                sampleRateHz = hdr.sampleRateHz,
                bitDepth = hdr.bitDepth,
                channels = hdr.channels,
                durationMs = if (hdr.durationMs > 0L) hdr.durationMs else track.durationMs
            )
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int =
        bridge?.readStereoFloat(outStereo, maxFrames) ?: -1

    override fun seekTo(positionMs: Long) {
        bridge?.seekToMs(positionMs)
    }

    override fun close() {
        runCatching { bridge?.release() }
        bridge = null
        runCatching { tempFile?.delete() }
        tempFile = null
    }
}

/** Real AudioDecoder backed by bundled libsndfile 1.2.2 (WAV, AIFF, CAF, FLAC, W64). */
class LibSndfileNativeDecoder : AudioDecoder {
    override val id: AudioDecoderId = AudioDecoderId.LIBSNDFILE_NATIVE
    private var bridge: SndfileNativeBridge? = null
    private var tempFile: File? = null

    override fun canDecode(track: AudioTrackItem): Boolean =
        !track.isTestSignal && SndfileNativeBridge.isBundled() &&
            trackExt(track) in setOf("wav", "wave", "bwf", "rf64", "aiff", "aif", "aifc", "caf", "flac", "w64")

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        try {
            val ext = trackExt(track)
            val (path, tmp) = resolveNativePath(context, track.uriString, "antu_snd_", ext)
            tempFile = tmp
            val b = SndfileNativeBridge()
            bridge = b
            val hdr = b.open(path)
            return DecodedFormatInfo(
                decoderId = id,
                implementationName = "${SndfileNativeBridge.version()} (NDK)",
                container = hdr.codecLabel,
                codec = hdr.codecLabel,
                sampleRateHz = hdr.sampleRateHz,
                bitDepth = hdr.bitDepth,
                channels = hdr.channels,
                durationMs = if (hdr.durationMs > 0L) hdr.durationMs else track.durationMs
            )
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int =
        bridge?.readStereoFloat(outStereo, maxFrames) ?: -1

    override fun seekTo(positionMs: Long) {
        bridge?.seekToMs(positionMs)
    }

    override fun close() {
        runCatching { bridge?.release() }
        bridge = null
        runCatching { tempFile?.delete() }
        tempFile = null
    }
}

/** Real AudioDecoder backed by bundled WavPack 5.9.0 (.wv + DSD-as-PCM). */
class WavPackNativeDecoder : AudioDecoder {
    override val id: AudioDecoderId = AudioDecoderId.WAVPACK_NATIVE
    private var bridge: WavpackNativeBridge? = null
    private var tempFile: File? = null

    override fun canDecode(track: AudioTrackItem): Boolean =
        !track.isTestSignal && WavpackNativeBridge.isBundled() &&
            (trackExt(track) == "wv" || track.mimeType.lowercase().contains("wavpack"))

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        try {
            val (path, tmp) = resolveNativePath(context, track.uriString, "antu_wv_", "wv")
            tempFile = tmp
            val b = WavpackNativeBridge()
            bridge = b
            val hdr = b.open(path)
            return DecodedFormatInfo(
                decoderId = id,
                implementationName = "WavPack ${WavpackNativeBridge.version()} (NDK)",
                container = "WV",
                codec = "WAVPACK",
                sampleRateHz = hdr.sampleRateHz,
                bitDepth = hdr.bitDepth,
                channels = hdr.channels,
                durationMs = if (hdr.durationMs > 0L) hdr.durationMs else track.durationMs
            )
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int =
        bridge?.readStereoFloat(outStereo, maxFrames) ?: -1

    override fun seekTo(positionMs: Long) {
        bridge?.seekToMs(positionMs)
    }

    override fun close() {
        runCatching { bridge?.release() }
        bridge = null
        runCatching { tempFile?.delete() }
        tempFile = null
    }
}

/** Real AudioDecoder backed by bundled Monkey's Audio (APE) 13.72 SDK (3-Clause BSD). */
class MonkeyAudioNativeDecoder : AudioDecoder {
    override val id: AudioDecoderId = AudioDecoderId.MONKEY_AUDIO_NATIVE
    private var bridge: ApeNativeBridge? = null
    private var tempFile: File? = null

    override fun canDecode(track: AudioTrackItem): Boolean =
        !track.isTestSignal && ApeNativeBridge.isBundled() &&
            (trackExt(track) == "ape" || track.mimeType.lowercase().contains("ape"))

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        try {
            val (path, tmp) = resolveNativePath(context, track.uriString, "antu_ape_", "ape")
            tempFile = tmp
            val b = ApeNativeBridge()
            bridge = b
            val hdr = b.open(path)
            return DecodedFormatInfo(
                decoderId = id,
                implementationName = "Monkey's Audio ${ApeNativeBridge.version()} (NDK)",
                container = "APE",
                codec = "APE",
                sampleRateHz = hdr.sampleRateHz,
                bitDepth = hdr.bitDepth,
                channels = hdr.channels,
                durationMs = if (hdr.durationMs > 0L) hdr.durationMs else track.durationMs
            )
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int =
        bridge?.readStereoFloat(outStereo, maxFrames) ?: -1

    override fun seekTo(positionMs: Long) {
        bridge?.seekToMs(positionMs)
    }

    override fun close() {
        runCatching { bridge?.release() }
        bridge = null
        runCatching { tempFile?.delete() }
        tempFile = null
    }
}

/** Real AudioDecoder backed by bundled libopenmpt 0.8.9 (MOD, XM, S3M, IT, MPTM). */
class LibOpenMptNativeDecoder : AudioDecoder {
    override val id: AudioDecoderId = AudioDecoderId.LIBOPENMPT_NATIVE
    private var bridge: OpenMptNativeBridge? = null
    private var tempFile: File? = null

    override fun canDecode(track: AudioTrackItem): Boolean =
        !track.isTestSignal && OpenMptNativeBridge.isBundled() &&
            trackExt(track) in SUPPORTED_EXTENSIONS

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        try {
            val ext = trackExt(track)
            val (path, tmp) = resolveNativePath(context, track.uriString, "antu_mpt_", ext)
            tempFile = tmp
            val b = OpenMptNativeBridge()
            bridge = b
            val hdr = b.open(path)
            return DecodedFormatInfo(
                decoderId = id,
                implementationName = "libopenmpt ${OpenMptNativeBridge.version()} (NDK)",
                container = hdr.codecLabel,
                codec = hdr.codecLabel,
                sampleRateHz = hdr.sampleRateHz,
                bitDepth = hdr.bitDepth,
                channels = hdr.channels,
                durationMs = if (hdr.durationMs > 0L) hdr.durationMs else track.durationMs
            )
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int =
        bridge?.readStereoFloat(outStereo, maxFrames) ?: -1

    override fun seekTo(positionMs: Long) {
        bridge?.seekToMs(positionMs)
    }

    override fun close() {
        runCatching { bridge?.release() }
        bridge = null
        runCatching { tempFile?.delete() }
        tempFile = null
    }

    companion object {
        val SUPPORTED_EXTENSIONS = setOf("mod", "xm", "s3m", "it", "mptm", "mtm", "stm", "669", "med", "okt", "umx")
    }
}
