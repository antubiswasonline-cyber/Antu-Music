package com.example.core.registry

import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioEngineId
import com.example.core.model.CompatibilityStatus

data class FormatCapability(
    val formatName: String,
    val extensions: List<String>,
    val category: String,
    val containerType: String,
    val codecType: String,
    val decoder: AudioDecoderId,
    val preferredEngine: AudioEngineId,
    val maxCapability: String,
    val status: CompatibilityStatus,
    val notes: String
)

data class DecoderDescriptor(
    val id: AudioDecoderId,
    val version: String,
    val license: String,
    val supportedFormats: List<String>,
    val outputFormats: String,
    val status: CompatibilityStatus,
    val notes: String
)

data class EngineDescriptor(
    val id: AudioEngineId,
    val apiBackend: String,
    val supportedEncodings: List<String>,
    val supportsPreferredDevice: Boolean,
    val supportsUnderrunStats: Boolean,
    val supportsDspPipeline: Boolean,
    val supportsSpeedControl: Boolean,
    val status: CompatibilityStatus,
    val notes: String
)

data class OpenSourceNotice(
    val library: String,
    val version: String,
    val license: String,
    val notice: String
)

object AudioRegistry {

    val FORMATS: List<FormatCapability> = listOf(
        // Lossless
        FormatCapability("FLAC", listOf("flac"), "Lossless", "FLAC", "FLAC", AudioDecoderId.LIBFLAC_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "Up to 32-bit / 384 kHz (libFLAC Native)", CompatibilityStatus.BUNDLED, "Decoded natively via bundled libFLAC 1.5.0 with libsndfile & MediaCodec fallback"),
        FormatCapability("WAV / BWF / RF64", listOf("wav", "wave", "bwf", "rf64"), "Lossless", "RIFF / RF64", "PCM / Float", AudioDecoderId.LIBSNDFILE_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "Up to 32-bit Float / 384 kHz", CompatibilityStatus.FULLY_SUPPORTED, "Handled by libsndfile 1.2.2 Native & direct pure-Kotlin RIFF parser"),
        FormatCapability("W64 (Wave64)", listOf("w64"), "Lossless", "Sony Wave64", "PCM / Float", AudioDecoderId.LIBSNDFILE_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "Up to 32-bit Float / 64-bit offsets", CompatibilityStatus.BUNDLED, "Decoded natively via bundled libsndfile 1.2.2"),
        FormatCapability("AIFF / AIFC", listOf("aiff", "aif", "aifc"), "Lossless", "IFF / AIFF", "Big-Endian PCM", AudioDecoderId.LIBSNDFILE_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "Up to 32-bit / 384 kHz", CompatibilityStatus.FULLY_SUPPORTED, "Handled by libsndfile 1.2.2 Native & pure-Kotlin big-endian PCM decoder"),
        FormatCapability("CAF (Core Audio)", listOf("caf"), "Lossless", "Core Audio Format", "PCM / Float", AudioDecoderId.LIBSNDFILE_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "Up to 32-bit Float / 384 kHz", CompatibilityStatus.BUNDLED, "Decoded natively via bundled libsndfile 1.2.2 (FFmpeg fallback)"),
        FormatCapability("Raw PCM / LPCM", listOf("pcm", "lpcm", "raw"), "Lossless", "Raw Stream", "PCM", AudioDecoderId.UNCOMPRESSED_PCM, AudioEngineId.AUDIOTRACK_PRO, "16/24/32-bit PCM", CompatibilityStatus.EXPERIMENTAL, "Requires known rate/depth header or test signal metadata"),
        FormatCapability("ALAC", listOf("m4a", "alac"), "Lossless", "MP4 / M4A", "ALAC", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.AUDIOTRACK_PRO, "MediaCodec / FFmpeg fallback", CompatibilityStatus.HARDWARE_DEPENDENT, "Uses device MediaCodec when available, with FFmpeg 7.1.1 fallback"),
        FormatCapability("APE (Monkey's Audio)", listOf("ape"), "Lossless", "APE", "APE", AudioDecoderId.MONKEY_AUDIO_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "Up to 32-bit / 192 kHz+ (NDK)", CompatibilityStatus.BUNDLED, "Decoded natively via bundled Monkey's Audio SDK 13.72 (3-Clause BSD)"),
        FormatCapability("WavPack", listOf("wv"), "Lossless", "WavPack", "WV / Hybrid / DSD", AudioDecoderId.WAVPACK_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "PCM / Float / DSD-as-PCM (NDK)", CompatibilityStatus.BUNDLED, "Decoded natively via bundled WavPack 5.9.0 with legacy & DSD enabled"),
        FormatCapability("TTA / TAK", listOf("tta", "tak"), "Lossless", "TTA / TAK", "TTA / TAK", AudioDecoderId.FFMPEG_DECODER, AudioEngineId.AUDIOTRACK_PRO, "Decoded via FFmpeg 7.1.1 (NDK)", CompatibilityStatus.BUNDLED, "Bundled LGPL v2.1+ FFmpeg audio-only pipeline"),

        // DSD
        FormatCapability("DSF (DSD64–DSD512)", listOf("dsf"), "DSD", "DSF", "1-bit DSD", AudioDecoderId.DSD_DECIMATOR, AudioEngineId.AUDIOTRACK_PRO, "Converted to 44.1/88.2/176.4 kHz PCM", CompatibilityStatus.PARTIALLY_SUPPORTED, "Real pure-Kotlin DSF parser + DSD→PCM decimation filter (not native DSD)"),
        FormatCapability("DFF / DSDIFF", listOf("dff"), "DSD", "DSDIFF (FRM8)", "1-bit DSD", AudioDecoderId.DSD_DECIMATOR, AudioEngineId.AUDIOTRACK_PRO, "Converted to 44.1/88.2/176.4 kHz PCM", CompatibilityStatus.PARTIALLY_SUPPORTED, "Real pure-Kotlin DSDIFF parser + DSD→PCM decimation filter"),

        // Lossy
        FormatCapability("MP3", listOf("mp3"), "Lossy", "MPEG Audio", "MP3", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.AUDIOTRACK_PRO, "Up to 48 kHz / 320 kbps", CompatibilityStatus.FULLY_SUPPORTED, "Hardware/software MediaCodec decoding (FFmpeg fallback)"),
        FormatCapability("AAC / M4A", listOf("aac", "m4a", "mp4"), "Lossy", "ADTS / MP4", "AAC-LC/HE", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.AUDIOTRACK_PRO, "Up to 96 kHz", CompatibilityStatus.FULLY_SUPPORTED, "Hardware/software MediaCodec decoding (FFmpeg fallback)"),
        FormatCapability("OGG Vorbis", listOf("ogg", "oga"), "Lossy", "OGG", "Vorbis", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.AUDIOTRACK_PRO, "Up to 48 kHz / 500 kbps", CompatibilityStatus.FULLY_SUPPORTED, "Native Android Vorbis MediaCodec decoder"),
        FormatCapability("Opus", listOf("opus", "ogg", "webm"), "Lossy", "OGG / WebM", "Opus", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.AUDIOTRACK_PRO, "48 kHz internal rate", CompatibilityStatus.FULLY_SUPPORTED, "Android MediaCodec Opus decoder (API 21+)"),
        FormatCapability("AMR-NB / AMR-WB", listOf("amr", "awb"), "Lossy", "AMR", "AMR", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.AUDIOTRACK_PRO, "8 kHz / 16 kHz", CompatibilityStatus.FULLY_SUPPORTED, "Standard Android voice codec"),
        FormatCapability("AC3 / E-AC3", listOf("ac3", "ec3"), "Lossy", "Dolby", "AC3 / E-AC3", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.PLATFORM_MEDIA, "OEM-dependent / FFmpeg fallback", CompatibilityStatus.HARDWARE_DEPENDENT, "Uses OEM decoder when available, otherwise FFmpeg 7.1.1"),
        FormatCapability("WMA / DTS / MPC", listOf("wma", "dts", "mpc"), "Lossy", "ASF / DTS / MPC", "Various", AudioDecoderId.FFMPEG_DECODER, AudioEngineId.AUDIOTRACK_PRO, "Decoded via FFmpeg 7.1.1 (NDK)", CompatibilityStatus.BUNDLED, "Bundled LGPL v2.1+ FFmpeg audio-only decoder pipeline"),

        // Tracker / MIDI
        FormatCapability("MIDI", listOf("mid", "midi"), "Pro / Tracker", "SMF", "MIDI", AudioDecoderId.ANDROID_MEDIACODEC, AudioEngineId.PLATFORM_MEDIA, "Platform synthesizer", CompatibilityStatus.PARTIALLY_SUPPORTED, "Playable via Android Platform MediaPlayer engine only"),
        FormatCapability("MOD / XM / S3M / IT / MPTM", listOf("mod", "xm", "s3m", "it", "mptm", "mtm", "stm", "669", "med", "okt", "umx"), "Pro / Tracker", "Tracker Module", "PCM Render 48 kHz", AudioDecoderId.LIBOPENMPT_NATIVE, AudioEngineId.AUDIOTRACK_PRO, "48 kHz 32-bit Float Stereo (NDK)", CompatibilityStatus.BUNDLED, "Decoded natively via bundled libopenmpt 0.8.9 (BSD-3-Clause)")
    )

