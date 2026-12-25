package com.example.audio.decoder

import android.content.Context
import android.net.Uri
import com.example.audio.engine.FfmpegNativeBridge
import com.example.audio.engine.FfmpegPcmFormat
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem
import java.io.File
import java.io.FileOutputStream

/**
 * Real AudioDecoder delegating to Phase 4 native C++ FFmpeg pipeline (libavcodec/libavformat/libswresample).
 * Activated automatically whenever LGPL FFmpeg .so binaries and headers are linked at build time.
 */
class FfmpegAudioDecoder : AudioDecoder {
    override val id: AudioDecoderId = AudioDecoderId.FFMPEG_DECODER

    private var bridge: FfmpegNativeBridge? = null
    private var cachedTempFile: File? = null

    override fun canDecode(track: AudioTrackItem): Boolean =
        !track.isTestSignal && FfmpegNativeBridge.isFfmpegLinked()

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        val path = resolveReadablePath(context, track.uriString)
        val b = FfmpegNativeBridge()
        val info = b.open(
            pathOrUrl = path,
            targetSampleRateHz = 0, // preserve source sample rate
            outputFormat = FfmpegPcmFormat.PCM_FLOAT32
        )
        bridge = b
        return DecodedFormatInfo(
            decoderId = id,
            implementationName = "FFmpeg LGPL (${info.codecName})",
            container = track.container.ifBlank { track.fileName.substringAfterLast('.', "AUDIO").uppercase() },
            codec = info.codecName.uppercase(),
            sampleRateHz = info.sampleRateHz,
            bitDepth = info.sourceBitDepth,
            channels = info.channels,
            durationMs = info.durationMs,
            isDsd = false
        )
    }

    override fun readFrames(outStereoFloat: FloatArray, maxFrames: Int): Int {
        val b = bridge ?: return -1
        return b.decodeStereoFloat(outStereoFloat, maxFrames)
    }

    override fun seekTo(positionMs: Long) {
        bridge?.seekToMs(positionMs)
    }

    override fun close() {
        runCatching { bridge?.release() }
        bridge = null
        runCatching { cachedTempFile?.delete() }
        cachedTempFile = null
    }

    private fun resolveReadablePath(context: Context, uriString: String): String {
        val uri = Uri.parse(uriString)
        return when {
            uri.scheme == "file" -> uri.path ?: throw IllegalArgumentException("Empty file URI")
            uri.scheme.isNullOrBlank() && uriString.startsWith("/") -> uriString
            uri.scheme == "content" -> {
                val tmp = File.createTempFile("antu_ff_", ".media", context.cacheDir)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Cannot read content URI: $uriString")
                cachedTempFile = tmp
                tmp.absolutePath
            }
            else -> uriString
        }
    }
}
