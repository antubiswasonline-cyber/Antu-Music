package com.example.core.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioEngineId
import com.example.core.model.BitDepthEncoding
import com.example.core.model.DsdPlaybackMode
import com.example.core.model.DspSettings
import com.example.core.model.EqMode
import com.example.core.model.OutputRouteType
import com.example.core.model.ResamplerMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "antu_audio_prefs")

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    BLACK("Black"),
    WHITE("White"),
    SYSTEM("System")
}

enum class AccentPalette(val label: String) {
    CRIMSON_RED("Crimson Red"),
    OCEAN_CYAN("Ocean Cyan"),
    ROYAL_VIOLET("Royal Violet"),
    AMBER_GOLD("Amber Gold")
}

data class UserSettings(
    val darkTheme: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val accentPalette: AccentPalette = AccentPalette.CRIMSON_RED,
    val bitPerfectMode: Boolean = false,
    val preferredEngine: AudioEngineId = AudioEngineId.AUTO,
    val preferredDecoder: AudioDecoderId = AudioDecoderId.AUTO,
    val autoDecoderFallback: Boolean = true,
    val dsdPlaybackMode: DsdPlaybackMode = DsdPlaybackMode.CONVERT_PCM,
    val bitDepthEncoding: BitDepthEncoding = BitDepthEncoding.AUTO,
    val resamplerMethod: ResamplerMethod = ResamplerMethod.NONE,
    val targetSampleRateHz: Int = 0, // 0 = Preserve source
    val gaplessEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val developerMode: Boolean = false,
    val preferredOutputDeviceId: Int = -1, // -1 = System Default
    val showSpectrumOnNowPlaying: Boolean = true,
    val visualizerStyle: Int = 0, // 0 = Art, 1 = GL FFT, 2 = Waveform, 3 = Radial
    val spectrumViewMode: Int = 0, // 0 = Bars, 1 = Waterfall, 2 = Peak Meter
    val dsp: DspSettings = DspSettings(),
    val outputDspProfiles: Map<OutputRouteType, String> = emptyMap(),
    val autoSwitchOutputProfile: Boolean = true,
    val gestureControlsEnabled: Boolean = true,
    val libraryGridView: Boolean = false
)

