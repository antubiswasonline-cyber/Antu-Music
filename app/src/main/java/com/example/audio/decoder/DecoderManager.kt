package com.example.audio.decoder

import android.content.Context
import com.example.audio.engine.ApeNativeBridge
import com.example.audio.engine.FfmpegNativeBridge
import com.example.audio.engine.FlacNativeBridge
import com.example.audio.engine.OpenMptNativeBridge
import com.example.audio.engine.SndfileNativeBridge
import com.example.audio.engine.WavpackNativeBridge
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem

data class DecoderOpenResult(
    val decoder: AudioDecoder,
    val formatInfo: DecodedFormatInfo,
    val usedFallback: Boolean,
    val fallbackNote: String? = null
)

/**
 * Independent Audio Decoder Manager supporting manual selection, automatic selection,
 * fallback recovery, and diagnostics across all real Kotlin and NDK native decoders.
 */
class DecoderManager {

    private fun createDecoder(id: AudioDecoderId): AudioDecoder? = when (id) {
        AudioDecoderId.UNCOMPRESSED_PCM -> UncompressedPcmDecoder()
        AudioDecoderId.ANDROID_MEDIACODEC -> MediaCodecDecoder()
        AudioDecoderId.DSD_DECIMATOR -> DsdDecoder()
        AudioDecoderId.LIBFLAC_NATIVE -> if (FlacNativeBridge.isBundled()) LibFlacNativeDecoder() else null
        AudioDecoderId.LIBSNDFILE_NATIVE -> if (SndfileNativeBridge.isBundled()) LibSndfileNativeDecoder() else null
        AudioDecoderId.WAVPACK_NATIVE -> if (WavpackNativeBridge.isBundled()) WavPackNativeDecoder() else null
        AudioDecoderId.MONKEY_AUDIO_NATIVE -> if (ApeNativeBridge.isBundled()) MonkeyAudioNativeDecoder() else null
        AudioDecoderId.LIBOPENMPT_NATIVE -> if (OpenMptNativeBridge.isBundled()) LibOpenMptNativeDecoder() else null
        AudioDecoderId.FFMPEG_DECODER -> if (FfmpegNativeBridge.isFfmpegLinked()) FfmpegAudioDecoder() else null
        AudioDecoderId.TEST_SIGNAL -> TestSignalDecoder()
        AudioDecoderId.AUTO -> null
    }

    fun isDecoderRuntimeAvailable(id: AudioDecoderId): Boolean = Companion.isDecoderRuntimeAvailable(id)

