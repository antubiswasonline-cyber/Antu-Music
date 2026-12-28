package com.example

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.service.AntuPlaybackService
import com.example.ui.components.MiniPlayer
import com.example.ui.screens.AudioInfoSheet
import com.example.ui.screens.AudioLabScreen
import com.example.ui.screens.DspScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.state.AppTab
import com.example.ui.state.MainViewModel
import com.example.ui.theme.AntuAudioTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingAudioIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            AntuAudioTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                accentPalette = settings.accentPalette
            ) {
                AntuAudioRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.playback.onAppForegrounded()
        if (viewModel.playbackState.value.currentTrack != null) {
            AntuPlaybackService.startOrUpdate(this, allowStartFromBackground = true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingAudioIntent(intent)
    }

    private fun handleIncomingAudioIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                runCatching {
                    viewModel.importFileUri(uri, playImmediately = true)
                }
            }
        }
    }
}

@Composable
private fun AntuAudioRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val engineStatuses by viewModel.engineStatuses.collectAsStateWithLifecycle()
    val testingEngineId by viewModel.testingEngineId.collectAsStateWithLifecycle()
    val engineTestResults by viewModel.engineTestResults.collectAsStateWithLifecycle()
    val outputDevices by viewModel.outputDevices.collectAsStateWithLifecycle()
    val usbDevices by viewModel.usbDevices.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val filteredTracks by viewModel.filteredTracks.collectAsStateWithLifecycle()
    val favoriteTracks by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val dspPresets by viewModel.dspPresets.collectAsStateWithLifecycle()
    val diagnosticLogs by viewModel.diagnosticLogs.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val showNowPlaying by viewModel.showNowPlaying.collectAsStateWithLifecycle()
    val showAudioInfo by viewModel.showAudioInfo.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val scannedCount by viewModel.scannedCount.collectAsStateWithLifecycle()
    val scanTotalCount by viewModel.scanTotalCount.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    // SAF Pickers (Zero storage permission required)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.importFolderUri(it) }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importFileUri(it, playImmediately = true) }
    }

    // Audio library permission (strictly audio-only, Play policy compliant)
    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.scanDeviceMediaStore()
        else folderPicker.launch(null)
    }

    // Optional notification permission for system media controls on API 33+
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && viewModel.playbackState.value.currentTrack != null) {
            AntuPlaybackService.startOrUpdate(context, allowStartFromBackground = true)
        } else if (!granted) {
            uiScope.launch {
                val res = snackbarHostState.showSnackbar(
                    message = "Enable notifications to show media controls",
                    actionLabel = "Settings",
                    duration = SnackbarDuration.Long
                )
                if (res == SnackbarResult.ActionPerformed) {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    runCatching { context.startActivity(intent) }
                }
            }
        }
    }
    var notifPromptedThisSession by rememberSaveable { mutableStateOf(false) }
    var notifBlockedHintShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(playbackState.isPlaying, playbackState.currentTrack?.id) {
        if (playbackState.currentTrack != null && (playbackState.isPlaying || playbackState.isPreparing)) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (hasNotifPerm) {
                AntuPlaybackService.startOrUpdate(context, allowStartFromBackground = true)
                val channelBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    nm?.getNotificationChannel(AntuPlaybackService.CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
                if ((nm?.areNotificationsEnabled() == false || channelBlocked) && !notifBlockedHintShown) {
                    notifBlockedHintShown = true
                    val res = snackbarHostState.showSnackbar(
                        message = "Media notifications are blocked in system settings",
                        actionLabel = "Open",
                        duration = SnackbarDuration.Long
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        runCatching { context.startActivity(intent) }
                    }
                }
            } else if (!notifPromptedThisSession) {
                notifPromptedThisSession = true
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val requestScan = {
        val granted = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.scanDeviceMediaStore() else audioPermLauncher.launch(audioPermission)
    }

    // Pressing system 3-button Back or gesture Back on secondary tabs returns to Home before exiting
    BackHandler(enabled = !showNowPlaying && !showAudioInfo && selectedTab != AppTab.HOME) {
        viewModel.selectTab(AppTab.HOME)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 600.dp

        val hasTrack = playbackState.currentTrack != null
        val navBarInsets = WindowInsets.navigationBars.asPaddingValues()
        val mandatoryInsets = WindowInsets.mandatorySystemGestures.asPaddingValues()
        val layoutDirection = LocalLayoutDirection.current
        // Adapt dynamically to both classic 3-button navigation (~48dp) and gesture pill (~16-24dp)
        val systemBottomDp = maxOf(
            navBarInsets.calculateBottomPadding(),
            mandatoryInsets.calculateBottomPadding()
        )
        val systemStartDp = mandatoryInsets.calculateStartPadding(layoutDirection)
        val systemEndDp = mandatoryInsets.calculateEndPadding(layoutDirection)
        val dockHorizontalPad = maxOf(16.dp, minOf(maxOf(systemStartDp, systemEndDp), 28.dp))
        val dockZoneHeight = if (isExpanded) 0.dp else 76.dp
        val miniPlayerZoneHeight = if (hasTrack) 78.dp else 0.dp

        val bottomListPadding = when {
            isExpanded && hasTrack -> miniPlayerZoneHeight + systemBottomDp + 24.dp
            isExpanded -> systemBottomDp + 24.dp
            else -> dockZoneHeight + miniPlayerZoneHeight + systemBottomDp + 20.dp
        }
        val snackbarBottomPadding = when {
            isExpanded -> if (hasTrack) miniPlayerZoneHeight + systemBottomDp + 12.dp else systemBottomDp + 16.dp
            else -> dockZoneHeight + miniPlayerZoneHeight + systemBottomDp + 10.dp
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = snackbarBottomPadding)
                )
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded && !showNowPlaying) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars.only(
                            WindowInsetsSides.Start + WindowInsetsSides.Vertical
                        )
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(tabIcon(tab, selected), contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
                        label = "root_tab_transition"
                    ) { activeTab ->
                    when (activeTab) {
                        AppTab.HOME -> HomeScreen(
                            settings = settings,
                            playbackState = playbackState,
                            allTracks = allTracks,
                            recentlyPlayed = recentlyPlayed,
                            favorites = favoriteTracks,
                            outputDevices = outputDevices,
                            usbDevices = usbDevices,
                            nativeMixerRateHz = viewModel.getNativeMixerRate(),
                            onScanStorage = requestScan,
                            onImportFolder = { folderPicker.launch(null) },
                            onImportFile = { filePicker.launch(arrayOf("audio/*", "*/*")) },
                            onOpenAudioLab = { viewModel.selectTab(AppTab.AUDIO_LAB) },
                            onOpenAudioInfo = viewModel::openAudioInfo,
                            onOpenLibrary = { viewModel.selectTab(AppTab.LIBRARY) },
                            onPlayTrack = viewModel::playTrackList,
                            onPlayTestSignal = viewModel::playTestSignal,
                            isScanning = isScanning,
                            scannedCount = scannedCount,
                            scanTotalCount = scanTotalCount,
                            bottomContentPadding = bottomListPadding
                        )
                        AppTab.LIBRARY -> LibraryScreen(
                            allTracks = allTracks,
                            tracks = filteredTracks,
                            favorites = favoriteTracks,
                            playlists = playlists,
                            searchQuery = searchQuery,
                            sortOrder = sortOrder,
                            isScanning = isScanning,
                            currentTrackId = playbackState.currentTrack?.id,
                            onSearchChange = viewModel::setSearchQuery,
                            onSortChange = viewModel::setSortOrder,
                            onScanStorage = requestScan,
                            onImportFolder = { folderPicker.launch(null) },
                            onImportFile = { filePicker.launch(arrayOf("audio/*", "*/*")) },
                            onPlayQueue = viewModel::playTrackList,
                            onEnqueueNext = viewModel.playback::enqueueNext,
                            onEnqueueLater = viewModel.playback::enqueueLater,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onUpdateMetadata = viewModel::updateTrackMetadata,
                            onDeleteTrack = viewModel::deleteTrack,
                            onCreatePlaylist = viewModel::createPlaylist,
                            onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                            onDeletePlaylist = viewModel::deletePlaylist,
                            observePlaylistTracks = viewModel::observePlaylistTracks,
                            gestureControlsEnabled = settings.gestureControlsEnabled,
                            bottomContentPadding = bottomListPadding
                        )
                        AppTab.AUDIO_LAB -> {
                            val labSpectrum by viewModel.spectrum.collectAsStateWithLifecycle()
                            val labWaveform by viewModel.waveform.collectAsStateWithLifecycle()
                            AudioLabScreen(
                                settings = settings,
                                playbackState = playbackState,
                                engineStatuses = engineStatuses,
                                testingEngineId = testingEngineId,
                                engineTestResults = engineTestResults,
                                spectrum = labSpectrum,
                                waveform = labWaveform,
                                outputDevices = outputDevices,
                                usbDevices = usbDevices,
                                nativeMixerRateHz = viewModel.getNativeMixerRate(),
                                nativeFramesPerBuffer = viewModel.getNativeBufferFrames(),
                                onSelectEngine = viewModel::setPreferredEngine,
                                onSelectDecoder = viewModel::setPreferredDecoder,
                                onSelectOutputDevice = viewModel::setPreferredOutputDevice,
                                onRequestUsbPermission = viewModel::requestUsbPermission,
                                onRefreshOutputs = viewModel::refreshHardwareOutputs,
                                onReprobeEngines = viewModel::reprobeEngines,
                                onRunEngineTest = viewModel::runEngineSelfTest,
                                onShareDiagnostics = viewModel::shareDiagnosticReport,
                                onPlayTestSignal = viewModel::playTestSignal,
                                spectrumViewMode = settings.spectrumViewMode,
                                onSpectrumViewModeChange = viewModel::setSpectrumViewMode,
                                suspendGlSurface = showNowPlaying,
                                gestureControlsEnabled = settings.gestureControlsEnabled,
                                bottomContentPadding = bottomListPadding
                            )
                        }
                        AppTab.DSP -> DspScreen(
                            settings = settings,
                            presets = dspPresets,
                            onUpdateDsp = viewModel::updateDsp,
                            onApplyPreset = viewModel::applyPreset,
                            onSavePreset = viewModel::saveCurrentAsPreset,
                            onDeletePreset = viewModel::deleteUserPreset,
                            onSetResampler = viewModel::setResamplerMethod,
                            onSetTargetSampleRate = viewModel::setTargetSampleRate,
                            onBindOutputProfile = viewModel::bindPresetToOutputRoute,
                            onToggleAutoSwitchProfile = viewModel::setAutoSwitchOutputProfile,
                            bottomContentPadding = bottomListPadding
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            logs = diagnosticLogs,
                            nativeMixerRateHz = viewModel.getNativeMixerRate(),
                            nativeFramesPerBuffer = viewModel.getNativeBufferFrames(),
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetDynamicColor = viewModel::setDynamicColor,
                            onSetAccentPalette = viewModel::setAccentPalette,
                            onSetBitPerfect = viewModel::setBitPerfectMode,
                            onSetAutoFallback = viewModel::setAutoFallback,
                            onSetGapless = viewModel::setGapless,
                            onSetGestureControls = viewModel::setGestureControls,
                            onSetDsdMode = viewModel::setDsdMode,
                            onSetBitDepth = viewModel::setBitDepthEncoding,
                            onSetDeveloperMode = viewModel::setDeveloperMode,
                            onShareDiagnostics = viewModel::shareDiagnosticReport,
                            onClearLogs = viewModel::clearLogs,
                            onScanStorage = requestScan,
                            bottomContentPadding = bottomListPadding
                        )
                    }
                    }

                    if (!showNowPlaying) {
                        val bg = MaterialTheme.colorScheme.background
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Short feathered transition so scrolled text clears cleanly before dock/nav bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (hasTrack) 18.dp else 14.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(bg.copy(alpha = 0f), bg)
                                        )
                                    )
                            )
                            // Solid opaque backing across mini-player, floating dock, and system nav zone
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg)
                                    .then(
                                        if (isExpanded) Modifier.navigationBarsPadding() else Modifier
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (hasTrack) {
                                    MiniPlayer(
                                        state = playbackState,
                                        onOpenNowPlaying = viewModel::openNowPlaying,
                                        onTogglePlayPause = viewModel.playback::togglePlayPause,
                                        onNext = viewModel.playback::skipNext,
                                        onPrevious = viewModel.playback::skipPrevious,
                                        gestureControlsEnabled = settings.gestureControlsEnabled,
                                        modifier = Modifier
                                            .padding(
                                                horizontal = dockHorizontalPad,
                                                vertical = if (isExpanded) 12.dp else 8.dp
                                            )
                                            .widthIn(max = 560.dp)
                                    )
                                }
                                if (!isExpanded) {
                                    FloatingPillNavigationDock(
                                        selectedTab = selectedTab,
                                        onSelectTab = viewModel::selectTab,
                                        horizontalPadding = dockHorizontalPad,
                                        gestureControlsEnabled = settings.gestureControlsEnabled
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Now Playing overlay (spectrum/waveform only collected when a live visualizer mode is active)
        AnimatedVisibility(
            visible = showNowPlaying && playbackState.currentTrack != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            val emptyArr = remember { FloatArray(0) }
            val activeSpectrum = if (settings.visualizerStyle != 0) {
                viewModel.spectrum.collectAsStateWithLifecycle().value
            } else emptyArr
            val activeWaveform = if (settings.visualizerStyle == 2 || settings.visualizerStyle == 3) {
                viewModel.waveform.collectAsStateWithLifecycle().value
            } else emptyArr
            val currentIsFavorite = remember(favoriteTracks, playbackState.currentTrack?.id) {
                val curId = playbackState.currentTrack?.id
                curId != null && favoriteTracks.any { it.id == curId }
            }
            NowPlayingScreen(
                state = playbackState,
                spectrum = activeSpectrum,
                waveform = activeWaveform,
                visualizerStyle = settings.visualizerStyle,
                bitPerfectMode = settings.bitPerfectMode,
                outputDevices = outputDevices,
                preferredOutputDeviceId = settings.preferredOutputDeviceId,
                onClose = viewModel::closeNowPlaying,
                onTogglePlayPause = viewModel.playback::togglePlayPause,
                onNext = viewModel.playback::skipNext,
                onPrevious = viewModel.playback::skipPrevious,
                onSeek = viewModel.playback::seekTo,
                onToggleShuffle = viewModel.playback::toggleShuffle,
                onCycleRepeat = viewModel.playback::cycleRepeatMode,
                onVolumeChange = viewModel.playback::setVolume,
                onToggleFavorite = { playbackState.currentTrack?.let(viewModel::toggleFavorite) },
                onOpenAudioInfo = viewModel::openAudioInfo,
                onOpenDsp = {
                    viewModel.closeNowPlaying()
                    viewModel.selectTab(AppTab.DSP)
                },
                onVisualizerStyleChange = viewModel::setVisualizerStyle,
                onSelectOutputDevice = viewModel::setPreferredOutputDevice,
                onPlayQueueIndex = { idx -> viewModel.playTrackList(playbackState.queue, idx) },
                onRemoveFromQueue = viewModel.playback::removeFromQueue,
                onSetSleepTimer = viewModel.playback::setSleepTimer,
                onRetryPlayback = viewModel.playback::retryLastTrack,
                onDismissError = viewModel.playback::clearError,
                spectrumViewMode = settings.spectrumViewMode,
                onSpectrumViewModeChange = viewModel::setSpectrumViewMode,
                gestureControlsEnabled = settings.gestureControlsEnabled,
                isFavorite = currentIsFavorite
            )
        }

        if (showAudioInfo) {
            AudioInfoSheet(
                state = playbackState,
                nativeMixerRateHz = viewModel.getNativeMixerRate(),
                onDismiss = viewModel::closeAudioInfo
            )
        }
    }
}

@Composable
private fun FloatingPillNavigationDock(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    gestureControlsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 54.dp.toPx() } }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = horizontalPadding, end = horizontalPadding, bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .then(
                    if (gestureControlsEnabled) {
                        Modifier.pointerInput(selectedTab, swipeThresholdPx) {
                            var totalX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalX = 0f },
                                onDragCancel = { totalX = 0f },
                                onDragEnd = {
                                    val entries = AppTab.entries
                                    val cur = entries.indexOf(selectedTab)
                                    when {
                                        totalX <= -swipeThresholdPx && cur < entries.lastIndex -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectTab(entries[cur + 1])
                                        }
                                        totalX >= swipeThresholdPx && cur > 0 -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectTab(entries[cur - 1])
                                        }
                                    }
                                    totalX = 0f
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    totalX += dragAmount
                                    if (kotlin.math.abs(totalX) > 10f) change.consume()
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                ),
            shape = RoundedCornerShape(34.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = selectedTab == tab
                    val indicatorColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        animationSpec = tween(durationMillis = 220),
                        label = "dock_nav_indicator_${tab.name}"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(durationMillis = 200),
                        label = "dock_nav_icon_${tab.name}"
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(durationMillis = 200),
                        label = "dock_nav_label_${tab.name}"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { onSelectTab(tab) }
                            .testTag("nav_${tab.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(50))
                                .background(indicatorColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = tabIcon(tab, selected),
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.sp
                            ),
                            color = labelColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    AppTab.LIBRARY -> if (selected) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic
    AppTab.AUDIO_LAB -> if (selected) Icons.Rounded.Science else Icons.Outlined.Science
    AppTab.DSP -> if (selected) Icons.Rounded.Equalizer else Icons.Outlined.Equalizer
    AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}
