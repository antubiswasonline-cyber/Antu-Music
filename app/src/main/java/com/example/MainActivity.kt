package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ActivityInfo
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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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

    @SuppressLint("SourceLockedOrientationActivity")
    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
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

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.importFolderUri(it) }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importFileUri(it, playImmediately = true) }
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.scanDeviceMediaStore()
        else folderPicker.launch(null)
    }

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

    BackHandler(enabled = !showNowPlaying && !showAudioInfo && selectedTab != AppTab.HOME) {
        viewModel.selectTab(AppTab.HOME)
    }

    val hasTrack = playbackState.currentTrack != null
    val navBarInsets = WindowInsets.navigationBars.asPaddingValues()
    val mandatoryInsets = WindowInsets.mandatorySystemGestures.asPaddingValues()
    val systemBottomDp = maxOf(
        navBarInsets.calculateBottomPadding(),
        mandatoryInsets.calculateBottomPadding()
    )
    val navHeight = 68.dp
    val miniPlayerHeight = if (hasTrack) 78.dp else 0.dp
    val bottomListPadding = navHeight + miniPlayerHeight + systemBottomDp + 24.dp
    val snackbarBottomPadding = navHeight + miniPlayerHeight + systemBottomDp + 14.dp

    Box(modifier = Modifier.fillMaxSize()) {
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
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
                            isGridView = settings.libraryGridView,
                            onToggleGridView = { viewModel.setLibraryGridView(!settings.libraryGridView) },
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

                // Studio Bottom Chrome: Floating MiniPlayer + Clean Frosted Navigation Bar
                if (!showNowPlaying) {
                    val cs = MaterialTheme.colorScheme
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(cs.background.copy(alpha = 0f), cs.background.copy(alpha = 0.94f))
                                    )
                                )
                        )
                        if (hasTrack) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(cs.background.copy(alpha = 0.94f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                MiniPlayer(
                                    state = playbackState,
                                    onOpenNowPlaying = viewModel::openNowPlaying,
                                    onTogglePlayPause = viewModel.playback::togglePlayPause,
                                    onNext = viewModel.playback::skipNext,
                                    onPrevious = viewModel.playback::skipPrevious,
                                    gestureControlsEnabled = settings.gestureControlsEnabled
                                )
                            }
                        }
                        StudioBottomNavBar(
                            selectedTab = selectedTab,
                            onSelectTab = viewModel::selectTab,
                            gestureControlsEnabled = settings.gestureControlsEnabled
                        )
                    }
                }
            }
        }

        // Full-Screen Now Playing overlay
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

/**
 * Standard-setting full-width Studio Bottom Navigation Bar:
 * - Translucent surfaceContainerLow with crisp 0.75.dp top hairline border
 * - Smooth spring-animated active pill indicator across 5 balanced tabs
 */
@Composable
private fun StudioBottomNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    gestureControlsEnabled: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 54.dp.toPx() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cs.surfaceContainerLow.copy(alpha = 0.97f))
            .navigationBarsPadding()
            .then(
                if (gestureControlsEnabled) {
                    Modifier.pointerInput(selectedTab, swipeThresholdPx) {
                        var totalX = 0f
                        val allTabs = AppTab.entries
                        detectHorizontalDragGestures(
                            onDragStart = { totalX = 0f },
                            onDragCancel = { totalX = 0f },
                            onDragEnd = {
                                val cur = allTabs.indexOf(selectedTab)
                                when {
                                    totalX <= -swipeThresholdPx && cur < allTabs.lastIndex -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectTab(allTabs[cur + 1])
                                    }
                                    totalX >= swipeThresholdPx && cur > 0 -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectTab(allTabs[cur - 1])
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
                } else Modifier
            )
    ) {
        HorizontalDivider(
            thickness = 0.75.dp,
            color = cs.outlineVariant.copy(alpha = 0.55f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            AppTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                val pillWidth by animateDpAsState(
                    targetValue = if (selected) 56.dp else 0.dp,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
                    label = "nav_pill_w_${tab.name}"
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) cs.primaryContainer else Color.Transparent,
                    animationSpec = tween(180),
                    label = "nav_pill_bg_${tab.name}"
                )
                val tint by animateColorAsState(
                    targetValue = if (selected) cs.primary else cs.onSurfaceVariant,
                    animationSpec = tween(160),
                    label = "nav_tint_${tab.name}"
                )
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        )
                        .testTag("nav_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(30.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(pillWidth)
                                .height(30.dp)
                                .clip(RoundedCornerShape(50))
                                .background(pillBg)
                        )
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = tab.label,
                            tint = if (selected) cs.onPrimaryContainer else tint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = 0.2.sp
                        ),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean): ImageVector = when (tab) {
    AppTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    AppTab.LIBRARY -> if (selected) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic
    AppTab.AUDIO_LAB -> if (selected) Icons.Rounded.Science else Icons.Outlined.Science
    AppTab.DSP -> if (selected) Icons.Rounded.Equalizer else Icons.Outlined.Equalizer
    AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}