    fun openTrack(
        context: Context,
        track: AudioTrackItem,
        preferred: AudioDecoderId,
        allowFallback: Boolean
    ): DecoderOpenResult {
        val candidates = mutableListOf<AudioDecoderId>()

        if (track.isTestSignal) {
            candidates.add(AudioDecoderId.TEST_SIGNAL)
        } else {
            if (preferred != AudioDecoderId.AUTO && isDecoderRuntimeAvailable(preferred)) {
                candidates.add(preferred)
            }
            // Optimal automatic priority order: specialized native decoders first, then Kotlin/SDK, then FFmpeg fallback
            val autoOrder = buildList {
                add(AudioDecoderId.DSD_DECIMATOR)
                if (OpenMptNativeBridge.isBundled()) add(AudioDecoderId.LIBOPENMPT_NATIVE)
                if (ApeNativeBridge.isBundled()) add(AudioDecoderId.MONKEY_AUDIO_NATIVE)
                if (WavpackNativeBridge.isBundled()) add(AudioDecoderId.WAVPACK_NATIVE)
                if (FlacNativeBridge.isBundled()) add(AudioDecoderId.LIBFLAC_NATIVE)
                if (SndfileNativeBridge.isBundled()) add(AudioDecoderId.LIBSNDFILE_NATIVE)
                add(AudioDecoderId.UNCOMPRESSED_PCM)
                add(AudioDecoderId.ANDROID_MEDIACODEC)
                if (FfmpegNativeBridge.isFfmpegLinked()) add(AudioDecoderId.FFMPEG_DECODER)
            }
            for (c in autoOrder) {
                if (c !in candidates) candidates.add(c)
            }
        }

        val errors = mutableListOf<String>()
        var triedPreferred = false
        for (cid in candidates) {
            val dec = createDecoder(cid) ?: continue
            if (!dec.canDecode(track)) continue
            if (preferred != AudioDecoderId.AUTO && cid == preferred) triedPreferred = true

            val res = runCatching { dec.open(context, track) }
            if (res.isSuccess) {
                val info = res.getOrThrow()
                val usedFallback = preferred != AudioDecoderId.AUTO && cid != preferred
                val note = if (usedFallback) {
                    if (triedPreferred) {
                        "Preferred ${preferred.shortName} failed; fell back to ${cid.shortName}"
                    } else if (!isDecoderRuntimeAvailable(preferred)) {
                        "Preferred ${preferred.shortName} unavailable; using ${cid.shortName}"
                    } else {
                        "${preferred.shortName} doesn't support ${track.formatShort}; using ${cid.shortName}"
                    }
                } else null
                return DecoderOpenResult(dec, info, usedFallback, note)
            } else {
                dec.close()
                errors.add("${cid.shortName}: ${res.exceptionOrNull()?.message}")
                if (!allowFallback && triedPreferred) {
                    throw IllegalStateException("Preferred decoder ${cid.displayName} failed: ${errors.joinToString("; ")}")
                }
            }
        }

        val detail = if (errors.isEmpty()) {
            "No bundled decoder supports ${track.formatShort} (${track.fileName})"
        } else {
            errors.joinToString(" | ")
        }
        throw IllegalStateException(detail)
    }

    companion object {
        fun isDecoderRuntimeAvailable(id: AudioDecoderId): Boolean = when (id) {
            AudioDecoderId.LIBFLAC_NATIVE -> FlacNativeBridge.isBundled()
            AudioDecoderId.LIBSNDFILE_NATIVE -> SndfileNativeBridge.isBundled()
            AudioDecoderId.WAVPACK_NATIVE -> WavpackNativeBridge.isBundled()
            AudioDecoderId.MONKEY_AUDIO_NATIVE -> ApeNativeBridge.isBundled()
            AudioDecoderId.LIBOPENMPT_NATIVE -> OpenMptNativeBridge.isBundled()
            AudioDecoderId.FFMPEG_DECODER -> FfmpegNativeBridge.isFfmpegLinked()
            else -> id.isAvailable
        }

        fun resolveDecoderVersion(id: AudioDecoderId): String = when (id) {
            AudioDecoderId.LIBFLAC_NATIVE -> if (FlacNativeBridge.isBundled()) "libFLAC ${FlacNativeBridge.version()} (NDK)" else "Not Linked"
            AudioDecoderId.LIBSNDFILE_NATIVE -> if (SndfileNativeBridge.isBundled()) "${SndfileNativeBridge.version()} (NDK)" else "Not Linked"
            AudioDecoderId.WAVPACK_NATIVE -> if (WavpackNativeBridge.isBundled()) "WavPack ${WavpackNativeBridge.version()} (NDK)" else "Not Linked"
            AudioDecoderId.MONKEY_AUDIO_NATIVE -> if (ApeNativeBridge.isBundled()) "MAC ${ApeNativeBridge.version()} (NDK)" else "Not Linked"
            AudioDecoderId.LIBOPENMPT_NATIVE -> if (OpenMptNativeBridge.isBundled()) "libopenmpt ${OpenMptNativeBridge.version()} (NDK)" else "Not Linked"
            AudioDecoderId.FFMPEG_DECODER -> if (FfmpegNativeBridge.isFfmpegLinked()) "7.1.1 (LGPL v2.1+ · NDK)" else "Not Linked"
            AudioDecoderId.ANDROID_MEDIACODEC -> "Android SDK MediaCodec"
            else -> "1.0.0 (Kotlin)"
        }
    }
}
