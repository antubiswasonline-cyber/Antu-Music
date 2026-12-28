package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.audio.dsp.WaveformExtractor
import com.example.ui.theme.JetBrainsMonoFont
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * High-resolution interactive audio waveform scrubber for Now Playing.
 *
 * Features:
 * - Real decoded amplitude peaks cached per track via [WaveformExtractor] (~96–150 crisp bars)
 * - Smooth spring-animated tap-to-seek and instant 1:1 continuous drag scrubbing
 * - Floating preview timestamp bubble with live seek delta (+/- m:ss) that stays within screen bounds
 * - Dedicated pointer-consumption scope so horizontal swipe-to-skip never fights scrubbing
 * - Accessible >= 56dp interactive height with ProgressBar semantics and haptics
 */
@Composable
fun InteractiveWaveformSeekbar(
    progress: Float,
    trackId: Long,
    isPlaying: Boolean,
    isDragging: Boolean,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    durationMs: Long = 0L,
    trackUri: String = "",
    isTestSignal: Boolean = false,
    barCount: Int = 128
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val cs = MaterialTheme.colorScheme
    val clampedProgress = progress.coerceIn(0f, 1f)
    val currentOnPreview by rememberUpdatedState(onSeekPreview)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)
    val currentProgress by rememberUpdatedState(clampedProgress)

    // Real high-resolution amplitude peaks extracted off the main thread and cached per track
    var rawEnvelope by remember(trackId, trackUri) {
        mutableStateOf(
            if (trackUri.isNotBlank()) {
                WaveformExtractor.getCached(trackId, trackUri, barCount)
            } else {
                null
            }
        )
    }
    var envelopeLoaded by remember(trackId, trackUri) {
        mutableStateOf(rawEnvelope != null)
    }

    LaunchedEffect(trackId, trackUri, isTestSignal, durationMs, barCount) {
        if (trackUri.isNotBlank()) {
            val peaks = WaveformExtractor.extract(
                context = context,
                trackId = trackId,
                uriString = trackUri,
                isTestSignal = isTestSignal,
                durationMs = durationMs,
                binCount = barCount
            )
            rawEnvelope = peaks
            envelopeLoaded = true
        } else {
            rawEnvelope = WaveformExtractor.fallbackEnvelope(trackId, barCount)
            envelopeLoaded = true
        }
    }

    val revealScale by animateFloatAsState(
        targetValue = if (envelopeLoaded) 1f else 0.35f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "wf_envelope_reveal"
    )

    // Smooth tap-to-seek cursor glide vs instant 1:1 drag response
    var tapGlideTarget by remember(trackId) { mutableStateOf<Float?>(null) }
    var dragStartFrac by remember(trackId) { mutableFloatStateOf(clampedProgress) }
    var previewHoldToken by remember(trackId) { mutableIntStateOf(0) }
    var showTapPreview by remember(trackId) { mutableStateOf(false) }

    LaunchedEffect(previewHoldToken) {
        if (previewHoldToken > 0) {
            showTapPreview = true
            delay(650L)
            showTapPreview = false
            tapGlideTarget = null
        }
    }

    val animatedProgress by animateFloatAsState(
        targetValue = tapGlideTarget ?: clampedProgress,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium),
        label = "wf_playhead_glide"
    )
    val displayProgress = if (isDragging) clampedProgress else animatedProgress
    val showPreviewBubble = (isDragging || showTapPreview) && durationMs > 0L

    val pulse: Float
    if (isPlaying) {
        val pulseTransition = rememberInfiniteTransition(label = "wf_seek_pulse")
        val p by pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wf_seek_pulse_val"
        )
        pulse = p
    } else {
        pulse = 0f
    }

    val playedStartColor = cs.primary
    val playedEndColor = if (cs.tertiary != cs.primary) {
        lerp(cs.primary, cs.tertiary, 0.45f)
    } else {
        lerp(cs.primary, cs.onPrimaryContainer, 0.25f)
    }
    val activeAccent = lerp(cs.primary, cs.onPrimaryContainer, 0.42f)
    val unplayedColor = cs.onSurfaceVariant.copy(alpha = 0.26f)
    val midlineColor = cs.onSurfaceVariant.copy(alpha = 0.14f)
    val thumbColor = if (isDragging) cs.onPrimaryContainer else cs.primary

    var containerWidthPx by remember { mutableIntStateOf(0) }
    var tooltipWidthPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { containerWidthPx = it.width }
    ) {
        // Compute responsive high-resolution bar count (~3.2dp pitch -> 96..152 crisp bars)
        val pitchDp = 3.2f
        val dynamicBarCount = remember(maxWidth, barCount) {
            (maxWidth.value / pitchDp).roundToInt().coerceIn(72, barCount.coerceAtLeast(96))
        }
        val displayBars = remember(rawEnvelope, dynamicBarCount, trackId) {
            val src = rawEnvelope ?: WaveformExtractor.fallbackEnvelope(trackId, dynamicBarCount)
            WaveformExtractor.resample(src, dynamicBarCount)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
        ) {
            // Main high-resolution waveform canvas with single-scope tap & drag handling
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("np_waveform_seekbar")
                    .semantics {
                        contentDescription = "High-resolution track progress waveform seekbar"
                        progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
                    }
                    .pointerInput(trackId) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val widthPx = size.width.coerceAtLeast(1).toFloat()
                            val startFrac = currentProgress
                            dragStartFrac = startFrac
                            var latestFrac = (down.position.x / widthPx).coerceIn(0f, 1f)
                            var movedPx = 0f
                            val startX = down.position.x
                            tapGlideTarget = null
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnPreview(latestFrac)

                            val pointerId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    val isTap = movedPx < viewConfiguration.touchSlop
                                    if (isTap) {
                                        tapGlideTarget = latestFrac
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnCommit(latestFrac)
                                    previewHoldToken++
                                    break
                                }
                                change.consume()
                                movedPx = maxOf(movedPx, abs(change.position.x - startX))
                                latestFrac = (change.position.x / widthPx).coerceIn(0f, 1f)
                                currentOnPreview(latestFrac)
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val centerY = h / 2f
                val maxBarH = h * 0.80f
                val count = displayBars.size
                val gap = 1.35.dp.toPx()
                val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(1.4f)
                val playheadX = displayProgress * w
                val activeBarIndex = (displayProgress * (count - 1)).roundToInt().coerceIn(0, count - 1)

                val playedBrush = Brush.horizontalGradient(
                    colors = listOf(playedStartColor, playedEndColor),
                    startX = 0f,
                    endX = playheadX.coerceAtLeast(1f)
                )

                // Subtle center zero-crossing hairline
                drawLine(
                    color = midlineColor,
                    start = Offset(0f, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = 1.dp.toPx()
                )

                val minBarPx = 2.5.dp.toPx()
                val maxDrawPx = h * 0.90f
                for (i in 0 until count) {
                    val x = i * (barW + gap)
                    val barCenterX = x + barW * 0.5f
                    val isPlayed = barCenterX <= playheadX
                    val distFromHead = abs(i - activeBarIndex)

                    val dynamicBoost = when {
                        isDragging && distFromHead <= 3 -> 1.18f - distFromHead * 0.045f
                        isPlaying && distFromHead <= 2 -> 1f + 0.14f * pulse * (1f - distFromHead * 0.35f)
                        else -> 1f
                    }

                    val amp = displayBars[i] * revealScale
                    val barH = (amp * maxBarH * dynamicBoost).coerceIn(minBarPx, maxDrawPx)
                    val topY = centerY - barH * 0.5f
                    val radius = CornerRadius(barW * 0.5f, barW * 0.5f)

                    if (distFromHead == 0 && (isPlaying || isDragging)) {
                        drawRoundRect(
                            color = activeAccent,
                            topLeft = Offset(x, topY),
                            size = Size(barW, barH),
                            cornerRadius = radius
                        )
                    } else if (isPlayed) {
                        drawRoundRect(
                            brush = playedBrush,
                            topLeft = Offset(x, topY),
                            size = Size(barW, barH),
                            cornerRadius = radius
                        )
                    } else {
                        // Highlight preview band subtly between drag start and target when scrubbing forward/back
                        val inPreviewDelta = isDragging && run {
                            val minF = minOf(dragStartFrac, displayProgress)
                            val maxF = maxOf(dragStartFrac, displayProgress)
                            val barFrac = i.toFloat() / (count - 1).coerceAtLeast(1)
                            barFrac in minF..maxF
                        }
                        drawRoundRect(
                            color = if (inPreviewDelta) cs.primary.copy(alpha = 0.42f) else unplayedColor,
                            topLeft = Offset(x, topY),
                            size = Size(barW, barH),
                            cornerRadius = radius
                        )
                    }
                }

                // Crisp playhead stem with soft halo and rounded cap
                val headW = if (isDragging) 3.4.dp.toPx() else 2.2.dp.toPx()
                val headH = if (isDragging) h * 0.96f else h * 0.88f
                val clampedX = playheadX.coerceIn(headW * 0.5f, w - headW * 0.5f)
                if (isDragging || showTapPreview) {
                    drawCircle(
                        color = cs.primary.copy(alpha = if (isDragging) 0.28f else 0.16f),
                        radius = if (isDragging) 14.dp.toPx() else 10.dp.toPx(),
                        center = Offset(clampedX, centerY)
                    )
                }
                drawRoundRect(
                    color = thumbColor,
                    topLeft = Offset(clampedX - headW * 0.5f, centerY - headH * 0.5f),
                    size = Size(headW, headH),
                    cornerRadius = CornerRadius(headW * 0.5f, headW * 0.5f)
                )
                // Tactile top cap dot when actively scrubbing
                if (isDragging) {
                    drawCircle(
                        color = cs.onPrimaryContainer,
                        radius = 4.5.dp.toPx(),
                        center = Offset(clampedX, centerY - headH * 0.5f + 2.dp.toPx())
                    )
                }
            }

            // Floating Preview Timestamp Pill Bubble (positioned above waveform, never shifts layout)
            val previewFrac = displayProgress.coerceIn(0f, 1f)
            val previewMs = (previewFrac * durationMs).toLong().coerceIn(0L, durationMs.coerceAtLeast(0L))
            val deltaMs = previewMs - (dragStartFrac * durationMs).toLong()
            val showDelta = isDragging && abs(deltaMs) >= 1000L

            val bubbleLiftPx = with(density) { 42.dp.toPx() }.roundToInt()
            val edgePadPx = with(density) { 2.dp.toPx() }.roundToInt()
            val playheadPx = (previewFrac * containerWidthPx).roundToInt()
            val maxBubbleX = (containerWidthPx - tooltipWidthPx - edgePadPx).coerceAtLeast(edgePadPx)
            val bubbleX = (playheadPx - tooltipWidthPx / 2).coerceIn(edgePadPx, maxBubbleX)

            AnimatedVisibility(
                visible = showPreviewBubble,
                enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.84f),
                exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.90f),
                modifier = Modifier
                    .zIndex(4f)
                    .align(Alignment.TopStart)
                    .offset { IntOffset(x = bubbleX, y = -bubbleLiftPx) }
                    .onSizeChanged { tooltipWidthPx = it.width }
            ) {
                val bubbleColor = cs.inverseSurface
                val bubbleTextColor = cs.inverseOnSurface
                val caretOffsetPx = (playheadPx - bubbleX).coerceIn(
                    with(density) { 10.dp.toPx() }.roundToInt(),
                    (tooltipWidthPx - with(density) { 10.dp.toPx() }.roundToInt()).coerceAtLeast(
                        with(density) { 10.dp.toPx() }.roundToInt()
                    )
                )
                Box(contentAlignment = Alignment.BottomStart) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = bubbleColor,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .padding(bottom = 5.dp)
                            .testTag("np_seek_preview_bubble")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatDuration(previewMs),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFont,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = bubbleTextColor,
                                maxLines = 1
                            )
                            if (showDelta) {
                                Spacer(Modifier.width(6.dp))
                                val sign = if (deltaMs > 0L) "+" else "-"
                                Text(
                                    text = "$sign${formatDuration(abs(deltaMs))}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFont
                                    ),
                                    color = cs.primaryContainer,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    // Downward caret triangle pointing straight at playhead cursor
                    Canvas(
                        modifier = Modifier
                            .offset { IntOffset(x = caretOffsetPx - with(density) { 5.dp.toPx() }.roundToInt(), y = 0) }
                            .width(10.dp)
                            .height(6.dp)
                    ) {
                        val path = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width, 0f)
                            lineTo(size.width * 0.5f, size.height)
                            close()
                        }
                        drawPath(path, color = bubbleColor)
                    }
                }
            }
        }
    }
}
