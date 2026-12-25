package com.example.core.model

data class ReferenceTestSignal(
    val id: String,
    val title: String,
    val subtitle: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val durationSec: Int,
    val signalType: SignalType
) {
    fun toAudioTrackItem(): AudioTrackItem = AudioTrackItem(
        id = -(id.hashCode().toLong() and 0x7FFFFFFFL) - 1L,
        uriString = "antu://signal/$id",
        title = title,
        artist = "Antu Music Test Generator",
        album = "Reference Calibration Signals",
        genre = "Test Signal",
        container = "RAW",
        codec = "PCM",
        mimeType = "audio/x-raw",
        sampleRateHz = sampleRateHz,
        bitDepth = bitDepth,
        channels = 2,
        bitrateKbps = (sampleRateHz * bitDepth * 2) / 1000,
        durationMs = durationSec * 1000L,
        fileSizeBytes = (sampleRateHz.toLong() * (bitDepth / 8) * 2 * durationSec),
        isTestSignal = true,
        testSignalId = id,
        fileName = "$id.pcm"
    )
}

enum class SignalType {
    SINE_1KHZ,
    STEREO_CHANNEL_ID,
    DUAL_TONE_IMD,
    PINK_NOISE,
    LOG_SWEEP,
    HI_RES_96K_HARMONIC
}

object ReferenceSignals {
    val ALL: List<ReferenceTestSignal> = listOf(
        ReferenceTestSignal(
            id = "ref_1khz_48k",
            title = "1 kHz Sine Reference (-6 dBFS)",
            subtitle = "Bit-depth & THD verification tone",
            sampleRateHz = 48000,
            bitDepth = 24,
            durationSec = 60,
            signalType = SignalType.SINE_1KHZ
        ),
        ReferenceTestSignal(
            id = "ref_hires_96k",
            title = "Hi-Res Harmonic Triad (24/96)",
            subtitle = "Warm A-major chord for EQ & DAC audition",
            sampleRateHz = 96000,
            bitDepth = 24,
            durationSec = 60,
            signalType = SignalType.HI_RES_96K_HARMONIC
        ),
        ReferenceTestSignal(
            id = "ref_channel_id",
            title = "Stereo L/R Channel ID & Phase",
            subtitle = "Alternates 440 Hz Left and 660 Hz Right",
            sampleRateHz = 44100,
            bitDepth = 16,
            durationSec = 30,
            signalType = SignalType.STEREO_CHANNEL_ID
        ),
        ReferenceTestSignal(
            id = "ref_log_sweep",
            title = "20 Hz – 20 kHz Log Sweep",
            subtitle = "Frequency response & DSP filter check",
            sampleRateHz = 48000,
            bitDepth = 24,
            durationSec = 20,
            signalType = SignalType.LOG_SWEEP
        ),
        ReferenceTestSignal(
            id = "ref_pink_noise",
            title = "Pink Noise (-12 dBFS)",
            subtitle = "Broadband FFT & room/headphone balance",
            sampleRateHz = 48000,
            bitDepth = 24,
            durationSec = 45,
            signalType = SignalType.PINK_NOISE
        ),
        ReferenceTestSignal(
            id = "ref_dual_imd",
            title = "IMD Dual-Tone (60 Hz + 7 kHz)",
            subtitle = "Intermodulation distortion & headroom check",
            sampleRateHz = 44100,
            bitDepth = 16,
            durationSec = 30,
            signalType = SignalType.DUAL_TONE_IMD
        )
    )
}