class AudioPreferences(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val BIT_PERFECT = booleanPreferencesKey("bit_perfect")
        val PREFERRED_ENGINE = stringPreferencesKey("preferred_engine")
        val PREFERRED_DECODER = stringPreferencesKey("preferred_decoder")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_fallback")
        val DSD_MODE = stringPreferencesKey("dsd_mode")
        val BIT_DEPTH = stringPreferencesKey("bit_depth")
        val RESAMPLER = stringPreferencesKey("resampler")
        val TARGET_SR = intPreferencesKey("target_sample_rate")
        val GAPLESS = booleanPreferencesKey("gapless")
        val CROSSFADE = intPreferencesKey("crossfade_sec")
        val DEV_MODE = booleanPreferencesKey("developer_mode")
        val OUTPUT_DEVICE_ID = intPreferencesKey("output_device_id")
        val SHOW_SPECTRUM = booleanPreferencesKey("show_spectrum")
        val VISUALIZER_STYLE = intPreferencesKey("visualizer_style")
        val SPECTRUM_VIEW_MODE = intPreferencesKey("spectrum_view_mode")

        // DSP
        val DSP_ENABLED = booleanPreferencesKey("dsp_enabled")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_MODE = stringPreferencesKey("eq_mode")
        val EQ_10 = stringPreferencesKey("eq_10")
        val EQ_20 = stringPreferencesKey("eq_20")
        val EQ_31 = stringPreferencesKey("eq_31")
        val PREAMP = floatPreferencesKey("dsp_preamp")
        val RG_ENABLED = booleanPreferencesKey("dsp_rg_enabled")
        val CROSSFEED = booleanPreferencesKey("dsp_crossfeed")
        val CROSSFEED_LEVEL = floatPreferencesKey("dsp_crossfeed_level")
        val BASS_BOOST = booleanPreferencesKey("dsp_bass_boost")
        val BASS_BOOST_DB = floatPreferencesKey("dsp_bass_boost_db")
        val VIRTUALIZER = booleanPreferencesKey("dsp_virtualizer")
        val VIRTUALIZER_LEVEL = floatPreferencesKey("dsp_virtualizer_level")
        val STEREO_WIDTH = floatPreferencesKey("dsp_stereo_width")
        val BALANCE = floatPreferencesKey("dsp_balance")
        val HPF_ENABLED = booleanPreferencesKey("dsp_hpf_enabled")
        val HPF_FREQ = floatPreferencesKey("dsp_hpf_freq")
        val LPF_ENABLED = booleanPreferencesKey("dsp_lpf_enabled")
        val LPF_FREQ = floatPreferencesKey("dsp_lpf_freq")
        val LIMITER = booleanPreferencesKey("dsp_limiter")
        val PRESET_NAME = stringPreferencesKey("dsp_preset_name")
        val OUTPUT_DSP_PROFILES = stringPreferencesKey("output_dsp_profiles")
        val AUTO_SWITCH_OUTPUT_PROFILE = booleanPreferencesKey("auto_switch_output_profile")
        val GESTURE_CONTROLS = booleanPreferencesKey("gesture_controls_enabled")
        val LIBRARY_GRID_VIEW = booleanPreferencesKey("library_grid_view")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { p ->
        UserSettings(
            darkTheme = p[Keys.DARK_THEME] ?: true,
            themeMode = enumOrDefault(p[Keys.THEME_MODE], ThemeMode.DARK),
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            accentPalette = enumOrDefault(p[Keys.ACCENT_PALETTE], AccentPalette.CRIMSON_RED),
            bitPerfectMode = p[Keys.BIT_PERFECT] ?: false,
            preferredEngine = enumOrDefault(p[Keys.PREFERRED_ENGINE], AudioEngineId.AUTO),
            preferredDecoder = enumOrDefault(p[Keys.PREFERRED_DECODER], AudioDecoderId.AUTO),
            autoDecoderFallback = p[Keys.AUTO_FALLBACK] ?: true,
            dsdPlaybackMode = enumOrDefault(p[Keys.DSD_MODE], DsdPlaybackMode.CONVERT_PCM),
            bitDepthEncoding = enumOrDefault(p[Keys.BIT_DEPTH], BitDepthEncoding.AUTO),
            resamplerMethod = enumOrDefault(p[Keys.RESAMPLER], ResamplerMethod.NONE),
            targetSampleRateHz = p[Keys.TARGET_SR] ?: 0,
            gaplessEnabled = p[Keys.GAPLESS] ?: true,
            crossfadeSeconds = p[Keys.CROSSFADE] ?: 0,
            developerMode = p[Keys.DEV_MODE] ?: false,
            preferredOutputDeviceId = p[Keys.OUTPUT_DEVICE_ID] ?: -1,
            showSpectrumOnNowPlaying = p[Keys.SHOW_SPECTRUM] ?: true,
            visualizerStyle = p[Keys.VISUALIZER_STYLE] ?: 0,
            spectrumViewMode = p[Keys.SPECTRUM_VIEW_MODE] ?: 0,
            dsp = DspSettings(
                enabled = p[Keys.DSP_ENABLED] ?: false,
                eqEnabled = p[Keys.EQ_ENABLED] ?: true,
                eqMode = enumOrDefault(p[Keys.EQ_MODE], EqMode.BAND_10),
                band10GainsDb = parseCsv(p[Keys.EQ_10], 10),
                band20GainsDb = parseCsv(p[Keys.EQ_20], 20),
                band31GainsDb = parseCsv(p[Keys.EQ_31], 31),
                preampDb = p[Keys.PREAMP] ?: 0f,
                replayGainEnabled = p[Keys.RG_ENABLED] ?: false,
                crossfeedEnabled = p[Keys.CROSSFEED] ?: false,
                crossfeedLevel = p[Keys.CROSSFEED_LEVEL] ?: 0.35f,
                bassBoostEnabled = p[Keys.BASS_BOOST] ?: false,
                bassBoostDb = p[Keys.BASS_BOOST_DB] ?: 4.0f,
                virtualizerEnabled = p[Keys.VIRTUALIZER] ?: false,
                virtualizerLevel = p[Keys.VIRTUALIZER_LEVEL] ?: 0.35f,
                stereoWidth = p[Keys.STEREO_WIDTH] ?: 1.0f,
                channelBalance = p[Keys.BALANCE] ?: 0f,
                highPassEnabled = p[Keys.HPF_ENABLED] ?: false,
                highPassFreqHz = p[Keys.HPF_FREQ] ?: 30f,
                lowPassEnabled = p[Keys.LPF_ENABLED] ?: false,
                lowPassFreqHz = p[Keys.LPF_FREQ] ?: 18000f,
                limiterEnabled = p[Keys.LIMITER] ?: true,
                activePresetName = p[Keys.PRESET_NAME] ?: "Flat Reference"
            ),
            outputDspProfiles = parseOutputProfiles(p[Keys.OUTPUT_DSP_PROFILES]),
            autoSwitchOutputProfile = p[Keys.AUTO_SWITCH_OUTPUT_PROFILE] ?: true,
            gestureControlsEnabled = p[Keys.GESTURE_CONTROLS] ?: true,
            libraryGridView = p[Keys.LIBRARY_GRID_VIEW] ?: false
        )
    }

    suspend fun updateDarkTheme(enabled: Boolean) = context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    suspend fun updateThemeMode(mode: ThemeMode) = context.dataStore.edit {
        it[Keys.THEME_MODE] = mode.name
        it[Keys.DARK_THEME] = mode != ThemeMode.WHITE
    }
    suspend fun updateDynamicColor(enabled: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    suspend fun updateAccentPalette(palette: AccentPalette) = context.dataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    suspend fun updateBitPerfect(enabled: Boolean) = context.dataStore.edit { it[Keys.BIT_PERFECT] = enabled }
    suspend fun updatePreferredEngine(id: AudioEngineId) = context.dataStore.edit { it[Keys.PREFERRED_ENGINE] = id.name }
    suspend fun updatePreferredDecoder(id: AudioDecoderId) = context.dataStore.edit { it[Keys.PREFERRED_DECODER] = id.name }
    suspend fun updateAutoFallback(enabled: Boolean) = context.dataStore.edit { it[Keys.AUTO_FALLBACK] = enabled }
    suspend fun updateDsdMode(mode: DsdPlaybackMode) = context.dataStore.edit { it[Keys.DSD_MODE] = mode.name }
    suspend fun updateBitDepth(enc: BitDepthEncoding) = context.dataStore.edit { it[Keys.BIT_DEPTH] = enc.name }
    suspend fun updateResampler(method: ResamplerMethod) = context.dataStore.edit { it[Keys.RESAMPLER] = method.name }
    suspend fun updateTargetSampleRate(hz: Int) = context.dataStore.edit { it[Keys.TARGET_SR] = hz }
    suspend fun updateGapless(enabled: Boolean) = context.dataStore.edit { it[Keys.GAPLESS] = enabled }
    suspend fun updateCrossfade(seconds: Int) = context.dataStore.edit { it[Keys.CROSSFADE] = seconds }
    suspend fun updateDeveloperMode(enabled: Boolean) = context.dataStore.edit { it[Keys.DEV_MODE] = enabled }
    suspend fun updateOutputDevice(id: Int) = context.dataStore.edit { it[Keys.OUTPUT_DEVICE_ID] = id }
    suspend fun updateVisualizerStyle(style: Int) = context.dataStore.edit { it[Keys.VISUALIZER_STYLE] = style }
    suspend fun updateSpectrumViewMode(mode: Int) = context.dataStore.edit { it[Keys.SPECTRUM_VIEW_MODE] = mode.coerceIn(0, 2) }

    suspend fun saveDsp(dsp: DspSettings) = context.dataStore.edit { p ->
        p[Keys.DSP_ENABLED] = dsp.enabled
        p[Keys.EQ_ENABLED] = dsp.eqEnabled
        p[Keys.EQ_MODE] = dsp.eqMode.name
        p[Keys.EQ_10] = dsp.band10GainsDb.joinToString(",")
        p[Keys.EQ_20] = dsp.band20GainsDb.joinToString(",")
        p[Keys.EQ_31] = dsp.band31GainsDb.joinToString(",")
        p[Keys.PREAMP] = dsp.preampDb
        p[Keys.RG_ENABLED] = dsp.replayGainEnabled
        p[Keys.CROSSFEED] = dsp.crossfeedEnabled
        p[Keys.CROSSFEED_LEVEL] = dsp.crossfeedLevel
        p[Keys.BASS_BOOST] = dsp.bassBoostEnabled
        p[Keys.BASS_BOOST_DB] = dsp.bassBoostDb
        p[Keys.VIRTUALIZER] = dsp.virtualizerEnabled
        p[Keys.VIRTUALIZER_LEVEL] = dsp.virtualizerLevel
        p[Keys.STEREO_WIDTH] = dsp.stereoWidth
        p[Keys.BALANCE] = dsp.channelBalance
        p[Keys.HPF_ENABLED] = dsp.highPassEnabled
        p[Keys.HPF_FREQ] = dsp.highPassFreqHz
        p[Keys.LPF_ENABLED] = dsp.lowPassEnabled
        p[Keys.LPF_FREQ] = dsp.lowPassFreqHz
        p[Keys.LIMITER] = dsp.limiterEnabled
        p[Keys.PRESET_NAME] = dsp.activePresetName
    }

    suspend fun setOutputDspProfile(route: OutputRouteType, presetName: String?) = context.dataStore.edit { p ->
        val current = parseOutputProfiles(p[Keys.OUTPUT_DSP_PROFILES]).toMutableMap()
        if (presetName.isNullOrBlank()) current.remove(route)
        else current[route] = presetName.trim()
        p[Keys.OUTPUT_DSP_PROFILES] = current.entries.joinToString(";") { "${it.key.name}=${it.value}" }
    }

    suspend fun updateAutoSwitchOutputProfile(enabled: Boolean) = context.dataStore.edit {
        it[Keys.AUTO_SWITCH_OUTPUT_PROFILE] = enabled
    }

    suspend fun updateGestureControls(enabled: Boolean) = context.dataStore.edit {
        it[Keys.GESTURE_CONTROLS] = enabled
    }

    suspend fun updateLibraryGridView(grid: Boolean) = context.dataStore.edit {
        it[Keys.LIBRARY_GRID_VIEW] = grid
    }

    private fun parseOutputProfiles(raw: String?): Map<OutputRouteType, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(";")
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val route = runCatching { OutputRouteType.valueOf(pair.substring(0, idx).trim()) }.getOrNull()
                    ?: return@mapNotNull null
                val preset = pair.substring(idx + 1).trim()
                if (preset.isEmpty()) null else route to preset
            }
            .toMap()
    }

    private fun parseCsv(csv: String?, expectedSize: Int): List<Float> {
        val parsed = csv?.split(",")?.mapNotNull { it.trim().toFloatOrNull() } ?: emptyList()
        return if (parsed.size == expectedSize) parsed else List(expectedSize) { 0f }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
}
