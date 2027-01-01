package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AudioEngineId
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.PlaybackState
import com.example.core.model.RepeatMode
import com.example.ui.components.AlbumArtImage
import com.example.ui.components.AnimatedAntuText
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
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Obsidian Studio flagship portrait Now Playing stage while keeping ALL visualizer
 * rendering and shader components (OpenGlSpectrumAnalyzerPanel, LiveWaveformCanvas,
 * LiveRadialVisualizerCanvas, InteractiveWaveformSeekbar, DbMeterBar) strictly unchanged.
 */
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
    var showRemainingTime by remember { mutableStateOf(false) }

    var isVolumeDragging by remember { mutableStateOf(false) }
    var dragVolume by remember { mutableFloatStateOf(state.volume) }
    var pendingVolume by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(track.id) {
        isDragging = false
        pendingSeekFraction = null
    }
    LaunchedEffect(pendingSeekFraction, state.positionMs, state.durationMs) {
        val target = pendingSeekFraction ?: return@LaunchedEffect
        if (state.durationMs > 0L) {
            val targetMs = (target * state.durationMs).toLong()
            if (abs(state.positionMs - targetMs) <= 1500L) {
                pendingSeekFraction = null
                return@LaunchedEffect
            }
        }
        delay(1200L)
        pendingSeekFraction = null
    }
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
    var isDismissDragging by remember { mutableStateOf(false) }
    val currentOnClose by rememberUpdatedState(onClose)
    val currentGesturesEnabled by rememberUpdatedState(gestureControlsEnabled)
    val topDismissZonePx = remember(density) { with(density) { 96.dp.toPx() } }
    var tapFeedbackToken by remember { mutableIntStateOf(0) }
    var tapFeedbackIsPlaying by remember { mutableStateOf(false) }
    var showTapFeedback by remember { mutableStateOf(false) }
    var seekBurstToken by remember { mutableIntStateOf(0) }
    var seekBurstDeltaSec by remember { mutableIntStateOf(0) }
    var showSeekBurst by remember { mutableStateOf(false) }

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
    LaunchedEffect(seekBurstToken) {
        if (seekBurstToken > 0) {
            showSeekBurst = true
            delay(650L)
            showSeekBurst = false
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
        targetValue = if (favBounce) 1.24f else 1f,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = 500f),
        label = "np_fav_scale"
    )
    val favColor by animateColorAsState(
        targetValue = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "np_fav_fg"
    )

    val animStageX by animateFloatAsState(
        targetValue = if (isStageDragging) stageDragX else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "np_stage_drag_x"
    )
    val animDismissY by animateFloatAsState(
        targetValue = if (isDismissDragging) dismissDragY else 0f,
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
    } else state.positionMs

    val displayedVolume = when {
        isVolumeDragging -> dragVolume
        pendingVolume != null -> pendingVolume!!
        else -> state.volume
    }

    val playBtnSize = 70.dp
    val playCorner by animateDpAsState(
        targetValue = if (state.isPlaying) 22.dp else 35.dp,
        animationSpec = spring(stiffness = 380f),
        label = "np_play_morph"
    )

    val cs = MaterialTheme.colorScheme
    val hairline = cs.outlineVariant.copy(alpha = 0.55f)

    // Smooth pulsating glow driven by playback state + subtle live peak-dB reactivity
    val glowActiveAlpha by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "np_glow_active"
    )
    val rawPeakDb = maxOf(state.telemetry.peakLeftDb, state.telemetry.peakRightDb)
    val peakEnergyTarget = if (state.isPlaying && rawPeakDb.isFinite()) {
        ((rawPeakDb + 54f) / 54f).coerceIn(0f, 1f)
    } else 0f
    val smoothEnergy by animateFloatAsState(
        targetValue = peakEnergyTarget,
        animationSpec = tween(durationMillis = 160),
        label = "np_glow_energy"
    )
    val glowPulse = if (state.isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "np_monitor_glow")
        val phase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = AnimRepeatMode.Reverse
            ),
            label = "np_monitor_glow_phase"
        )
        phase
    } else 0f
    val effectiveGlow = glowActiveAlpha * (0.55f + 0.30f * glowPulse + 0.25f * smoothEnergy).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = animDismissY
                val shrink = (animDismissY / (dismissThresholdPx * 9f)).coerceIn(0f, 0.05f)
                scaleX = 1f - shrink
                scaleY = 1f - shrink
            }
            .background(cs.background)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        cs.primary.copy(alpha = 0.14f),
                        cs.secondaryContainer.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = 980f
                )
            )
            .pointerInput(dismissThresholdPx, topDismissZonePx) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val startedInTopZone = down.position.y <= topDismissZonePx
                    if (!currentGesturesEnabled && !startedInTopZone) return@awaitEachGesture

                    val pointerId = down.id
                    val startX = down.position.x
                    val startY = down.position.y
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var lockedVerticalDown = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (!change.pressed) {
                                if (lockedVerticalDown) {
                                    change.consume()
                                    val velocityY = velocityTracker.calculateVelocity().y
                                    val shouldDismiss =
                                        dismissDragY >= dismissThresholdPx * 0.62f ||
                                            (dismissDragY >= dismissThresholdPx * 0.25f && velocityY >= 520f)
                                    if (shouldDismiss) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnClose()
                                    }
                                }
                                break
                            }

                            val dx = change.position.x - startX
                            val dy = change.position.y - startY

                            if (!lockedVerticalDown) {
                                // Yield immediately to horizontal scrubbers, sliders, or stage skip swipes
                                if (abs(dx) > touchSlop && abs(dx) >= abs(dy)) {
                                    break
                                }
                                // Yield to upward swipe (e.g. stage swipe-up to open queue)
                                if (dy < -touchSlop && abs(dy) > abs(dx) * 1.35f) {
                                    break
                                }
                                if (dy > touchSlop && dy > abs(dx) * 1.35f) {
                                    lockedVerticalDown = true
                                    isDismissDragging = true
                                    dismissDragY = dy.coerceAtLeast(0f)
                                    change.consume()
                                }
                            } else {
                                change.consume()
                                dismissDragY = dy.coerceAtLeast(0f)
                            }
                        }
                    } finally {
                        isDismissDragging = false
                        dismissDragY = 0f
                    }
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        event.changes.forEach { if (!it.isConsumed) it.consume() }
                    }
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        val isCompact = maxHeight < 720.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 7.dp else 10.dp)
        ) {
            // 1. Studio Console Top Bar: Pill handle + Minimize (LEFT) · Animated Antu/অন্তু + Format Chip (CENTER) · Queue (RIGHT)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(cs.outlineVariant.copy(alpha = 0.7f))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, hairline)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("np_close_btn")
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Minimize Now Playing",
                                tint = cs.onSurface,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        AnimatedBilingualAntuLabel()
                        Surface(
                            shape = CircleShape,
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, cs.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onOpenAudioInfo)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (state.isPlaying) cs.primary else cs.onSurfaceVariant)
                                )
                                Text(
                                    text = "${track.formatShort.uppercase()} · ${formatSampleRate(state.telemetry.outputSampleRateHz).replace(" Hz", "")} · ${state.telemetry.activeEngine.shortName}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 9.5.sp
                                    ),
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, hairline)
                    ) {
                        IconButton(
                            onClick = { showQueueSheet = true },
                            modifier = Modifier.testTag("np_queue_btn")
                        ) {
                            Icon(
                                Icons.Rounded.QueueMusic,
                                contentDescription = "Open Queue",
                                tint = cs.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }

            // 2. Hero Stage (ALL 4 VISUALIZATIONS 100% UNCHANGED!) with Smooth Pulsating Glow & Pro Gesture Zones
            val stageGlowPrimary = cs.primary
            val stageGlowSecondary = cs.secondary
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .drawBehind {
                        if (effectiveGlow > 0.01f) {
                            val center = Offset(size.width * 0.5f, size.height * 0.5f)
                            val baseRadius = (minOf(size.width, size.height) * 0.58f).coerceAtLeast(1f)
                            val outerRadius = baseRadius * (1.02f + 0.16f * glowPulse + 0.08f * smoothEnergy)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        stageGlowPrimary.copy(alpha = 0.34f * effectiveGlow),
                                        stageGlowSecondary.copy(alpha = 0.14f * effectiveGlow),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = outerRadius
                                ),
                                radius = outerRadius,
                                center = center
                            )
                            val innerRadius = baseRadius * (0.68f + 0.12f * glowPulse)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        stageGlowPrimary.copy(alpha = 0.20f * effectiveGlow),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = innerRadius
                                ),
                                radius = innerRadius,
                                center = center
                            )
                        }
                    }
                    .then(
                        if (gestureControlsEnabled) {
                            Modifier
                                .pointerInput(state.isPlaying, state.positionMs, state.durationMs, onTogglePlayPause, onSeek, onOpenAudioInfo) {
                                    detectTapGestures(
                                        onDoubleTap = { offset ->
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            when {
                                                offset.x < w * 0.30f && state.durationMs > 0L && !track.isTestSignal -> {
                                                    val target = (state.positionMs - 10_000L).coerceAtLeast(0L)
                                                    onSeek(target)
                                                    seekBurstDeltaSec = -10
                                                    seekBurstToken++
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                offset.x > w * 0.70f && state.durationMs > 0L && !track.isTestSignal -> {
                                                    val target = (state.positionMs + 10_000L).coerceAtMost(state.durationMs)
                                                    onSeek(target)
                                                    seekBurstDeltaSec = 10
                                                    seekBurstToken++
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                else -> {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    tapFeedbackIsPlaying = !state.isPlaying
                                                    tapFeedbackToken++
                                                    onTogglePlayPause()
                                                }
                                            }
                                        },
                                        onLongPress = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onOpenAudioInfo()
                                        }
                                    )
                                }
                                .pointerInput(skipThresholdPx, dismissThresholdPx, onNext, onPrevious) {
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
                                            } else if (lockedHorizontal == false && totalY <= -dismissThresholdPx * 0.85f) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                showQueueSheet = true
                                            }
                                            isStageDragging = false
                                            stageDragX = 0f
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
                                            } else if (lockedHorizontal == false && totalY < 0f) {
                                                change.consume()
                                            }
                                        }
                                    )
                                }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                val stageSide = minOf(maxWidth, maxHeight).coerceAtLeast(110.dp)
                val activeEngine = state.telemetry.activeEngine
                val nonPcmEngineLabel = if (state.isPlaying &&
                    (activeEngine == AudioEngineId.PLATFORM_MEDIA ||
                        activeEngine == AudioEngineId.LIBVLC_BACKEND)
                ) activeEngine.shortName else null

                val glowingBorder = if (effectiveGlow > 0.01f) {
                    cs.primary.copy(alpha = (0.28f + 0.42f * effectiveGlow).coerceIn(0f, 0.85f))
                } else {
                    cs.primary.copy(alpha = 0.28f)
                }

                when (visualizerStyle) {
                    0 -> {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(if (effectiveGlow > 0.01f) 1.dp else 0.75.dp, glowingBorder),
                            shadowElevation = 20.dp,
                            modifier = Modifier.graphicsLayer {
                                translationX = animStageX * 0.55f
                                rotationZ = (animStageX / skipThresholdPx).coerceIn(-1.2f, 1.2f) * 3.0f
                            }
                        ) {
                            AlbumArtImage(
                                artworkPath = track.artworkPath,
                                contentDescription = track.title,
                                size = stageSide,
                                cornerRadius = 22.dp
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
                        )
                    }
                    2 -> {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (effectiveGlow > 0.01f) 1.dp else 0.75.dp,
                                color = if (effectiveGlow > 0.01f) glowingBorder else hairline
                            )
                        ) {
                            Column(modifier = Modifier.padding(if (isCompact) 12.dp else 16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "PCM OSCILLOSCOPE",
                                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${state.telemetry.bufferFrames}f · ${state.telemetry.latencyEstimateMs} ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary,
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    LiveWaveformCanvas(samples = waveform, modifier = Modifier.fillMaxSize())
                                    if (nonPcmEngineLabel != null) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = cs.surfaceContainerHighest.copy(alpha = 0.92f),
                                            border = BorderStroke(0.75.dp, hairline)
                                        ) {
                                            Text(
                                                text = "No PCM tap on $nonPcmEngineLabel",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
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
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (effectiveGlow > 0.01f) 1.dp else 0.75.dp,
                                color = if (effectiveGlow > 0.01f) glowingBorder else hairline
                            )
                        ) {
                            Column(modifier = Modifier.padding(if (isCompact) 12.dp else 16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "RADIAL 360° STUDIO",
                                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    Text(
                                        formatSampleRate(state.telemetry.sourceSampleRateHz),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary,
                                        maxLines = 1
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
                                            color = cs.surfaceContainerHighest.copy(alpha = 0.92f),
                                            border = BorderStroke(0.75.dp, hairline)
                                        ) {
                                            Text(
                                                text = "No PCM tap on $nonPcmEngineLabel",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Gesture Skip Indicator
                if (gestureControlsEnabled && abs(animStageX) > skipThresholdPx * 0.35f) {
                    val isSkipNext = animStageX < 0f
                    Surface(
                        shape = CircleShape,
                        color = cs.primary.copy(alpha = 0.94f),
                        shadowElevation = 10.dp,
                        modifier = Modifier.align(if (isSkipNext) Alignment.CenterEnd else Alignment.CenterStart)
                    ) {
                        Icon(
                            imageVector = if (isSkipNext) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious,
                            contentDescription = if (isSkipNext) "Next track" else "Previous track",
                            tint = cs.onPrimary,
                            modifier = Modifier.padding(12.dp).size(26.dp)
                        )
                    }
                }

                // Double-tap Left / Right Seek ±10s Feedback
                androidx.compose.animation.AnimatedVisibility(
                    visible = showSeekBurst,
                    enter = fadeIn() + scaleIn(initialScale = 0.72f),
                    exit = fadeOut() + scaleOut(targetScale = 1.08f),
                    modifier = Modifier.align(if (seekBurstDeltaSec < 0) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 16.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cs.primary.copy(alpha = 0.92f),
                        shadowElevation = 10.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (seekBurstDeltaSec < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
                                contentDescription = null,
                                tint = cs.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (seekBurstDeltaSec < 0) "-10s" else "+10s",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFont,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = cs.onPrimary
                            )
                        }
                    }
                }

                // Double-tap Center Play/Pause Feedback
                androidx.compose.animation.AnimatedVisibility(
                    visible = showTapFeedback,
                    enter = fadeIn() + scaleIn(initialScale = 0.65f),
                    exit = fadeOut() + scaleOut(targetScale = 1.15f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cs.primary.copy(alpha = 0.92f),
                        shadowElevation = 10.dp
                    ) {
                        Icon(
                            imageVector = if (tapFeedbackIsPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (tapFeedbackIsPlaying) "Play" else "Pause",
                            tint = cs.onPrimary,
                            modifier = Modifier.padding(18.dp).size(36.dp)
                        )
                    }
                }
            }

            // 3. Full-Width Underline Visualizer Mode Strip (Fresh console style!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (gestureControlsEnabled) {
                            Modifier.pointerInput(visualizerStyle, skipThresholdPx) {
                                var totalX = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { totalX = 0f },
                                    onDragCancel = { totalX = 0f },
                                    onDragEnd = {
                                        val threshold = skipThresholdPx * 0.45f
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
                        } else Modifier
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0 to "Art", 1 to "FFT", 2 to "Wave", 3 to "360°").forEach { (idx, label) ->
                    val selected = visualizerStyle == idx
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onVisualizerStyleChange(idx) }
                            .testTag("np_viz_mode_$idx"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = label.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.8.sp,
                                fontSize = 10.5.sp
                            ),
                            color = if (selected) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(if (selected) cs.primary else Color.Transparent)
                        )
                    }
                }
            }

            // 3b. Stereo L / R Peak & RMS Meters directly below ART | FFT | WAVE | 360°
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DbMeterBar("L", state.telemetry.peakLeftDb, state.telemetry.rmsLeftDb, modifier = Modifier.weight(1f))
                DbMeterBar("R", state.telemetry.peakRightDb, state.telemetry.rmsRightDb, modifier = Modifier.weight(1f))
            }

            // 4. Split Editorial Metadata Row + Info & Crimson Heart Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = track.title,
                        style = (if (isCompact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                            .copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${track.artist} · ${track.album}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        FormatBadge(
                            track.qualityBadge,
                            accent = if (track.isDsd) SignalCyan else if (track.isLossless) SignalEmerald else cs.primary
                        )
                    }
                }

                IconButton(
                    onClick = onOpenAudioInfo,
                    modifier = Modifier.testTag("np_info_btn")
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = "Audio signal info",
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }

                if (!track.isTestSignal) {
                    IconButton(
                        onClick = {
                            val nextFav = !isFavorite
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            favToastAdded = nextFav
                            favToastToken++
                            onToggleFavorite()
                        },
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
                            tint = favColor,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
            }

            // Error recovery banner
            state.lastError?.let { errMsg ->
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("np_error_banner"),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.errorContainer,
                    border = BorderStroke(0.75.dp, cs.error.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = "Playback error", tint = cs.onErrorContainer, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(errMsg, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = onRetryPlayback, modifier = Modifier.testTag("np_retry_btn")) {
                            Text("Retry", color = cs.onErrorContainer)
                        }
                        IconButton(onClick = onDismissError, modifier = Modifier.testTag("np_dismiss_error_btn")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss error", tint = cs.onErrorContainer, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // 5. Elevated Waveform Scrubber Deck (exact untouched InteractiveWaveformSeekbar!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = if (isCompact) 6.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatDuration(displayedPositionMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = if (isDragging) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isDragging) cs.primary else cs.onSurfaceVariant
                        )
                        Text(
                            text = "${state.telemetry.activeDecoder.shortName} · ${if (bitPerfectMode) "1:1" else "PCM"}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 9.5.sp
                            ),
                            color = if (bitPerfectMode) SignalEmerald else cs.primary.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                        val remainingMs = (state.durationMs - displayedPositionMs).coerceAtLeast(0L)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(24.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { showRemainingTime = !showRemainingTime }
                                .padding(horizontal = 4.dp)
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
                                text = if (showRemainingTime && state.durationMs > 0L) "-${formatDuration(remainingMs)}" else formatDuration(state.durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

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
                            if (state.durationMs > 0L) onSeek((clamped * state.durationMs).toLong())
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 6. Redesigned Crimson Capsule Transport Console
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = if (isCompact) 8.dp else 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier.testTag("np_shuffle_btn")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (state.shuffleEnabled) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                            if (state.shuffleEnabled) {
                                Spacer(Modifier.height(3.dp))
                                Box(Modifier.size(4.dp).clip(CircleShape).background(cs.primary))
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.testTag("np_prev_btn")
                        ) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = cs.onSurface,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    // Hero Crimson Play / Pause pill
                    Surface(
                        shape = RoundedCornerShape(playCorner),
                        color = cs.primary,
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .width(if (isCompact) 74.dp else 82.dp)
                            .height(if (isCompact) 54.dp else 60.dp)
                            .clip(RoundedCornerShape(playCorner))
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("np_play_pause_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (state.isPreparing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                    color = cs.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.testTag("np_next_btn")
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = cs.onSurface,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier.testTag("np_repeat_btn")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = "Repeat mode",
                                tint = if (state.repeatMode != RepeatMode.OFF) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                            if (state.repeatMode != RepeatMode.OFF) {
                                Spacer(Modifier.height(3.dp))
                                Box(Modifier.size(4.dp).clip(CircleShape).background(cs.primary))
                            }
                        }
                    }
                }
            }

            // 7. Compact Bottom Thumb Dock: DSP / Volume Control
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onOpenDsp,
                    modifier = Modifier.testTag("np_dsp_btn")
                ) {
                    Icon(
                        Icons.Rounded.Equalizer,
                        contentDescription = "Open DSP",
                        tint = cs.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Icon(
                    Icons.Rounded.VolumeUp,
                    contentDescription = "Volume",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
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
                    text = if (bitPerfectMode) "1:1" else "${(displayedVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = if (bitPerfectMode) SignalEmerald else if (isVolumeDragging) cs.primary else cs.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = 34.dp)
                )
            }
        }

        // Floating favorite feedback pill
        androidx.compose.animation.AnimatedVisibility(
            visible = showFavToast,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.9f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerHighest,
                border = BorderStroke(0.75.dp, cs.primary.copy(alpha = 0.45f)),
                shadowElevation = 10.dp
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
                        color = cs.onSurface,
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
                queueListState.scrollToItem((state.currentIndex - 1).coerceAtLeast(0))
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = cs.surfaceContainerLow
        ) {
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
                    Text("Queue (${state.queue.size})", style = MaterialTheme.typography.titleLarge)
                    if (state.queue.isNotEmpty() && state.currentIndex in state.queue.indices) {
                        FormatBadge(text = "${state.currentIndex + 1} / ${state.queue.size}", accent = cs.primary)
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = hairline)
                LazyColumn(state = queueListState, modifier = Modifier.height(380.dp)) {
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
                                                onDragStart = { totalX = 0f; hapticFired = false; qDragging = true },
                                                onDragCancel = { qDragging = false; qDragX = 0f },
                                                onDragEnd = {
                                                    if (abs(totalX) >= removeThresholdPx) onRemoveFromQueue(idx)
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
                                    } else Modifier
                                )
                        ) {
                            if (!active && abs(qOffsetX) > 2f) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(cs.errorContainer.copy(alpha = 0.35f + 0.55f * qFrac))
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (qOffsetX > 0f) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    Text("Remove", style = MaterialTheme.typography.labelLarge, color = cs.onErrorContainer)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { translationX = qOffsetX }
                                    .background(if (active) cs.primary.copy(alpha = 0.1f) else cs.surfaceContainerLow)
                                    .clickable { onPlayQueueIndex(idx); showQueueSheet = false }
                                    .padding(horizontal = 6.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = if (active) cs.primary else cs.onSurfaceVariant,
                                    modifier = Modifier.width(32.dp)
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
                                            color = if (active) cs.primary else cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (active) FormatBadge("NOW", accent = cs.primary)
                                    }
                                    Text(
                                        "${item.artist} · ${item.formatShort}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!active) {
                                    IconButton(onClick = { onRemoveFromQueue(idx) }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove from queue",
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < state.queue.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 38.dp),
                                color = cs.outlineVariant.copy(alpha = 0.3f)
                            )
                        }
                    }
                }
            }
        }
    }
}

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
        targetValue = if (isDragging) 8.5.dp else 6.dp,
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
        val trackH = if (isDragging) 5.dp.toPx() else 3.5.dp.toPx()
        val centerY = h / 2f
        val usableW = (w - padPx * 2f).coerceAtLeast(1f)
        val thumbX = padPx + clamped * usableW

        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(padPx, centerY - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
        )
        val fillW = (thumbX - padPx).coerceAtLeast(0f)
        if (fillW > 0f) {
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(padPx, centerY - trackH / 2f),
                size = Size(fillW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
        }
        if (isDragging && enabled) {
            drawCircle(
                color = cs.primary.copy(alpha = 0.22f),
                radius = 15.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
        drawCircle(
            color = thumbColor,
            radius = thumbRadiusDp.toPx(),
            center = Offset(thumbX, centerY)
        )
    }
}

@Composable
private fun AnimatedBilingualAntuLabel(
    modifier: Modifier = Modifier
) {
    var showBangla by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2800L)
            showBangla = !showBangla
        }
    }

    val slotHeight = with(LocalDensity.current) { 24.sp.toDp() }
    AnimatedContent(
        targetState = showBangla,
        transitionSpec = {
            ((slideInVertically(
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
            ) { fullHeight -> fullHeight / 2 } + fadeIn(tween(380))) togetherWith
                (slideOutVertically(
                    animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing)
                ) { fullHeight -> -fullHeight / 2 } + fadeOut(tween(280))))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.Center,
        label = "np_antu_bilingual",
        modifier = modifier.height(slotHeight)
    ) { isBangla ->
        AnimatedAntuText(
            text = if (isBangla) "অন্তু" else "Antu",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Black,
                fontSize = if (isBangla) 18.sp else 16.sp,
                lineHeight = 20.sp,
                letterSpacing = if (isBangla) 0.sp else 0.4.sp
            )
        )
    }
}
