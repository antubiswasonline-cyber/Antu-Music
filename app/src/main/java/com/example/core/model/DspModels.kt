package com.example.core.model

enum class EqMode(val label: String, val bandCount: Int) {
    BAND_10("10-Band", 10),
    BAND_20("20-Band", 20),
    BAND_31("31-Band", 31),
    PARAMETRIC("Parametric", 6)
}

data class ParametricBand(
    val frequencyHz: Float,
    val gainDb: Float,
    val q: Float = 1.0f,
    val filterType: FilterKind = FilterKind.PEAKING
)

enum class FilterKind(val label: String) {
    PEAKING("Peak"),
    LOW_SHELF("Low Shelf"),
    HIGH_SHELF("High Shelf")
}

data class DspSettings(
    val enabled: Boolean = false,
    val eqEnabled: Boolean = true,
    val eqMode: EqMode = EqMode.BAND_10,
    val band10GainsDb: List<Float> = List(10) { 0f },
    val band20GainsDb: List<Float> = List(20) { 0f },
    val band31GainsDb: List<Float> = List(31) { 0f },
    val parametricBands: List<ParametricBand> = defaultParametricBands(),
    val preampDb: Float = 0f,
    val replayGainEnabled: Boolean = false,
    val replayGainOffsetDb: Float = 0f,
    val crossfeedEnabled: Boolean = false,
    val crossfeedLevel: Float = 0.35f,
    val bassBoostEnabled: Boolean = false,
    val bassBoostDb: Float = 4.0f, // 0f..12f dB low-shelf @ 85 Hz
    val virtualizerEnabled: Boolean = false,
    val virtualizerLevel: Float = 0.35f, // 0f..1f stereo spatial ambience
    val stereoWidth: Float = 1.0f, // 0f mono, 1f neutral, 2f wide
    val channelBalance: Float = 0f, // -1f left, +1f right
    val highPassEnabled: Boolean = false,
    val highPassFreqHz: Float = 30f,
    val lowPassEnabled: Boolean = false,
    val lowPassFreqHz: Float = 18000f,
    val limiterEnabled: Boolean = true,
    val limiterThresholdDb: Float = -0.3f,
    val activePresetName: String = "Flat Reference"
) {
    val hasActiveProcessing: Boolean
        get() = enabled && (
            preampDb != 0f ||
                replayGainEnabled ||
                crossfeedEnabled ||
                (bassBoostEnabled && bassBoostDb > 0.05f) ||
                (virtualizerEnabled && virtualizerLevel > 0.01f) ||
                stereoWidth != 1.0f ||
                channelBalance != 0f ||
                highPassEnabled ||
                lowPassEnabled ||
                (eqEnabled && currentEqGains().any { kotlin.math.abs(it) > 0.05f })
            )

    fun currentEqGains(): List<Float> = when (eqMode) {
        EqMode.BAND_10 -> band10GainsDb
        EqMode.BAND_20 -> band20GainsDb
        EqMode.BAND_31 -> band31GainsDb
        EqMode.PARAMETRIC -> parametricBands.map { it.gainDb }
    }
}

object EqFrequencies {
    val BAND_10 = listOf(31f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BAND_20 = listOf(
        31f, 44f, 63f, 88f, 125f, 177f, 250f, 355f, 500f, 710f,
        1000f, 1400f, 2000f, 2800f, 4000f, 5600f, 8000f, 11300f, 16000f, 20000f
    )
    val BAND_31 = listOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
        200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
        2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )

    fun formatFreq(hz: Float): String = when {
        hz >= 1000f && hz % 1000f == 0f -> "${(hz / 1000f).toInt()}k"
        hz >= 1000f -> String.format(java.util.Locale.US, "%.1fk", hz / 1000f)
        hz % 1f == 0f -> "${hz.toInt()}"
        else -> String.format(java.util.Locale.US, "%.1f", hz)
    }
}

fun defaultParametricBands(): List<ParametricBand> = listOf(
    ParametricBand(60f, 0f, 0.71f, FilterKind.LOW_SHELF),
    ParametricBand(220f, 0f, 1.0f, FilterKind.PEAKING),
    ParametricBand(800f, 0f, 1.2f, FilterKind.PEAKING),
    ParametricBand(2800f, 0f, 1.4f, FilterKind.PEAKING),
    ParametricBand(6500f, 0f, 1.2f, FilterKind.PEAKING),
    ParametricBand(12000f, 0f, 0.71f, FilterKind.HIGH_SHELF)
)

data class DspPresetItem(
    val id: Long = 0,
    val name: String,
    val description: String,
    val eqMode: EqMode = EqMode.BAND_10,
    val gainsDb: List<Float>,
    val preampDb: Float = 0f,
    val crossfeedEnabled: Boolean = false,
    val stereoWidth: Float = 1.0f,
    val isBuiltIn: Boolean = false
)