    val DECODERS: List<DecoderDescriptor> = listOf(
        DecoderDescriptor(
            id = AudioDecoderId.LIBFLAC_NATIVE,
            version = "Queried at runtime",
            license = "BSD-3-Clause",
            supportedFormats = listOf("FLAC"),
            outputFormats = "32-bit Float PCM (from 8/16/24/32-bit FLAC)",
            status = CompatibilityStatus.NOT_BUNDLED,
            notes = "Official xiph/flac native C decoder compiled for arm64-v8a, armeabi-v7a & x86_64 (16 KB aligned)."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.LIBSNDFILE_NATIVE,
            version = "Queried at runtime",
            license = "LGPL v2.1+",
            supportedFormats = listOf("WAV", "AIFF", "CAF", "FLAC", "W64", "RF64"),
            outputFormats = "32-bit Float PCM (linked against libFLAC)",
            status = CompatibilityStatus.NOT_BUNDLED,
            notes = "Official libsndfile native C library compiled with standalone libFLAC support across all 3 ABIs."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.WAVPACK_NATIVE,
            version = "Queried at runtime",
            license = "BSD-3-Clause",
            supportedFormats = listOf("WV", "WVC", "WavPack DSD"),
            outputFormats = "32-bit Float PCM (Int/Float/DSD-as-PCM)",
            status = CompatibilityStatus.NOT_BUNDLED,
            notes = "Official dbry/WavPack native library with legacy (<4.0) and DSD-to-PCM decoding enabled."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.MONKEY_AUDIO_NATIVE,
            version = "Queried at runtime",
            license = "BSD-3-Clause",
            supportedFormats = listOf("APE"),
            outputFormats = "32-bit Float PCM (from 8/16/24/32-bit APE)",
            status = CompatibilityStatus.NOT_BUNDLED,
            notes = "Official Monkey's Audio SDK 13.72 (3-Clause BSD License, Copyright 2000-2027 Matthew T. Ashland) with NEON."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.LIBOPENMPT_NATIVE,
            version = "Queried at runtime",
            license = "BSD-3-Clause",
            supportedFormats = listOf("MOD", "XM", "S3M", "IT", "MPTM", "MTM", "STM", "669", "MED", "OKT", "UMX"),
            outputFormats = "48 kHz 32-bit Float Stereo PCM",
            status = CompatibilityStatus.NOT_BUNDLED,
            notes = "Official libopenmpt module rendering library compiled for arm64-v8a, armeabi-v7a & x86_64."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.FFMPEG_DECODER,
            version = "Queried at runtime",
            license = "LGPL v2.1+ (no GPL/nonfree)",
            supportedFormats = listOf("APE", "WV", "TTA", "TAK", "CAF", "WMA", "DTS", "MPC", "DSF", "DFF", "FLAC", "ALAC", "MP3", "AAC", "OGG", "Opus", "AC3"),
            outputFormats = "PCM 16-bit / 24-bit Packed / 32-bit Int / 32-bit Float",
            status = CompatibilityStatus.NOT_BUNDLED,
            notes = "Audio-only LGPL v2.1+ FFmpeg 7.1.1 libavformat/libavcodec/libswresample pipeline (16 KB aligned)."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.UNCOMPRESSED_PCM,
            version = "1.0.0 (Kotlin)",
            license = "Built-in",
            supportedFormats = listOf("WAV", "BWF", "RF64", "AIFF", "AIFC", "PCM"),
            outputFormats = "16 / 24 / 32-bit Int & 32-bit Float PCM",
            status = CompatibilityStatus.FULLY_SUPPORTED,
            notes = "Zero-transcode pure-Kotlin RIFF/AIFF header reader feeding exact sample frames."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.ANDROID_MEDIACODEC,
            version = "Android SDK MediaCodec",
            license = "Android OS",
            supportedFormats = listOf("FLAC", "MP3", "AAC", "M4A", "OGG", "Opus", "AMR", "ALAC*"),
            outputFormats = "16-bit Int / 32-bit Float PCM",
            status = CompatibilityStatus.FULLY_SUPPORTED,
            notes = "Real system MediaExtractor + MediaCodec decoder with codec-info reporting."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.DSD_DECIMATOR,
            version = "1.0.0 (Kotlin)",
            license = "Built-in",
            supportedFormats = listOf("DSF", "DFF", "DSD64", "DSD128", "DSD256", "DSD512"),
            outputFormats = "Converted 32-bit Float PCM (CIC/FIR decimated)",
            status = CompatibilityStatus.PARTIALLY_SUPPORTED,
            notes = "Real 1-bit DSD parser and software decimation filter. Never falsely claims native DSD."
        ),
        DecoderDescriptor(
            id = AudioDecoderId.TEST_SIGNAL,
            version = "1.0.0 (Kotlin)",
            license = "Built-in",
            supportedFormats = listOf("Sine 1kHz", "Hi-Res Triad", "L/R ID", "Log Sweep", "Pink Noise", "IMD"),
            outputFormats = "24-bit / 16-bit / Float Reference PCM",
            status = CompatibilityStatus.FULLY_SUPPORTED,
            notes = "Real-time IEEE float synthesizer for testing engines, DSP filters, and output routes."
        )
    )

