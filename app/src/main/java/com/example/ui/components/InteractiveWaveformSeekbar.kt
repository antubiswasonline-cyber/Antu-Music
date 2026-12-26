package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Interactive scrubbable waveform seekbar for Now Playing.
 * Renders a deterministic 56-bar audio envelope per trackId with immediate tap & continuous
 * drag scrubbing inside a single gesture scope that consumes events so parent swipes/sheets
 * never fight the scrub. Guarantees >= 48dp touch height.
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
    barCount: Int = 56
) {
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val clampedProgress = progress.coerceIn(0f, 1f)
    val currentOnPreview by rememberUpdatedState(onSeekPreview)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)

    // Deterministic musical bar envelope seeded by trackId so each track has a stable shape
    val barHeights = remember(trackId, barCount) {
        var seed = (trackId * 6364136223846793005L + 1442695040888963407L) xor (trackId shl 13)
        FloatArray(barCount) { idx ->
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val rand = ((seed ushr 33) and 0x7FFF).toFloat() / 32767f
            val t = idx.toFloat() / (barCount - 1).coerceAtLeast(1)
            val macro = (0.38f + 0.62f * sin(t * PI).toFloat()) *
                (0.76f + 0.24f * abs(sin(t * PI * 3.0).toFloat()))
            (0.22f + macro * (0.42f + 0.58f * rand)).coerceIn(0.18f, 1.0f)
        }
    }

    val pulse: Float
    if (isPlaying) {
        val pulseTransition = rememberInfiniteTransition(label = "wf_seek_pulse")
        val p by pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wf_seek_pulse_val"
        )
        pulse = p
    } else {
        pulse = 0f
    }

    val playedColor = cs.primary
    val activeAccent = lerp(cs.primary, cs.onPrimaryContainer, 0.35f)
    val unplayedColor = cs.surfaceContainerHighest.copy(alpha = 0.92f)
    val thumbColor = if (isDragging) cs.onPrimaryContainer else cs.primary

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("np_waveform_seekbar")
            .semantics {
                contentDescription = "Track progress waveform seekbar"
                progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
            }
            .pointerInput(trackId) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val widthPx = size.width.coerceAtLeast(1).toFloat()
                    var latestFrac = (down.position.x / widthPx).coerceIn(0f, 1f)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnPreview(latestFrac)

                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            change.consume()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnCommit(latestFrac)
                            break
                        }
                        change.consume()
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
        val maxBarH = h * 0.78f
        val gap = 2.6.dp.toPx()
        val barW = ((w - gap * (barCount - 1)) / barCount).coerceAtLeast(2f)
        val playheadX = clampedProgress * w
        val activeBarIndex = (clampedProgress * (barCount - 1)).toInt()

        for (i in 0 until barCount) {
            val x = i * (barW + gap)
            val barCenterX = x + barW / 2f
            val isPlayed = barCenterX <= playheadX
            val distFromHead = abs(i - activeBarIndex)

            val dynamicBoost = if (isPlaying && distFromHead <= 1) {
                1f + 0.14f * pulse * (1f - distFromHead * 0.45f)
            } else if (isDragging && distFromHead <= 2) {
                1.14f - distFromHead * 0.04f
            } else {
                1f
            }

            val barH = (barHeights[i] * maxBarH * dynamicBoost).coerceIn(4.dp.toPx(), h * 0.90f)
            val topY = centerY - barH / 2f
            val color = when {
                distFromHead == 0 && (isPlaying || isDragging) -> activeAccent
                isPlayed -> playedColor
                else -> unplayedColor
            }

            drawRoundRect(
                color = color,
                topLeft = Offset(x, topY),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }

        // Crisp vertical playhead cursor pill with subtle halo while scrubbing
        val headW = if (isDragging) 4.5.dp.toPx() else 2.5.dp.toPx()
        val headH = if (isDragging) h * 0.96f else h * 0.86f
        val clampedX = playheadX.coerceIn(headW / 2f, w - headW / 2f)
        if (isDragging) {
            drawCircle(
                color = cs.primary.copy(alpha = 0.24f),
                radius = 12.dp.toPx(),
                center = Offset(clampedX, centerY)
            )
        }
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(clampedX - headW / 2f, centerY - headH / 2f),
            size = Size(headW, headH),
            cornerRadius = CornerRadius(headW / 2f, headW / 2f)
        )
    }
}
