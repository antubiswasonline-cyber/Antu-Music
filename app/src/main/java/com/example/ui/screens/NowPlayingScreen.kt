package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.PlaybackState
import com.example.core.model.RepeatMode
import com.example.ui.components.AlbumArtImage
import com.example.ui.components.AntuMusicWordmark
import com.example.ui.components.BitPerfectBadge
import com.example.ui.components.DbMeterBar
import com.example.ui.components.FormatBadge
import com.example.ui.components.InteractiveWaveformSeekbar
import com.example.ui.components.LiveRadialVisualizerCanvas
import com.example.ui.components.LiveWaveformCanvas
import com.example.ui.components.formatDuration
import com.example.ui.components.formatSampleRate
import com.example.ui.components.gl.OpenGlSpectrumAnalyzerPanel
import com.example.ui.components.gl.SpectrumViewMode
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlaybackState,
    spectrum: FloatArray,
    waveform: FloatArray,
    visualizerStyle: Int,
    bitPerfectMode: Boolean,
    outputDevices: List<OutputDeviceInfo>,
    preferredOutputDeviceId: Int,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenAudioInfo: () -> Unit,
    onOpenDsp: () -> Unit,
    onVisualizerStyleChange: (Int) -> Unit,
    onSelectOutputDevice: (Int) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onRetryPlayback: () -> Unit = {},
    onDismissError: () -> Unit = {},
    spectrumViewMode: Int = 0,
    onSpectrumViewModeChange: (Int) -> Unit = {},
    gestureControlsEnabled: Boolean = true,
    isFavorite: Boolean = state.currentTrack?.isFavorite ?: false
) {
    BackHandler(onBack = onClose)

    val track = state.currentTrack ?: return
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val skipThresholdPx = remember(density) { with(density) { 86.dp.toPx() } }
    val dismissThresholdPx = remember(density) { with(density) { 105.dp.toPx() } }

    var showQueueSheet by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var pendingSeekFraction by remember { mutableStateOf<Float?>(null) }

    var isVolumeDragging by remember { mutableStateOf(false) }
    var dragVolume by remember { mutableFloatStateOf(state.volume) }
    var pendingVolume by remember { mutableStateOf<Float?>(null) }

    // Reset pending holds when switching tracks
    LaunchedEffect(track.id) {
        isDragging = false
        pendingSeekFraction = null
    }
    // Hold committed seek target briefly until playback telemetry catches up (prevents snap-back)
    LaunchedEffect(pendingSeekFraction, state.positionMs, state.durationMs) {
        val target = pendingSeekFraction ?: return@LaunchedEffect
        val duration = state.durationMs
        if (duration > 0L) {
            val targetMs = (target * duration).toLong()
            if (abs(state.positionMs - targetMs) <= 1500L) {
                pendingSeekFraction = null
                return@LaunchedEffect
            }
        }
        delay(1200L)
        pendingSeekFraction = null
    }
    // Hold committed volume target briefly so external callbacks never fight the thumb
    LaunchedEffect(pendingVolume, state.volume) {
        val target = pendingVolume ?: return@LaunchedEffect
        if (abs(state.volume - target) <= 0.02f) {
            pendingVolume = null
            return@LaunchedEffect
        }
        delay(800L)
        pendingVolume = null
    }

    var stageDragX by remember { mutableFloatStateOf(0f) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }
    var isStageDragging by remember { mutableStateOf(false) }
    var tapFeedbackToken by remember { mutableIntStateOf(0) }
    var tapFeedbackIsPlaying by remember { mutableStateOf(false) }
    var showTapFeedback by remember { mutableStateOf(false) }

    var favToastToken by remember { mutableIntStateOf(0) }
    var favToastAdded by remember { mutableStateOf(isFavorite) }
    var showFavToast by remember { mutableStateOf(false) }
    var favBounce by remember { mutableStateOf(false) }

    LaunchedEffect(tapFeedbackToken) {
        if (tapFeedbackToken > 0) {
            showTapFeedback = true
            delay(560L)
            showTapFeedback = false
        }
    }
    LaunchedEffect(favToastToken) {
        if (favToastToken > 0) {
            favBounce = true
            showFavToast = true
            delay(180L)
            favBounce = false
            delay(1420L)
            showFavToast = false
        }
    }
    val favScale by animateFloatAsState(
        targetValue = if (favBounce) 1.28f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "np_fav_scale"
    )
    val favContainerColor by animateColorAsState(
        targetValue = if (isFavorite) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = tween(durationMillis = 200),
        label = "np_fav_bg"
    )
    val favContentColor by animateColorAsState(
        targetValue = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 200),
        label = "np_fav_tint"
    )

    val animStageX by animateFloatAsState(
        targetValue = if (isStageDragging) stageDragX else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "np_stage_drag_x"
    )
    val animDismissY by animateFloatAsState(
        targetValue = if (isStageDragging) dismissDragY else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "np_dismiss_drag_y"
    )

    val liveFraction = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val progressFraction = when {
        isDragging -> dragFraction
        pendingSeekFraction != null -> pendingSeekFraction!!
        else -> liveFraction
    }
    val displayedPositionMs = if (isDragging || pendingSeekFraction != null) {
        (progressFraction * state.durationMs).toLong()
    } else {
        state.positionMs
    }
    val displayedVolume = when {
        isVolumeDragging -> dragVolume
        pendingVolume != null -> pendingVolume!!
        else -> state.volume
    }

    // Calm morphing Play/Pause corner radius
    val playCorner by animateDpAsState(
        targetValue = if (state.isPlaying) 24.dp else 40.dp,
        animationSpec = spring(stiffness = 380f),
        label = "np_play_morph"
    )

    val cs = MaterialTheme.colorScheme
    val topAmbient = cs.primaryContainer.copy(alpha = 0.55f)
    val midAmbient = cs.tertiaryContainer.copy(alpha = 0.24f)
    val bgBase = cs.background

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = animDismissY
                val shrink = (animDismissY / (dismissThresholdPx * 9f)).coerceIn(0f, 0.06f)
                scaleX = 1f - shrink
                scaleY = 1f - shrink
            }
            .background(bgBase)
            .background(
                Brush.verticalGradient(
                    colors = listOf(topAmbient, midAmbient, Color.Transparent, Color.Transparent)
                )
            )
            // Block any unhandled taps, drags, or scrolls on empty areas from leaking through
            // to the underlying Home/Library/Settings screen without breaking child sliders/drags.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        event.changes.forEach { change ->
                            if (!change.isConsumed) change.consume()
                        }
                    }
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 22.dp, vertical = 8.dp)
    ) {
        val isWide = maxWidth >= 680.dp
        val isCompact = maxHeight < 710.dp && !isWide
        val isVeryCompact = maxHeight < 620.dp && !isWide
        val gapLg = if (isVeryCompact) 6.dp else if (isCompact) 9.dp else 12.dp
        val gapSm = if (isVeryCompact) 2.dp else if (isCompact) 4.dp else 7.dp
        val playSize = if (isVeryCompact) 64.dp else if (isCompact) 72.dp else 82.dp
        val skipIconSize = if (isCompact) 30.dp else 34.dp
        val maxStageWidth = if (isWide) 620.dp else maxWidth

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimalist Drag Indicator + Top Bar (swipe down to dismiss)
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
            )
            Spacer(Modifier.height(if (isCompact) 4.dp else 8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (gestureControlsEnabled) {
                            Modifier.pointerInput(dismissThresholdPx, onClose) {
                                var totalY = 0f
                                detectDragGestures(
                                    onDragStart = {
                                        totalY = 0f
                                        isStageDragging = true
                                    },
                                    onDragCancel = {
                                        isStageDragging = false
                                        dismissDragY = 0f
                                    },
                                    onDragEnd = {
                                        if (totalY >= dismissThresholdPx * 0.72f) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onClose()
                                        }
                                        isStageDragging = false
                                        dismissDragY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        totalY += dragAmount.y
                                        if (totalY > 0f) {
                                            change.consume()
                                            dismissDragY = totalY.coerceAtLeast(0f)
                                        }
                                    }
                                )
                            }
                        } else {
                            Modifier
                        }
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onClose,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = cs.surface.copy(alpha = 0.55f),
                        contentColor = cs.onSurface
                    ),
                    modifier = Modifier.testTag("np_close_btn")
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Close Now Playing",
                        modifier = Modifier.size(if (isCompact) 24.dp else 28.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AntuMusicWordmark(
                        style = (if (isCompact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                            .copy(
                                fontWeight = FontWeight.Black,
                                fontSize = if (isCompact) 22.sp else 26.sp,
                                letterSpacing = (-0.6).sp
                            ),
                        contentAlignment = Alignment.Center
                    )
                    Text(
                        text = "${state.telemetry.activeEngine.shortName} · ${state.telemetry.activeDecoder.shortName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenAudioInfo,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = cs.surface.copy(alpha = 0.55f),
                        contentColor = cs.onSurface
                    ),
                    modifier = Modifier.testTag("np_info_btn")
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = "Audio signal info",
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Spacer(Modifier.height(gapSm))

            // Immersive Full-Viewport Artwork / Visualizer Stage with Gestures
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(
                        if (gestureControlsEnabled) {
                            Modifier
                                .pointerInput(state.isPlaying, onTogglePlayPause, onOpenAudioInfo) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            tapFeedbackIsPlaying = !state.isPlaying
                                            tapFeedbackToken++
                                            onTogglePlayPause()
                                        },
                                        onLongPress = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onOpenAudioInfo()
                                        }
                                    )
                                }
                                .pointerInput(skipThresholdPx, dismissThresholdPx, onNext, onPrevious, onClose) {
                                    var totalX = 0f
                                    var totalY = 0f
                                    var lockedHorizontal: Boolean? = null
                                    detectDragGestures(
                                        onDragStart = {
                                            totalX = 0f
                                            totalY = 0f
                                            lockedHorizontal = null
                                            isStageDragging = true
                                        },
                                        onDragCancel = {
                                            isStageDragging = false
                                            stageDragX = 0f
                                            dismissDragY = 0f
                                        },
                                        onDragEnd = {
                                            if (lockedHorizontal == true) {
                                                when {
                                                    totalX <= -skipThresholdPx -> {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onNext()
                                                    }
                                                    totalX >= skipThresholdPx -> {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onPrevious()
                                                    }
                                                }
                                            } else if (lockedHorizontal == false && totalY >= dismissThresholdPx) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onClose()
                                            }
                                            isStageDragging = false
                                            stageDragX = 0f
                                            dismissDragY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            totalX += dragAmount.x
                                            totalY += dragAmount.y
                                            if (lockedHorizontal == null && (abs(totalX) > 14f || abs(totalY) > 14f)) {
                                                lockedHorizontal = abs(totalX) >= abs(totalY)
                                            }
                                            if (lockedHorizontal == true) {
                                                change.consume()
                                                stageDragX = totalX.coerceIn(-skipThresholdPx * 1.55f, skipThresholdPx * 1.55f)
                                            } else if (lockedHorizontal == false && totalY > 0f) {
                                                change.consume()
                                                dismissDragY = totalY.coerceAtLeast(0f)
                                            }
                                        }
                                    )
                                }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                val stageSide = minOf(maxWidth, maxHeight, maxStageWidth).coerceAtLeast(120.dp)

                AnimatedContent(
                    targetState = visualizerStyle,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "np_visualizer_stage",
                    modifier = Modifier.graphicsLayer {
                        translationX = animStageX * 0.55f
                        rotationZ = (animStageX / skipThresholdPx).coerceIn(-1.2f, 1.2f) * 3.0f
                    }
                ) { mode ->
                    val activeEngine = state.telemetry.activeEngine
                    val nonPcmEngineLabel = if (state.isPlaying &&
                        (activeEngine == com.example.core.model.AudioEngineId.PLATFORM_MEDIA ||
                            activeEngine == com.example.core.model.AudioEngineId.LIBVLC_BACKEND)
                    ) {
                        activeEngine.shortName
                    } else null
                    when (mode) {
                        0 -> {
                            Surface(
                                shape = RoundedCornerShape(if (isCompact) 26.dp else 32.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shadowElevation = 18.dp
                            ) {
                                AlbumArtImage(
                                    artworkPath = track.artworkPath,
                                    contentDescription = track.title,
                                    size = stageSide,
                                    cornerRadius = if (isCompact) 26.dp else 32.dp
                                )
                            }
                        }
                        1 -> {
                            OpenGlSpectrumAnalyzerPanel(
                                spectrum = spectrum,
                                mode = SpectrumViewMode.fromId(spectrumViewMode),
                                onModeChange = { onSpectrumViewModeChange(it.id) },
                                peakLeftDb = state.telemetry.peakLeftDb,
                                peakRightDb = state.telemetry.peakRightDb,
                                rmsLeftDb = state.telemetry.rmsLeftDb,
                                rmsRightDb = state.telemetry.rmsRightDb,
                                sampleRateHz = state.telemetry.sourceSampleRateHz,
                                compact = isCompact,
                                nonPcmEngineLabel = nonPcmEngineLabel,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .widthIn(max = 560.dp)
                            )
                        }
                        2 -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .widthIn(max = 560.dp),
                                shape = RoundedCornerShape(30.dp),
                                color = cs.surfaceContainerLow,
                                tonalElevation = 2.dp
                            ) {
                                Column(modifier = Modifier.padding(if (isCompact) 14.dp else 18.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "PCM OSCILLOSCOPE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                        Text(
                                            "${state.telemetry.bufferFrames}f · ${state.telemetry.latencyEstimateMs} ms",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.primary
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        LiveWaveformCanvas(samples = waveform, modifier = Modifier.fillMaxSize())
                                        if (nonPcmEngineLabel != null) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = cs.surfaceContainerHighest.copy(alpha = 0.92f)
                                            ) {
                                                Text(
                                                    text = "No PCM tap on $nonPcmEngineLabel · switch engine for live scope",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .widthIn(max = 560.dp),
                                shape = RoundedCornerShape(30.dp),
                                color = cs.surfaceContainerLow,
                                tonalElevation = 2.dp
                            ) {
                                Column(modifier = Modifier.padding(if (isCompact) 14.dp else 18.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "RADIAL 360° STUDIO",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            formatSampleRate(state.telemetry.sourceSampleRateHz),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        LiveRadialVisualizerCanvas(
                                            spectrum = spectrum,
                                            waveform = waveform,
                                            isPlaying = state.isPlaying,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (nonPcmEngineLabel != null) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = cs.surfaceContainerHighest.copy(alpha = 0.92f)
                                            ) {
                                                Text(
                                                    text = "No PCM tap on $nonPcmEngineLabel · switch engine for live FFT",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating skip gesture hint pill while dragging horizontally
                if (gestureControlsEnabled && abs(animStageX) > skipThresholdPx * 0.35f) {
                    val isSkipNext = animStageX < 0f
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        shadowElevation = 8.dp,
                        modifier = Modifier.align(if (isSkipNext) Alignment.CenterEnd else Alignment.CenterStart)
                    ) {
                        Icon(
                            imageVector = if (isSkipNext) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious,
                            contentDescription = if (isSkipNext) "Next track" else "Previous track",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(28.dp)
                        )
                    }
                }

                // Double-tap Play/Pause visual feedback pulse
                androidx.compose.animation.AnimatedVisibility(
                    visible = showTapFeedback,
                    enter = fadeIn() + scaleIn(initialScale = 0.65f),
                    exit = fadeOut() + scaleOut(targetScale = 1.15f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
                        shadowElevation = 8.dp
                    ) {
                        Icon(
                            imageVector = if (tapFeedbackIsPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (tapFeedbackIsPlaying) "Play" else "Pause",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .padding(18.dp)
                                .size(38.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(gapLg))

            // Clean Editorial Track Title + Artist + Favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = track.title,
                        style = (if (isCompact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
                            .copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · ${track.album}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!track.isTestSignal) {
                    FilledTonalIconButton(
                        onClick = {
                            val nextFav = !isFavorite
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            favToastAdded = nextFav
                            favToastToken++
                            onToggleFavorite()
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = favContainerColor,
                            contentColor = favContentColor
                        ),
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = favScale
                                scaleY = favScale
                            }
                            .testTag("np_favorite_btn")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(gapSm))

            // Ultra-Clean Inline Audio Format Chips + Hairline Stereo L/R Meters (tap for AudioInfoSheet)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenAudioInfo)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FormatBadge(
                            track.qualityBadge,
                            accent = if (track.isDsd) SignalCyan else if (track.isLossless) SignalEmerald else cs.onSurface
                        )
                        if (state.telemetry.sourceSampleRateHz > 0) {
                            Text(
                                text = if (state.telemetry.resamplerActive && state.telemetry.outputSampleRateHz > 0 && state.telemetry.outputSampleRateHz != state.telemetry.sourceSampleRateHz) {
                                    "${formatSampleRate(state.telemetry.sourceSampleRateHz)}→${formatSampleRate(state.telemetry.outputSampleRateHz)}"
                                } else {
                                    state.telemetry.outputBitDepthLabel
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    BitPerfectBadge(state.telemetry.bitPerfectReport.status)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DbMeterBar("L", state.telemetry.peakLeftDb, state.telemetry.rmsLeftDb, modifier = Modifier.weight(1f))
                    DbMeterBar("R", state.telemetry.peakRightDb, state.telemetry.rmsRightDb, modifier = Modifier.weight(1f))
                }
            }

            // Inline error & recovery banner when playback fails (corrupt file, focus loss, disconnected DAC)
            state.lastError?.let { errMsg ->
                Spacer(Modifier.height(gapSm))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("np_error_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Playback error",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRetryPlayback,
                            modifier = Modifier.testTag("np_retry_btn")
                        ) {
                            Text("Retry", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        IconButton(
                            onClick = onDismissError,
                            modifier = Modifier.testTag("np_dismiss_error_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(gapLg))

            // Visualizer Mode Switcher (Art | FFT | Wave | Radial) with swipe cycling
            Surface(
                modifier = Modifier.then(
                    if (gestureControlsEnabled) {
                        Modifier.pointerInput(visualizerStyle, skipThresholdPx) {
                            var totalX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalX = 0f },
                                onDragCancel = { totalX = 0f },
                                onDragEnd = {
                                    val threshold = skipThresholdPx * 0.5f
                                    when {
                                        totalX <= -threshold && visualizerStyle < 3 -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onVisualizerStyleChange(visualizerStyle + 1)
                                        }
                                        totalX >= threshold && visualizerStyle > 0 -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onVisualizerStyleChange(visualizerStyle - 1)
                                        }
                                    }
                                    totalX = 0f
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    totalX += dragAmount
                                    if (abs(totalX) > 10f) change.consume()
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                ),
                shape = RoundedCornerShape(50),
                color = cs.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(0 to "Art", 1 to "FFT", 2 to "Wave", 3 to "Radial").forEach { (idx, label) ->
                        val selected = visualizerStyle == idx
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) cs.primaryContainer else Color.Transparent)
                                .clickable { onVisualizerStyleChange(idx) }
                                .padding(horizontal = 14.dp)
                                .testTag("np_viz_mode_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(gapSm))

            var showRemainingTime by remember { mutableStateOf(false) }

            // Interactive High-Resolution Audio Waveform Scrubber (real peaks + tap-to-seek + preview bubble)
            InteractiveWaveformSeekbar(
                progress = progressFraction,
                durationMs = state.durationMs,
                trackId = track.id,
                trackUri = track.uriString,
                isTestSignal = track.isTestSignal,
                isPlaying = state.isPlaying,
                isDragging = isDragging,
                onSeekPreview = { frac ->
                    isDragging = true
                    pendingSeekFraction = null
                    dragFraction = frac
                },
                onSeekCommit = { frac ->
                    val clamped = frac.coerceIn(0f, 1f)
                    pendingSeekFraction = clamped
                    dragFraction = clamped
                    isDragging = false
                    if (state.durationMs > 0L) {
                        onSeek((clamped * state.durationMs).toLong())
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    formatDuration(displayedPositionMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = com.example.ui.theme.JetBrainsMonoFont,
                        fontWeight = if (isDragging) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isDragging) cs.primary else cs.onSurfaceVariant
                )
                val remainingMs = (state.durationMs - displayedPositionMs).coerceAtLeast(0L)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(28.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { showRemainingTime = !showRemainingTime }
                        .padding(horizontal = 6.dp)
                        .semantics {
                            contentDescription = if (showRemainingTime) {
                                "Remaining time. Double tap to show total duration."
                            } else {
                                "Total duration. Double tap to show remaining time."
                            }
                        }
                        .testTag("np_duration_toggle"),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = if (showRemainingTime && state.durationMs > 0L) {
                            "-${formatDuration(remainingMs)}"
                        } else {
                            formatDuration(state.durationMs)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = com.example.ui.theme.JetBrainsMonoFont
                        ),
                        color = cs.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(gapSm))

            // Classic Transport Controls Row with Round/Squircle Play/Pause
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier.testTag("np_shuffle_btn")
                ) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffleEnabled) cs.primary else cs.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onPrevious,
                    modifier = Modifier
                        .size(if (isCompact) 48.dp else 54.dp)
                        .testTag("np_prev_btn")
                ) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = cs.onBackground,
                        modifier = Modifier.size(skipIconSize)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(playSize)
                        .clip(RoundedCornerShape(playCorner))
                        .background(cs.primary)
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("np_play_pause_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isPreparing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(if (isCompact) 26.dp else 30.dp),
                            strokeWidth = 3.dp,
                            color = cs.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = cs.onPrimary,
                            modifier = Modifier.size(if (isCompact) 34.dp else 40.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onNext,
                    modifier = Modifier
                        .size(if (isCompact) 48.dp else 54.dp)
                        .testTag("np_next_btn")
                ) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = cs.onBackground,
                        modifier = Modifier.size(skipIconSize)
                    )
                }
                IconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier.testTag("np_repeat_btn")
                ) {
                    Icon(
                        imageVector = if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat mode",
                        tint = if (state.repeatMode != RepeatMode.OFF) cs.primary else cs.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(gapSm))

            // Bottom Utility Row: Volume Slider + Queue Button Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isVeryCompact) {
                    Icon(
                        Icons.Rounded.VolumeUp,
                        contentDescription = "Software volume",
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    SmoothVolumeSlider(
                        value = displayedVolume.coerceIn(0f, 1f),
                        enabled = !bitPerfectMode,
                        isDragging = isVolumeDragging,
                        onVolumePreview = { v ->
                            val clamped = v.coerceIn(0f, 1f)
                            isVolumeDragging = true
                            pendingVolume = null
                            dragVolume = clamped
                            onVolumeChange(clamped)
                        },
                        onVolumeCommit = { v ->
                            val finalVol = v.coerceIn(0f, 1f)
                            pendingVolume = finalVol
                            dragVolume = finalVol
                            isVolumeDragging = false
                            onVolumeChange(finalVol)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("np_volume_slider")
                    )
                    Text(
                        text = if (bitPerfectMode) "UNITY" else "${(displayedVolume * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (bitPerfectMode) SignalEmerald else if (isVolumeDragging) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = 42.dp)
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (gestureControlsEnabled) {
                                Modifier.pointerInput(dismissThresholdPx) {
                                    var totalY = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = { totalY = 0f },
                                        onDragCancel = { totalY = 0f },
                                        onDragEnd = {
                                            if (totalY <= -dismissThresholdPx * 0.36f) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                showQueueSheet = true
                                            }
                                            totalY = 0f
                                        },
                                        onVerticalDrag = { _, dragAmount ->
                                            totalY += dragAmount
                                        }
                                    )
                                }
                            } else {
                                Modifier
                            }
                        )
                        .clickable { showQueueSheet = true }
                        .testTag("np_queue_btn"),
                    shape = RoundedCornerShape(50),
                    color = cs.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.queue.isNotEmpty() && state.currentIndex >= 0) {
                                "Queue (${state.currentIndex + 1}/${state.queue.size})"
                            } else {
                                "Queue"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Crisp floating favorite confirmation pill visible over full-screen Now Playing
        AnimatedVisibility(
            visible = showFavToast,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.9f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (favToastAdded) cs.primaryContainer else cs.surfaceContainerHighest,
                shadowElevation = 8.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (favToastAdded) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (favToastAdded) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = null,
                        tint = if (favToastAdded) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (favToastAdded) "Added to Favorites" else "Removed from Favorites",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (favToastAdded) cs.onPrimaryContainer else cs.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }

    if (showQueueSheet) {
        val queueListState = rememberLazyListState()
        LaunchedEffect(showQueueSheet, state.currentIndex, state.queue.size) {
            if (state.currentIndex in state.queue.indices) {
                val targetIndex = (state.currentIndex - 1).coerceAtLeast(0)
                queueListState.scrollToItem(targetIndex)
            }
        }
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Queue (${state.queue.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (state.queue.isNotEmpty() && state.currentIndex in state.queue.indices) {
                        FormatBadge(
                            text = "${state.currentIndex + 1} / ${state.queue.size}",
                            accent = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier.height(360.dp)
                ) {
                    itemsIndexed(state.queue) { idx, item ->
                        val active = idx == state.currentIndex
                        val removeThresholdPx = remember(density) { with(density) { 78.dp.toPx() } }
                        var qDragX by remember(idx, item.id) { mutableFloatStateOf(0f) }
                        var qDragging by remember(idx, item.id) { mutableStateOf(false) }
                        val qOffsetX by animateFloatAsState(
                            targetValue = if (qDragging) qDragX else 0f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                            label = "queue_swipe_x"
                        )
                        val qFrac = (abs(qOffsetX) / removeThresholdPx).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (gestureControlsEnabled && !active) {
                                        Modifier.pointerInput(idx, item.id, removeThresholdPx) {
                                            var totalX = 0f
                                            var hapticFired = false
                                            detectHorizontalDragGestures(
                                                onDragStart = {
                                                    totalX = 0f
                                                    hapticFired = false
                                                    qDragging = true
                                                },
                                                onDragCancel = {
                                                    qDragging = false
                                                    qDragX = 0f
                                                },
                                                onDragEnd = {
                                                    if (abs(totalX) >= removeThresholdPx) {
                                                        onRemoveFromQueue(idx)
                                                    }
                                                    qDragging = false
                                                    qDragX = 0f
                                                },
                                                onHorizontalDrag = { change, dragAmount ->
                                                    totalX = (totalX + dragAmount).coerceIn(-removeThresholdPx * 1.35f, removeThresholdPx * 1.35f)
                                                    if (!hapticFired && abs(totalX) >= removeThresholdPx) {
                                                        hapticFired = true
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (hapticFired && abs(totalX) < removeThresholdPx * 0.85f) {
                                                        hapticFired = false
                                                    }
                                                    change.consume()
                                                    qDragX = totalX
                                                }
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            if (!active && abs(qOffsetX) > 2f) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f + 0.55f * qFrac))
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (qOffsetX > 0f) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    Text(
                                        text = "Remove",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { translationX = qOffsetX }
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                        else MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                    .clickable { onPlayQueueIndex(idx); showQueueSheet = false }
                                    .padding(horizontal = 6.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(30.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            item.title,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (active) {
                                            FormatBadge(
                                                text = "NOW",
                                                accent = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Text(
                                        "${item.artist} · ${item.formatShort}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!active) {
                                    IconButton(onClick = { onRemoveFromQueue(idx) }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove from queue",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < state.queue.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 36.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Direct-drag volume slider with zero touch-slop lag and 48dp touch height.
 * Consumes down/move/up in a single gesture scope so parent swipes never interrupt scrubbing.
 */
@Composable
private fun SmoothVolumeSlider(
    value: Float,
    enabled: Boolean,
    isDragging: Boolean,
    onVolumePreview: (Float) -> Unit,
    onVolumeCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val clamped = value.coerceIn(0f, 1f)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnPreview by rememberUpdatedState(onVolumePreview)
    val currentOnCommit by rememberUpdatedState(onVolumeCommit)
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 9.dp else 7.dp,
        animationSpec = spring(stiffness = 500f),
        label = "vol_thumb_r"
    )
    val activeColor = if (enabled) cs.primary else cs.onSurface.copy(alpha = 0.32f)
    val inactiveColor = cs.surfaceContainerHighest.copy(alpha = if (enabled) 1f else 0.45f)
    val thumbColor = if (enabled) cs.primary else cs.onSurface.copy(alpha = 0.4f)

    Canvas(
        modifier = modifier
            .height(48.dp)
            .semantics {
                contentDescription = "Software volume slider"
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    down.consume()
                    val padPx = 9.dp.toPx()
                    val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                    fun fractionFor(x: Float) = ((x - padPx) / usableW).coerceIn(0f, 1f)
                    var latest = fractionFor(down.position.x)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnPreview(latest)

                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            change.consume()
                            currentOnCommit(latest)
                            break
                        }
                        change.consume()
                        latest = fractionFor(change.position.x)
                        currentOnPreview(latest)
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val padPx = 9.dp.toPx()
        val trackH = if (isDragging) 6.dp.toPx() else 4.dp.toPx()
        val centerY = h / 2f
        val usableW = (w - padPx * 2f).coerceAtLeast(1f)
        val thumbX = padPx + clamped * usableW

        // Inactive track
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(padPx, centerY - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
        )
        // Active track
        val fillW = (thumbX - padPx).coerceAtLeast(0f)
        if (fillW > 0f) {
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(padPx, centerY - trackH / 2f),
                size = Size(fillW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
        }
        // Subtle halo while dragging
        if (isDragging && enabled) {
            drawCircle(
                color = cs.primary.copy(alpha = 0.22f),
                radius = 16.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
        // Thumb circle
        drawCircle(
            color = thumbColor,
            radius = thumbRadiusDp.toPx(),
            center = Offset(thumbX, centerY)
        )
    }
}