    val OPEN_SOURCE_LICENSES: List<OpenSourceNotice> = listOf(
        OpenSourceNotice(
            library = "libFLAC",
            version = "1.5.0",
            license = "BSD-3-Clause",
            notice = "Copyright (C) Xiph.Org Foundation and contributors. Redistributed dynamically as libFLAC.so under the 3-Clause BSD License."
        ),
        OpenSourceNotice(
            library = "libsndfile",
            version = "1.2.2",
            license = "LGPL v2.1+",
            notice = "Copyright (C) Erik de Castro Lopo & libsndfile contributors. Dynamically linked (libsndfile.so) with standalone libFLAC support under LGPL-2.1-or-later."
        ),
        OpenSourceNotice(
            library = "WavPack",
            version = "5.9.0",
            license = "BSD-3-Clause",
            notice = "Copyright (c) 1998-2026 David Bryant. Redistributed dynamically as libwavpack.so under the 3-Clause BSD License."
        ),
        OpenSourceNotice(
            library = "Monkey's Audio SDK (libMAC)",
            version = "13.72",
            license = "BSD-3-Clause",
            notice = "Copyright (c) 2000-2027 Matthew T. Ashland. All rights reserved. Redistributed dynamically as libMAC.so under the 3-Clause BSD License without endorsement."
        ),
        OpenSourceNotice(
            library = "libopenmpt",
            version = "0.8.9",
            license = "BSD-3-Clause",
            notice = "Copyright (c) OpenMPT Project Developers and contributors. Redistributed dynamically as libopenmpt.so under the 3-Clause BSD License."
        ),
        OpenSourceNotice(
            library = "FFmpeg",
            version = "7.1.1",
            license = "LGPL v2.1+ (no GPL/nonfree)",
            notice = "Audio-only LGPL build of libavcodec, libavformat, libavutil, and libswresample dynamically linked across arm64-v8a, armeabi-v7a, and x86_64."
        ),
        OpenSourceNotice(
            library = "Google Oboe",
            version = "1.11.2",
            license = "Apache-2.0",
            notice = "High-performance C++ audio library by Google LLC, licensed under the Apache License 2.0."
        ),
        OpenSourceNotice(
            library = "VideoLAN libVLC",
            version = "3.6.5",
            license = "LGPL v2.1+",
            notice = "Official org.videolan.android:libvlc-all optional playback backend licensed under LGPL-2.1-or-later."
        )
    )

