package com.example.core.model

enum class CompatibilityStatus(val label: String) {
    FULLY_SUPPORTED("Fully Supported"),
    BUNDLED("Bundled"),
    PARTIALLY_SUPPORTED("Partially Supported"),
    HARDWARE_DEPENDENT("Hardware Dependent"),
    EXPERIMENTAL("Experimental"),
    NOT_BUNDLED("Not Bundled"),
    UNSUPPORTED("Unsupported")
}

enum class EngineRuntimeStatus(val label: String) {
    NOT_INSTALLED("Not Installed"),
    AVAILABLE("Available"),
    INITIALIZING("Initializing"),
    ACTIVE("Active"),
    ERROR("Error"),
    UNSUPPORTED("Unsupported")
}

data class EngineStatusSnapshot(
    val id: AudioEngineId,
    val status: EngineRuntimeStatus,
    val detail: String,
    val lastError: String? = null,
    val isAvailable: Boolean = status == EngineRuntimeStatus.AVAILABLE ||
        status == EngineRuntimeStatus.INITIALIZING ||
        status == EngineRuntimeStatus.ACTIVE,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

enum class AudioEngineId(val displayName: String, val shortName: String, val isAvailable: Boolean) {
    AUTO("Automatic Selection", "AUTO", true),
    AUDIOTRACK_PRO("AudioTrack High-Precision", "AT-PRO", true),
    AUDIOTRACK_LOW_LATENCY("AudioTrack Low-Latency", "AT-LL", true),
    PLATFORM_MEDIA("Android Platform MediaPlayer", "MEDIA", true),
    OBOE_NATIVE("Oboe Native C++ (NDK)", "OBOE", false),
    AAUDIO_NATIVE("AAudio Direct C++ (NDK)", "AAUDIO", false),
    FFMPEG_CUSTOM("FFmpeg Custom Engine (NDK)", "FF-ENG", false),
    LIBVLC_BACKEND("libVLC Backend (Optional)", "VLC", false)
}

enum class AudioDecoderId(val displayName: String, val shortName: String, val isAvailable: Boolean) {
    AUTO("Automatic Selection", "AUTO", true),
    ANDROID_MEDIACODEC("Android MediaCodec + Extractor", "MC", true),
    UNCOMPRESSED_PCM("Direct RIFF / WAV / AIFF / PCM", "PCM", true),
    DSD_DECIMATOR("DSF / DFF Decimator (DSD→PCM)", "DSD", true),
    TEST_SIGNAL("Reference Signal Synthesizer", "REF", true),
    FFMPEG_DECODER("FFmpeg libavcodec (NDK)", "FFMPEG", false),
    LIBFLAC_NATIVE("libFLAC Native (NDK)", "FLAC", false),
    LIBSNDFILE_NATIVE("libsndfile Native (NDK)", "SND", false),
    WAVPACK_NATIVE("WavPack Native (NDK)", "WV", false),
    MONKEY_AUDIO_NATIVE("Monkey's Audio APE (NDK)", "APE", false),
    LIBOPENMPT_NATIVE("libopenmpt Tracker (NDK)", "MPT", false)
}

enum class DsdPlaybackMode(val displayName: String, val description: String) {
    CONVERT_PCM("DSD → PCM Decimation", "Software FIR/CIC decimation filter to high-rate PCM"),
    DOP_PREFERRED("DoP (Requires USB DAC)", "Reports honestly when hardware/API cannot transmit DoP"),
    NATIVE_DSD("Native DSD (Requires NDK/DAC)", "Falls back to DSD → PCM when unavailable on Android APIs")
}

enum class ResamplerMethod(val displayName: String, val qualityTag: String) {
    NONE("Disabled (Preserve Source)", "BYPASS"),
    LINEAR("Linear Interpolation", "FAST"),
    CUBIC_HERMITE("Cubic Hermite (4-pt)", "BALANCED"),
    WINDOWED_SINC("Blackman-Windowed Sinc (16-tap)", "STUDIO")
}

enum class BitDepthEncoding(val displayName: String, val bits: Int) {
    AUTO("Auto (Match Source / Device)", 0),
    PCM_16("16-bit Integer PCM", 16),
    PCM_24_PACKED("24-bit Packed PCM (API 31+)", 24),
    PCM_32_INT("32-bit Integer PCM (API 31+)", 32),
    PCM_FLOAT("32-bit IEEE Float PCM", 32)
}

enum class BitPerfectStatus(val label: String, val isVerified: Boolean) {
    VERIFIED("Bit-Perfect Verified", true),
    NOT_VERIFIED("Bit-Perfect Not Verified", false),
    DSP_ACTIVE("DSP Processing Active", false),
    RESAMPLING_ACTIVE("Resampling Active", false),
    HARDWARE_CONVERSION("Hardware Conversion Active", false),
    OUTPUT_LIMITATION("Output Limitation Detected", false),
    DSD_CONVERTED("DSD Converted to PCM", false)
}

enum class RepeatMode { OFF, ALL, ONE }

enum class SortOrder(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    RECENTLY_ADDED("Recently Added"),
    SAMPLE_RATE("Sample Rate"),
    DURATION("Duration")
}

enum class OutputRouteType(val label: String) {
    SPEAKER("Internal Speaker"),
    WIRED("Wired Headphones"),
    USB_DAC("USB DAC / Audio Class"),
    BLUETOOTH("Bluetooth Audio"),
    HDMI("HDMI / Display Audio"),
    LINE_OUT("Analog Line Out"),
    OTHER("External Output")
}

data class AudioTrackItem(
    val id: Long,
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val folderPath: String = "",
    val fileName: String = "",
    val container: String = "",
    val codec: String = "",
    val mimeType: String = "",
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 2,
    val bitrateKbps: Int = 0,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val isDsd: Boolean = false,
    val dsdRateLabel: String = "",
    val replayGainDb: Float = 0f,
    val artworkPath: String? = null,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L,
    val dateAddedMs: Long = 0L,
    val isTestSignal: Boolean = false,
    val testSignalId: String? = null
) {
    val isLossless: Boolean
        get() = isDsd || formatShort.uppercase() in setOf(
            "FLAC", "ALAC", "WAV", "AIFF", "PCM", "LPCM", "BWF", "RF64", "DSF", "DFF", "APE", "WV", "TTA"
        )

    val formatShort: String
        get() = when {
            isDsd && dsdRateLabel.isNotBlank() -> dsdRateLabel
            codec.isNotBlank() -> codec.uppercase().take(6)
            container.isNotBlank() -> container.uppercase().take(6)
            else -> fileName.substringAfterLast('.', "AUDIO").uppercase().take(6)
        }

    val qualityBadge: String
        get() = when {
            isDsd && dsdRateLabel.isNotBlank() -> dsdRateLabel
            bitDepth > 0 && sampleRateHz > 0 -> {
                val srStr = if (sampleRateHz % 1000 == 0) {
                    "${sampleRateHz / 1000}kHz"
                } else {
                    String.format(java.util.Locale.US, "%.1fkHz", sampleRateHz / 1000.0)
                }
                "$formatShort · ${bitDepth}/$srStr"
            }
            sampleRateHz > 0 -> {
                val srStr = String.format(java.util.Locale.US, "%.1fkHz", sampleRateHz / 1000.0)
                "$formatShort · $srStr"
            }
            else -> formatShort
        }

    val isHiRes: Boolean
        get() = isDsd || sampleRateHz > 48000 || bitDepth > 16
}

data class OutputDeviceInfo(
    val id: Int,
    val productName: String,
    val type: OutputRouteType,
    val typeCode: Int,
    val sampleRates: List<Int>,
    val channelCounts: List<Int>,
    val encodings: List<String>,
    val isSink: Boolean,
    val supportsFloat: Boolean,
    val supports24Bit: Boolean,
    val supports32Bit: Boolean
)

data class UsbDacDeviceInfo(
    val deviceId: Int,
    val deviceName: String,
    val manufacturerName: String,
    val productName: String,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean,
    val interfaceCount: Int,
    val isAudioClass: Boolean,
    val usbVersion: String
)

data class BitPerfectReport(
    val status: BitPerfectStatus,
    val reasons: List<String>,
    val checks: List<Pair<String, Boolean>>
)

data class PlaybackTelemetry(
    val activeEngine: AudioEngineId = AudioEngineId.AUDIOTRACK_PRO,
    val engineRuntimeStatus: EngineRuntimeStatus = EngineRuntimeStatus.AVAILABLE,
    val activeDecoder: AudioDecoderId = AudioDecoderId.ANDROID_MEDIACODEC,
    val decoderImplementationName: String = "Idle",
    val sourceSampleRateHz: Int = 0,
    val sourceBitDepth: Int = 0,
    val sourceChannels: Int = 0,
    val internalSampleRateHz: Int = 0,
    val outputSampleRateHz: Int = 0,
    val outputBitDepthLabel: String = "—",
    val outputChannels: Int = 0,
    val outputDeviceName: String = "System Default",
    val outputRouteType: OutputRouteType = OutputRouteType.SPEAKER,
    val dsdOutputModeLabel: String = "—",
    val resamplerActive: Boolean = false,
    val resamplerMethod: ResamplerMethod = ResamplerMethod.NONE,
    val dspActive: Boolean = false,
    val bufferFrames: Int = 0,
    val bufferFillPercent: Int = 0,
    val underrunCount: Int = 0,
    val peakLeftDb: Float = -96f,
    val peakRightDb: Float = -96f,
    val rmsLeftDb: Float = -96f,
    val rmsRightDb: Float = -96f,
    val clippedSamples: Long = 0L,
    val latencyEstimateMs: Int = 0,
    val bitPerfectReport: BitPerfectReport = BitPerfectReport(
        BitPerfectStatus.NOT_VERIFIED,
        listOf("No active playback stream"),
        emptyList()
    )
)

data class PlaybackState(
    val currentTrack: AudioTrackItem? = null,
    val queue: List<AudioTrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val volume: Float = 1.0f,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerMinutesRemaining: Int? = null,
    val lastError: String? = null,
    val statusMessage: String = "Ready",
    val telemetry: PlaybackTelemetry = PlaybackTelemetry()
)
