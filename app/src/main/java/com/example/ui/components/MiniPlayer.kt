package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.PlaybackState
import kotlin.math.abs

/**
 * Floating rounded Material 3 Mini Player pill with square rounded artwork,
 * Play/Pause & Next controls, bottom hairline progress bar, and full swipe gestures.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    state: PlaybackState,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit = {},
    gestureControlsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack ?: return
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val skipThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    val expandThresholdPx = remember(density) { with(density) { 42.dp.toPx() } }

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val animOffsetX by animateFloatAsState(
        targetValue = if (isDragging) dragX else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "mini_drag_x"
    )
    val animOffsetY by animateFloatAsState(
        targetValue = if (isDragging) dragY else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 460f),
        label = "mini_drag_y"
    )
    val playCorner by animateDpAsState(
        targetValue = if (state.isPlaying) 14.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "mini_play_morph"
    )

    val rawProgress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val progress by animateFloatAsState(targetValue = rawProgress, label = "mini_progress")
    val cs = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(28.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = animOffsetX * 0.45f
                translationY = animOffsetY * 0.35f
            }
            .clip(cardShape)
            .testTag("mini_player_card")
            .then(
                if (gestureControlsEnabled) {
                    Modifier.pointerInput(skipThresholdPx, expandThresholdPx, onNext, onPrevious, onOpenNowPlaying) {
                        var totalX = 0f
                        var totalY = 0f
                        var lockedHorizontal: Boolean? = null
                        detectDragGestures(
                            onDragStart = {
                                totalX = 0f
                                totalY = 0f
                                lockedHorizontal = null
                                isDragging = true
                            },
                            onDragCancel = {
                                isDragging = false
                                dragX = 0f
                                dragY = 0f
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
                                } else if (lockedHorizontal == false && totalY <= -expandThresholdPx) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenNowPlaying()
                                }
                                isDragging = false
                                dragX = 0f
                                dragY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                totalX += dragAmount.x
                                totalY += dragAmount.y
                                if (lockedHorizontal == null && (abs(totalX) > 12f || abs(totalY) > 12f)) {
                                    lockedHorizontal = abs(totalX) >= abs(totalY)
                                }
                                if (lockedHorizontal == true) {
                                    change.consume()
                                    dragX = totalX.coerceIn(-skipThresholdPx * 1.6f, skipThresholdPx * 1.6f)
                                } else if (lockedHorizontal == false && totalY < 0f) {
                                    change.consume()
                                    dragY = totalY.coerceIn(-expandThresholdPx * 1.6f, 0f)
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = onOpenNowPlaying,
                onLongClick = if (gestureControlsEnabled) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePlayPause()
                    }
                } else null
            ),
        shape = cardShape,
        color = cs.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtImage(
                    artworkPath = track.artworkPath,
                    contentDescription = "Now playing album art",
                    size = 46.dp,
                    cornerRadius = 14.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val hasError = state.lastError != null
                    Text(
                        text = when {
                            hasError -> state.lastError ?: "Playback error"
                            state.isPreparing -> "Preparing · ${track.formatShort}…"
                            else -> "${track.artist} · ${track.formatShort}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasError) cs.error else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    shape = RoundedCornerShape(playCorner),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.lastError != null) cs.errorContainer else cs.primaryContainer,
                        contentColor = if (state.lastError != null) cs.onErrorContainer else cs.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("mini_player_play_pause")
                ) {
                    if (state.isPreparing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = cs.onPrimaryContainer
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onNext,
                    modifier = Modifier.testTag("mini_player_next")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = cs.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(cs.onSurface.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .background(cs.primary)
                )
            }
        }
    }
}