    val ENGINES: List<EngineDescriptor> = listOf(
        EngineDescriptor(
            id = AudioEngineId.PLATFORM_MEDIA,
            apiBackend = "android.media.MediaPlayer (Phase 1)",
            supportedEncodings = listOf("Platform Managed Output"),
            supportsPreferredDevice = true,
            supportsUnderrunStats = false,
            supportsDspPipeline = false,
            supportsSpeedControl = true,
            status = CompatibilityStatus.PARTIALLY_SUPPORTED,
            notes = "Phase 1 real playback backend supporting play/pause/resume/stop/seek, local files & content URIs, MIDI, and variable playback speed. Bit-perfect cannot be verified."
        ),
        EngineDescriptor(
            id = AudioEngineId.AUDIOTRACK_PRO,
            apiBackend = "android.media.AudioTrack (Standard Precision)",
            supportedEncodings = listOf("PCM 16-bit", "PCM 24-bit*", "PCM 32-bit*", "PCM Float"),
            supportsPreferredDevice = true,
            supportsUnderrunStats = true,
            supportsDspPipeline = true,
            supportsSpeedControl = false,
            status = CompatibilityStatus.HARDWARE_DEPENDENT,
            notes = "PCM engine supporting custom DSP, resampling, FFT, and explicit AudioDeviceInfo routing. (*24/32-bit packed requires API 31+; verify on physical hardware)"
        ),
        EngineDescriptor(
            id = AudioEngineId.AUDIOTRACK_LOW_LATENCY,
            apiBackend = "android.media.AudioTrack (PERFORMANCE_MODE_LOW_LATENCY)",
            supportedEncodings = listOf("PCM 16-bit", "PCM Float"),
            supportsPreferredDevice = true,
            supportsUnderrunStats = true,
            supportsDspPipeline = true,
            supportsSpeedControl = false,
            status = CompatibilityStatus.HARDWARE_DEPENDENT,
            notes = "Requests Android low-latency audio path (API 26+) with smaller ring buffers and live underrun tracking."
        ),
        EngineDescriptor(
            id = AudioEngineId.OBOE_NATIVE,
            apiBackend = "Google Oboe 1.11.2 C++ / JNI (CMake + Prefab)",
            supportedEncodings = listOf("PCM 32-bit Float", "PCM 16-bit Int"),
            supportsPreferredDevice = true,
            supportsUnderrunStats = true,
            supportsDspPipeline = true,
            supportsSpeedControl = false,
            status = CompatibilityStatus.HARDWARE_DEPENDENT,
            notes = "Real NDK C++ engine using a wait-free SPSC ring buffer, Exclusive/Low-Latency negotiation, XRun stats, and disconnect recovery. Verify on physical hardware."
        ),
        EngineDescriptor(
            id = AudioEngineId.AAUDIO_NATIVE,
            apiBackend = "Android AAudio Direct C++ / JNI (dlopen/dlsym)",
            supportedEncodings = listOf("PCM 32-bit Float", "PCM 16-bit Int"),
            supportsPreferredDevice = true,
            supportsUnderrunStats = true,
            supportsDspPipeline = true,
            supportsSpeedControl = false,
            status = CompatibilityStatus.HARDWARE_DEPENDENT,
            notes = "Standalone AAudio C API backend (API 26+); dynamically loads libaaudio.so so API 24–25 devices safely report UNSUPPORTED. Verify on physical hardware."
        ),
        EngineDescriptor(
            id = AudioEngineId.FFMPEG_CUSTOM,
            apiBackend = "FFmpeg 7.1.1 C++ Pipeline (LGPL v2.1+ · CMake + JNI)",
            supportedEncodings = listOf("PCM 16-bit", "PCM 24-bit Packed", "PCM 32-bit Int", "PCM 32-bit Float"),
            supportsPreferredDevice = true,
            supportsUnderrunStats = true,
            supportsDspPipeline = true,
            supportsSpeedControl = false,
            status = CompatibilityStatus.HARDWARE_DEPENDENT,
            notes = "Compiled and linked with audio-only LGPL v2.1+ libavcodec/libavformat/libavutil/libswresample (16 KB aligned, arm64-v8a/armeabi-v7a/x86_64). Verify playback on physical hardware."
        ),
        EngineDescriptor(
            id = AudioEngineId.LIBVLC_BACKEND,
            apiBackend = "VideoLAN libVLC 3.6.5 (LGPL v2.1, Phase 5)",
            supportedEncodings = listOf("Platform Managed (libVLC OpenSL ES)"),
            supportsPreferredDevice = false,
            supportsUnderrunStats = false,
            supportsDspPipeline = false,
            supportsSpeedControl = true,
            status = CompatibilityStatus.HARDWARE_DEPENDENT,
            notes = "Official org.videolan.android:libvlc-all:3.6.5 backend bundled for broad container/codec fallback, content URIs, and variable speed. Bit-perfect cannot be verified."
        )
    )

