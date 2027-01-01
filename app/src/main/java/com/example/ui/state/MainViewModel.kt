package com.example.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AntuAudioApplication
import com.example.audio.engine.AudioEngineManager
import com.example.audio.engine.EngineTestResult
import com.example.audio.scanner.LibraryScanner
import com.example.core.database.DiagnosticLogEntity
import com.example.core.database.PlaybackHistoryEntity
import com.example.core.database.PlaylistWithCount
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioEngineId
import com.example.core.model.AudioTrackItem
import com.example.core.model.BitDepthEncoding
import com.example.core.model.DsdPlaybackMode
import com.example.core.model.DspPresetItem
import com.example.core.model.DspSettings
import com.example.core.model.EngineStatusSnapshot
import com.example.core.model.EqMode
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.OutputRouteType
import com.example.core.model.PlaybackState
import com.example.core.model.ReferenceSignals
import com.example.core.model.ReferenceTestSignal
import com.example.core.model.ResamplerMethod
import com.example.core.model.SortOrder
import com.example.core.model.UsbDacDeviceInfo
import com.example.core.preferences.UserSettings
import com.example.core.registry.AudioRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    HOME("Home"),
    LIBRARY("Library"),
    AUDIO_LAB("Lab"),
    DSP("DSP"),
    SETTINGS("Settings")
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AntuAudioApplication
    private val repo = app.repository
    private val prefs = app.preferences
    private val outputRouter = app.outputRouter
    private val usbManager = app.usbDacManager
    val playback = app.playbackController

    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings()
    )

    val playbackState: StateFlow<PlaybackState> = playback.state
    val engineStatuses: StateFlow<Map<AudioEngineId, EngineStatusSnapshot>> = AudioEngineManager.engineStatuses
    private val _testingEngineId = MutableStateFlow<AudioEngineId?>(null)
    val testingEngineId: StateFlow<AudioEngineId?> = _testingEngineId.asStateFlow()
    private val _engineTestResults = MutableStateFlow<Map<AudioEngineId, EngineTestResult>>(emptyMap())
    val engineTestResults: StateFlow<Map<AudioEngineId, EngineTestResult>> = _engineTestResults.asStateFlow()
    val spectrum: StateFlow<FloatArray> = playback.spectrum
    val waveform: StateFlow<FloatArray> = playback.waveform
    val outputDevices: StateFlow<List<OutputDeviceInfo>> = outputRouter.devices
    val usbDevices: StateFlow<List<UsbDacDeviceInfo>> = usbManager.usbDevices
    val usbLastEvent: StateFlow<String?> = usbManager.lastEvent

    val allTracks: StateFlow<List<AudioTrackItem>> = repo.allTracks.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val favoriteTracks: StateFlow<List<AudioTrackItem>> = repo.favoriteTracks.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val recentlyPlayed: StateFlow<List<AudioTrackItem>> = repo.recentlyPlayed.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val recentlyAdded: StateFlow<List<AudioTrackItem>> = repo.recentlyAdded.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val playlists: StateFlow<List<PlaylistWithCount>> = repo.playlists.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val dspPresets: StateFlow<List<DspPresetItem>> = repo.dspPresets.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val playbackHistory: StateFlow<List<PlaybackHistoryEntity>> = repo.playbackHistory.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val diagnosticLogs: StateFlow<List<DiagnosticLogEntity>> = repo.diagnosticLogs.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    private val _selectedTab = MutableStateFlow(AppTab.HOME)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _showNowPlaying = MutableStateFlow(false)
    val showNowPlaying: StateFlow<Boolean> = _showNowPlaying.asStateFlow()

    private val _showAudioInfo = MutableStateFlow(false)
    val showAudioInfo: StateFlow<Boolean> = _showAudioInfo.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.TITLE)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scannedCount = MutableStateFlow(0)
    val scannedCount: StateFlow<Int> = _scannedCount.asStateFlow()

    private val _scanTotalCount = MutableStateFlow(0)
    val scanTotalCount: StateFlow<Int> = _scanTotalCount.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    @OptIn(FlowPreview::class)
    val filteredTracks: StateFlow<List<AudioTrackItem>> = combine(
        allTracks,
        _searchQuery.debounce(120L),
        _sortOrder
    ) { tracks, q, sort ->
        val trimmed = q.trim().lowercase()
        val matched = if (trimmed.isEmpty()) tracks else tracks.filter {
            it.title.lowercase().contains(trimmed) ||
                it.artist.lowercase().contains(trimmed) ||
                it.album.lowercase().contains(trimmed) ||
                it.genre.lowercase().contains(trimmed) ||
                it.codec.lowercase().contains(trimmed) ||
                it.fileName.lowercase().contains(trimmed)
        }
        when (sort) {
            SortOrder.TITLE -> matched.sortedBy { it.title.lowercase() }
            SortOrder.ARTIST -> matched.sortedBy { it.artist.lowercase() }
            SortOrder.ALBUM -> matched.sortedBy { it.album.lowercase() }
            SortOrder.RECENTLY_ADDED -> matched.sortedByDescending { it.dateAddedMs }
            SortOrder.SAMPLE_RATE -> matched.sortedByDescending { it.sampleRateHz }
            SortOrder.DURATION -> matched.sortedByDescending { it.durationMs }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun openNowPlaying() {
        if (playbackState.value.currentTrack != null) {
            _showNowPlaying.value = true
        }
    }

    fun closeNowPlaying() {
        _showNowPlaying.value = false
    }

    fun openAudioInfo() {
        _showAudioInfo.value = true
    }

    fun closeAudioInfo() {
        _showAudioInfo.value = false
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setSortOrder(order: SortOrder) {
        _sortOrder.value = order
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    // Playback actions — keep user on current screen showing Mini Player only
    fun playTrackList(tracks: List<AudioTrackItem>, index: Int) {
        playback.playQueue(tracks, index)
    }

    fun playTestSignal(signal: ReferenceTestSignal) {
        val all = ReferenceSignals.ALL.map { it.toAudioTrackItem() }
        val idx = ReferenceSignals.ALL.indexOfFirst { it.id == signal.id }.coerceAtLeast(0)
        playback.playQueue(all, idx)
        _bannerMessage.value = "Playing live reference signal: ${signal.title}"
    }

    fun toggleFavorite(track: AudioTrackItem) {
        if (track.id <= 0) return
        val currentlyFavorite = allTracks.value.firstOrNull { it.id == track.id }?.isFavorite
            ?: favoriteTracks.value.any { it.id == track.id }
        val newFavorite = !currentlyFavorite
        playback.updateTrackFavorite(track.id, newFavorite)
        _bannerMessage.value = if (newFavorite) "Added to Favorites" else "Removed from Favorites"
        viewModelScope.launch {
            repo.setFavorite(track.id, newFavorite)
        }
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<AudioTrackItem>> =
        repo.observePlaylistTracks(playlistId)

    // Library scanning & SAF import
    fun scanDeviceMediaStore() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            _scannedCount.value = 0
            _scanTotalCount.value = 0
            val added = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val found = LibraryScanner.scanMediaStore(app) { scanned, total ->
                    _scannedCount.value = scanned
                    _scanTotalCount.value = total
                }
                var count = 0
                for (t in found) {
                    repo.upsertTrack(t)
                    count++
                }
                _scannedCount.value = count
                if (_scanTotalCount.value < count) _scanTotalCount.value = count
                repo.logDiagnostic("SCANNER", "INFO", "MediaStore scan finished: $count audio file(s) indexed")
                count
            }
            _bannerMessage.value = if (added > 0) {
                "Indexed $added audio file(s) from device storage"
            } else {
                "No music files found in MediaStore. Import a folder or play a reference signal in Audio Lab."
            }
            _isScanning.value = false
            _scannedCount.value = 0
            _scanTotalCount.value = 0
        }
    }

    fun importFolderUri(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            val found = LibraryScanner.importDocumentTree(app, treeUri)
            for (t in found) repo.upsertTrack(t)
            repo.logDiagnostic("SAF", "INFO", "Imported ${found.size} file(s) from SAF folder")
            _bannerMessage.value = if (found.isNotEmpty()) {
                "Imported ${found.size} audio file(s) from folder"
            } else {
                "No supported audio files found in selected folder"
            }
            _isScanning.value = false
        }
    }

    fun importFileUri(fileUri: Uri, playImmediately: Boolean = false) {
        viewModelScope.launch {
            _isScanning.value = true
            val entity = LibraryScanner.importSingleFile(app, fileUri)
            if (entity != null) {
                val id = repo.upsertTrack(entity)
                val item = entity.copy(id = id).toModel()
                repo.logDiagnostic("SAF", "INFO", "Imported file: ${item.fileName} (${item.qualityBadge})")
                _bannerMessage.value = "Imported \"${item.title}\" (${item.qualityBadge})"
                if (playImmediately) {
                    playback.playSingle(item)
                }
            } else {
                _bannerMessage.value = "Could not parse selected audio file"
            }
            _isScanning.value = false
        }
    }

    fun updateTrackMetadata(
        trackId: Long,
        title: String,
        artist: String,
        album: String,
        genre: String,
        composer: String,
        year: Int
    ) {
        viewModelScope.launch {
            repo.updateMetadata(trackId, title.trim(), artist.trim(), album.trim(), genre.trim(), composer.trim(), year)
            _bannerMessage.value = "Metadata updated"
        }
    }

    fun deleteTrack(trackId: Long) {
        viewModelScope.launch {
            repo.deleteTrack(trackId)
        }
    }

    // Playlists
    fun createPlaylist(name: String, description: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.createPlaylist(name, description)
            _bannerMessage.value = "Playlist \"${name.trim()}\" created"
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            repo.addTrackToPlaylist(playlistId, trackId)
            _bannerMessage.value = "Added track to playlist"
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repo.deletePlaylist(playlistId)
        }
    }

    // Settings & DSP
    fun setDarkTheme(enabled: Boolean) = viewModelScope.launch {
        prefs.updateThemeMode(if (enabled) com.example.core.preferences.ThemeMode.DARK else com.example.core.preferences.ThemeMode.WHITE)
    }
    fun setThemeMode(mode: com.example.core.preferences.ThemeMode) = viewModelScope.launch { prefs.updateThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefs.updateDynamicColor(enabled) }
    fun setAccentPalette(palette: com.example.core.preferences.AccentPalette) = viewModelScope.launch { prefs.updateAccentPalette(palette) }
    fun setBitPerfectMode(enabled: Boolean) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(bitPerfectMode = enabled))
        prefs.updateBitPerfect(enabled)
        if (enabled) {
            playback.setVolume(1.0f)
            repo.logDiagnostic("QUALITY", "INFO", "Bit-Perfect Mode enabled — DSP & resampling bypassed where possible")
        } else {
            repo.logDiagnostic("QUALITY", "INFO", "Bit-Perfect Mode disabled")
        }
    }
    fun setPreferredEngine(id: AudioEngineId) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(preferredEngine = id))
        prefs.updatePreferredEngine(id)
        _bannerMessage.value = "Switched engine to ${id.shortName}"
        repo.logDiagnostic("ENGINE", "INFO", "Preferred engine set to ${id.displayName}")
    }
    fun setPreferredDecoder(id: AudioDecoderId) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(preferredDecoder = id))
        prefs.updatePreferredDecoder(id)
        _bannerMessage.value = "Switched decoder to ${id.shortName}"
        repo.logDiagnostic("DECODER", "INFO", "Preferred decoder set to ${id.displayName}")
    }
    fun setAutoFallback(enabled: Boolean) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(autoDecoderFallback = enabled))
        prefs.updateAutoFallback(enabled)
    }
    fun setDsdMode(mode: DsdPlaybackMode) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(dsdPlaybackMode = mode))
        prefs.updateDsdMode(mode)
    }
    fun setBitDepthEncoding(enc: BitDepthEncoding) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(bitDepthEncoding = enc))
        prefs.updateBitDepth(enc)
    }
    fun setResamplerMethod(method: ResamplerMethod) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(resamplerMethod = method))
        prefs.updateResampler(method)
    }
    fun setTargetSampleRate(hz: Int) = viewModelScope.launch {
        playback.applySettings(settings.value.copy(targetSampleRateHz = hz))
        prefs.updateTargetSampleRate(hz)
    }
    fun setGapless(enabled: Boolean) = viewModelScope.launch { prefs.updateGapless(enabled) }
    fun setCrossfade(sec: Int) = viewModelScope.launch { prefs.updateCrossfade(sec) }
    fun setDeveloperMode(enabled: Boolean) = viewModelScope.launch { prefs.updateDeveloperMode(enabled) }
    fun setPreferredOutputDevice(id: Int) = viewModelScope.launch {
        prefs.updateOutputDevice(id)
        repo.logDiagnostic("OUTPUT", "INFO", "Preferred output device ID changed to $id")
        val targetRoute = if (id == -1) {
            outputDevices.value.firstOrNull { it.type == OutputRouteType.USB_DAC }?.type
                ?: outputDevices.value.firstOrNull { it.type == OutputRouteType.WIRED }?.type
                ?: outputDevices.value.firstOrNull { it.type == OutputRouteType.BLUETOOTH }?.type
                ?: OutputRouteType.SPEAKER
        } else {
            outputDevices.value.firstOrNull { it.id == id }?.type ?: OutputRouteType.SPEAKER
        }
        autoApplyProfileForRoute(targetRoute)
    }

    fun bindPresetToOutputRoute(route: OutputRouteType, presetName: String?) = viewModelScope.launch {
        prefs.setOutputDspProfile(route, presetName)
        val msg = if (presetName.isNullOrBlank()) {
            "Cleared DSP profile for ${route.label}"
        } else {
            "Linked \"$presetName\" to ${route.label}"
        }
        _bannerMessage.value = msg
        repo.logDiagnostic("DSP", "INFO", msg)
    }

    fun setAutoSwitchOutputProfile(enabled: Boolean) = viewModelScope.launch {
        prefs.updateAutoSwitchOutputProfile(enabled)
    }

    fun setGestureControls(enabled: Boolean) = viewModelScope.launch {
        prefs.updateGestureControls(enabled)
    }

    fun setLibraryGridView(grid: Boolean) = viewModelScope.launch {
        prefs.updateLibraryGridView(grid)
    }

    private fun autoApplyProfileForRoute(route: OutputRouteType) {
        val cur = settings.value
        if (!cur.autoSwitchOutputProfile || cur.bitPerfectMode) return
        val presetName = cur.outputDspProfiles[route] ?: return
        val preset = dspPresets.value.firstOrNull { it.name == presetName } ?: return
        if (cur.dsp.activePresetName == preset.name) return
        applyPreset(preset)
        _bannerMessage.value = "Auto-applied \"$presetName\" for ${route.label}"
    }
    fun setVisualizerStyle(style: Int) = viewModelScope.launch { prefs.updateVisualizerStyle(style) }
    fun setSpectrumViewMode(mode: Int) = viewModelScope.launch { prefs.updateSpectrumViewMode(mode) }

    fun updateDsp(transform: (DspSettings) -> DspSettings) {
        viewModelScope.launch {
            val next = transform(settings.value.dsp)
            prefs.saveDsp(next)
            playback.applySettings(settings.value.copy(dsp = next))
        }
    }

    fun applyPreset(preset: DspPresetItem) {
        updateDsp { cur ->
            val adjusted10 = if (preset.eqMode == EqMode.BAND_10 && preset.gainsDb.size == 10) preset.gainsDb else cur.band10GainsDb
            val adjusted20 = if (preset.eqMode == EqMode.BAND_20 && preset.gainsDb.size == 20) preset.gainsDb else cur.band20GainsDb
            val adjusted31 = if (preset.eqMode == EqMode.BAND_31 && preset.gainsDb.size == 31) preset.gainsDb else cur.band31GainsDb
            cur.copy(
                enabled = true,
                eqEnabled = true,
                eqMode = preset.eqMode,
                band10GainsDb = adjusted10,
                band20GainsDb = adjusted20,
                band31GainsDb = adjusted31,
                preampDb = preset.preampDb,
                crossfeedEnabled = preset.crossfeedEnabled,
                stereoWidth = preset.stereoWidth,
                activePresetName = preset.name
            )
        }
        _bannerMessage.value = "Applied DSP preset: ${preset.name}"
    }

    fun saveCurrentAsPreset(name: String, description: String) {
        if (name.isBlank()) return
        val dsp = settings.value.dsp
        viewModelScope.launch {
            repo.saveDspPreset(
                name = name,
                description = description.ifBlank { "Custom ${dsp.eqMode.label} curve" },
                eqMode = dsp.eqMode,
                gainsDb = dsp.currentEqGains(),
                preampDb = dsp.preampDb,
                crossfeedEnabled = dsp.crossfeedEnabled,
                stereoWidth = dsp.stereoWidth
            )
            updateDsp { it.copy(activePresetName = name.trim()) }
            _bannerMessage.value = "Saved preset \"${name.trim()}\""
        }
    }

    fun deleteUserPreset(id: Long) = viewModelScope.launch { repo.deleteUserPreset(id) }

    // Hardware & USB DAC
    fun refreshHardwareOutputs() {
        outputRouter.refreshDevices()
        usbManager.refresh()
        reprobeEngines()
        _bannerMessage.value = "Refreshed output routes, USB bus & engine availability"
    }

    fun reprobeEngines() {
        val result = AudioEngineManager.detectAllEngines(app)
        viewModelScope.launch {
            val summary = result.entries.joinToString(", ") { "${it.key.shortName}=${it.value.status.label}" }
            repo.logDiagnostic("ENGINE", "INFO", "Availability probe: $summary")
        }
    }

    fun runEngineSelfTest(engineId: AudioEngineId) {
        if (_testingEngineId.value != null) return
        _testingEngineId.value = engineId
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result = AudioEngineManager.runEngineSelfTest(
                context = app,
                id = engineId,
                sampleRateHz = getNativeMixerRate()
            )
            _engineTestResults.value = _engineTestResults.value + (engineId to result)
            repo.logDiagnostic(
                "SELF_TEST",
                if (result.passed) "INFO" else "ERROR",
                "${engineId.shortName}: ${result.summary}"
            )
            _bannerMessage.value = "${engineId.shortName} test: ${if (result.passed) "PASSED" else "FAILED"}"
            _testingEngineId.value = null
        }
    }

    fun requestUsbPermission(deviceId: Int) {
        usbManager.requestPermission(deviceId)
    }

    fun clearLogs() = viewModelScope.launch { repo.clearLogs() }
    fun clearHistory() = viewModelScope.launch { repo.clearHistory() }

    fun getNativeMixerRate(): Int = outputRouter.getNativeSampleRateHz()
    fun getNativeBufferFrames(): Int = outputRouter.getNativeFramesPerBuffer()

    fun shareDiagnosticReport() {
        viewModelScope.launch {
            val logs = repo.getRecentLogs()
            val tel = playbackState.value.telemetry
            val devs = outputDevices.value
            val usbs = usbDevices.value
            val rt = Runtime.getRuntime()
            val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
            val maxMb = rt.maxMemory() / (1024 * 1024)

            val report = buildString {
                appendLine("=== ANTU MUSIC DIAGNOSTIC REPORT ===")
                appendLine("Developer: Antu Biswas (antu.biswas.me@gmail.com)")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                appendLine("Native Mixer: ${getNativeMixerRate()} Hz / ${getNativeBufferFrames()} frames/buffer")
                appendLine("JVM Memory: ${usedMb} MB / ${maxMb} MB")
                appendLine()
                appendLine("-- Active Pipeline --")
                appendLine("Engine: ${tel.activeEngine.displayName}")
                appendLine("Decoder: ${tel.activeDecoder.displayName} (${tel.decoderImplementationName})")
                appendLine("Source: ${tel.sourceSampleRateHz} Hz / ${tel.sourceBitDepth}-bit / ${tel.sourceChannels} ch")
                appendLine("Output: ${tel.outputSampleRateHz} Hz / ${tel.outputBitDepthLabel} / ${tel.outputDeviceName}")
                appendLine("Bit-Perfect: ${tel.bitPerfectReport.status.label}")
                appendLine("Underruns: ${tel.underrunCount} | Buffer: ${tel.bufferFrames} frames | Clipped: ${tel.clippedSamples}")
                appendLine()
                appendLine("-- Audio Engines (${engineStatuses.value.size}) --")
                engineStatuses.value.forEach { (id, snap) ->
                    val test = _engineTestResults.value[id]?.summary
                    appendLine("- ${id.displayName}: ${snap.status.label} | ${snap.detail}${if (test != null) " | Test=$test" else ""}")
                }
                appendLine()
                appendLine("-- Output Devices (${devs.size}) --")
                devs.forEach { d ->
                    appendLine("- [${d.type.label}] ${d.productName} | rates=${d.sampleRates.joinToString()} | enc=${d.encodings.joinToString()}")
                }
                appendLine()
                appendLine("-- USB Devices (${usbs.size}) --")
                usbs.forEach { u ->
                    appendLine("- ${u.manufacturerName} ${u.productName} (VID:${u.vendorId} PID:${u.productId}, audioClass=${u.isAudioClass}, perm=${u.hasPermission})")
                }
                appendLine()
                appendLine("-- Registered Formats (${AudioRegistry.FORMATS.size}) --")
                AudioRegistry.FORMATS.forEach { f ->
                    appendLine("- ${f.formatName}: ${f.status.label} (${f.decoder.shortName})")
                }
                appendLine()
                appendLine("-- Recent Engine Logs (sanitized) --")
                logs.take(50).forEach { l ->
                    appendLine("[${l.level}] [${l.category}] ${l.message}")
                }
            }

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Antu Music Diagnostic Report")
                putExtra(Intent.EXTRA_TEXT, report)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(sendIntent, "Export Antu Music Diagnostics").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { app.startActivity(chooser) }
        }
    }
}
