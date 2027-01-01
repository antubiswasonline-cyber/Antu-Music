package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.AudioTrackItem
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.OutputRouteType
import com.example.core.model.PlaybackState
import com.example.core.model.ReferenceSignals
import com.example.core.model.ReferenceTestSignal
import com.example.core.model.UsbDacDeviceInfo
import com.example.core.preferences.UserSettings
import com.example.ui.components.AlbumArtImage
import com.example.ui.components.AnimatedAntuLogo
import com.example.ui.components.AntuMusicWordmark
import com.example.ui.components.BitPerfectBadge
import com.example.ui.components.formatSampleRate
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.SignalEmerald

/**
 * Obsidian Studio Home Dashboard:
 * - Clean masthead with animated logo/wordmark + right-aligned Scan & Audio Path icons
 * - Ambient-lit Featured / Resume Hero card with crisp typography & primary CTA
 * - Single sleek 3-metric divided studio readout bar (TRACKS · HI-RES · OUTPUT)
 * - Quick Import / Lab action chips
 * - Borderless horizontal album shelf ("Jump Back In" / "Favorites")
 * - Minimal horizontal Signal Path card & compact Reference Signals list
 */
@Composable
fun HomeScreen(
    settings: UserSettings,
    playbackState: PlaybackState,
    allTracks: List<AudioTrackItem>,
    recentlyPlayed: List<AudioTrackItem>,
    favorites: List<AudioTrackItem>,
    outputDevices: List<OutputDeviceInfo>,
    usbDevices: List<UsbDacDeviceInfo>,
    nativeMixerRateHz: Int,
    onScanStorage: () -> Unit,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    onOpenAudioLab: () -> Unit,
    onOpenAudioInfo: () -> Unit,
    onOpenLibrary: () -> Unit,
    onPlayTrack: (List<AudioTrackItem>, Int) -> Unit,
    onPlayTestSignal: (ReferenceTestSignal) -> Unit,
    isScanning: Boolean = false,
    scannedCount: Int = 0,
    scanTotalCount: Int = 0,
    bottomContentPadding: Dp = 16.dp
) {
    val hiResCount = remember(allTracks) { allTracks.count { it.isHiRes } }
    val losslessCount = remember(allTracks) { allTracks.count { it.isLossless } }
    val activeOut = outputDevices.firstOrNull { it.id == settings.preferredOutputDeviceId }
        ?: outputDevices.firstOrNull { it.type == OutputRouteType.USB_DAC }
        ?: outputDevices.firstOrNull { it.type == OutputRouteType.WIRED }
        ?: outputDevices.firstOrNull()
    val hasUsbDac = usbDevices.any { it.isAudioClass } || outputDevices.any { it.type == OutputRouteType.USB_DAC }
    val cs = MaterialTheme.colorScheme
    val currentTrack = playbackState.currentTrack

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Pinned Masthead Top Bar (Always visible!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                AnimatedAntuLogo(size = 36.dp, isPlaying = playbackState.isPlaying)
                AntuMusicWordmark(
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        letterSpacing = (-0.5).sp
                    )
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { if (!isScanning) onScanStorage() },
                    modifier = Modifier.testTag("home_scan_button")
                ) {
                    if (isScanning) {
                        SpinningRefreshIcon(
                            tint = cs.primary,
                            contentDescription = stringResource(R.string.scanning_local_music)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.scan_local_music),
                            tint = cs.onBackground,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                IconButton(onClick = onOpenAudioInfo) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Audio path info",
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Scanning progress banner stays visible under pinned header
        ScanningStatusBanner(
            isScanning = isScanning,
            scannedCount = scannedCount,
            totalCount = scanTotalCount
        )

        HorizontalDivider(
            thickness = 0.75.dp,
            color = cs.outlineVariant.copy(alpha = 0.4f)
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding + 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

        // 2. Sleek 3-Metric Studio Readout Strip with subtle crimson glow
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioMetricColumn(
                        label = "TRACKS",
                        value = "${allTracks.size}",
                        sub = "$losslessCount lossless",
                        onClick = if (allTracks.isEmpty()) onScanStorage else onOpenLibrary,
                        modifier = Modifier.weight(1f)
                    )
                    VerticalHairline()
                    StudioMetricColumn(
                        label = "HI-RES",
                        value = "$hiResCount",
                        sub = "24-bit+ / DSD",
                        onClick = onOpenLibrary,
                        modifier = Modifier.weight(1f)
                    )
                    VerticalHairline()
                    StudioMetricColumn(
                        label = if (hasUsbDac) "USB DAC" else "OUTPUT",
                        value = formatSampleRate(nativeMixerRateHz).replace(" Hz", ""),
                        sub = if (hasUsbDac) "Active" else (activeOut?.productName?.take(10) ?: "Speaker"),
                        onClick = onOpenAudioInfo,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_signal_path_card")
                    )
                }
            }
        }

        // 3. Quick Import Actions Row (no Engine Lab button)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickStudioChip(
                    icon = Icons.Rounded.CreateNewFolder,
                    label = "Import Folder",
                    onClick = onImportFolder,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_import_folder_button")
                )
                QuickStudioChip(
                    icon = Icons.Rounded.AudioFile,
                    label = "Open File",
                    onClick = onImportFile,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Compact Horizontal Signal Path Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenAudioInfo),
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SIGNAL PATH",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            ),
                            color = cs.onSurfaceVariant
                        )
                        BitPerfectBadge(playbackState.telemetry.bitPerfectReport.status)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PipelineNode("SRC", currentTrack?.formatShort?.uppercase() ?: "IDLE", currentTrack != null, Modifier.weight(1f))
                        PipelineNode("ENG", playbackState.telemetry.activeEngine.shortName, true, Modifier.weight(1f))
                        PipelineNode("DEC", playbackState.telemetry.activeDecoder.shortName, true, Modifier.weight(1f))
                        PipelineNode(
                            "DSP",
                            if (settings.bitPerfectMode) "BYP" else if (settings.dsp.hasActiveProcessing) "ON" else "FLAT",
                            settings.dsp.hasActiveProcessing && !settings.bitPerfectMode,
                            Modifier.weight(0.85f)
                        )
                    }
                }
            }
        }

        // 7. Compact Studio Reference Signals List
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Reference Signals",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = cs.onBackground
                        )
                        Text(
                            text = "Built-in test tones to verify DAC lock",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                val signals = remember { ReferenceSignals.ALL.take(5) }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Column {
                        signals.forEachIndexed { idx, sig ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayTestSignal(sig) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("home_signal_${sig.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(cs.surfaceContainerHigh)
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "${sig.bitDepth}/${sig.sampleRateHz / 1000}k",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = cs.primary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sig.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sig.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play ${sig.title}",
                                    tint = cs.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (idx < signals.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 74.dp),
                                    thickness = 0.6.dp,
                                    color = cs.outlineVariant.copy(alpha = 0.4f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun StudioMetricColumn(
    label: String,
    value: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFont,
                fontSize = 9.5.sp,
                letterSpacing = 0.6.sp
            ),
            color = cs.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface,
            maxLines = 1
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = cs.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.75.dp)
            .height(36.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    )
}

@Composable
private fun QuickStudioChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PipelineNode(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) cs.primaryContainer.copy(alpha = 0.65f) else cs.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFont,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp
            ),
            color = if (active) cs.primary else cs.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (active) cs.onPrimaryContainer else cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpinningRefreshIcon(
    tint: Color,
    contentDescription: String
) {
    val transition = rememberInfiniteTransition(label = "scan_refresh_spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scan_refresh_angle"
    )
    Icon(
        imageVector = Icons.Rounded.Refresh,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier
            .size(22.dp)
            .rotate(angle)
    )
}

@Composable
private fun ScanningStatusBanner(
    isScanning: Boolean,
    scannedCount: Int,
    totalCount: Int
) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = isScanning,
        enter = fadeIn(tween(180)) + expandVertically(tween(220)),
        exit = fadeOut(tween(160)) + shrinkVertically(tween(200))
    ) {
        val statusText = if (totalCount > 0) {
            stringResource(R.string.scanning_local_music_progress, scannedCount, totalCount)
        } else {
            stringResource(R.string.scanning_local_music)
        }
        val fraction = if (totalCount > 0) {
            (scannedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        } else 0f

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("home_scanning_banner"),
            shape = RoundedCornerShape(16.dp),
            color = cs.primaryContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = cs.onPrimaryContainer
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (totalCount > 0) {
                        Text(
                            text = "${(fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = cs.onPrimaryContainer
                        )
                    }
                }
                if (totalCount > 0) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                        color = cs.primary,
                        trackColor = cs.onPrimaryContainer.copy(alpha = 0.16f)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                        color = cs.primary,
                        trackColor = cs.onPrimaryContainer.copy(alpha = 0.16f)
                    )
                }
            }
        }
    }
}