    fun resolveFormatByExtension(extension: String): FormatCapability? {
        val ext = extension.lowercase()
        return FORMATS.firstOrNull { ext in it.extensions }
    }

    fun isDecoderBundled(decoder: AudioDecoderId): Boolean =
        com.example.audio.decoder.DecoderManager.isDecoderRuntimeAvailable(decoder)

    fun resolveDecoderRuntimeStatus(descriptor: DecoderDescriptor): CompatibilityStatus =
        when (descriptor.id) {
            AudioDecoderId.LIBFLAC_NATIVE,
            AudioDecoderId.LIBSNDFILE_NATIVE,
            AudioDecoderId.WAVPACK_NATIVE,
            AudioDecoderId.MONKEY_AUDIO_NATIVE,
            AudioDecoderId.LIBOPENMPT_NATIVE,
            AudioDecoderId.FFMPEG_DECODER ->
                if (isDecoderBundled(descriptor.id)) CompatibilityStatus.BUNDLED else CompatibilityStatus.NOT_BUNDLED
            else -> descriptor.status
        }

    fun resolveDecoderVersion(descriptor: DecoderDescriptor): String =
        com.example.audio.decoder.DecoderManager.resolveDecoderVersion(descriptor.id)

    fun isEngineDecoderCompatible(engine: AudioEngineId, decoder: AudioDecoderId): Boolean {
        if (!com.example.audio.engine.AudioEngineManager.isEngineRuntimeAvailable(engine) || !isDecoderBundled(decoder)) return false
        return when (engine) {
            AudioEngineId.PLATFORM_MEDIA, AudioEngineId.LIBVLC_BACKEND ->
                decoder == AudioDecoderId.AUTO || decoder == AudioDecoderId.ANDROID_MEDIACODEC
            else -> true
        }
    }
}

