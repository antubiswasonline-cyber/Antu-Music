package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AudioTrackItem
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.OutputRouteType
import com.example.core.model.PlaybackState
import com.example.core.model.ReferenceSignals
import com.example.core.model.ReferenceTestSignal
import com.example.core.model.UsbDacDeviceInfo
import com.example.core.preferences.UserSettings
import com.example.ui.components.AnimatedAntuLogo
import com.example.ui.components.AntuMusicWordmark
import com.example.ui.components.BitPerfectBadge
import com.example.ui.components.FormatBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatSampleRate
import com.example.ui.theme.SignalCyan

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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        val isWide = maxWidth >= 680.dp
        val isNarrow = maxWidth < 360.dp
        val hPad = if (isWide) 24.dp else if (isNarrow) 12.dp else 16.dp
        val wordmarkSp = if (isWide) 34.sp else if (isNarrow) 26.sp else 30.sp
        val logoSize = if (isWide) 54.dp else if (isNarrow) 44.dp else 48.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Pinned Bold Material You Brand Header (opaque backing, no Info icon)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = cs.background,
                tonalElevation = 0.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 1120.dp)
                            .padding(horizontal = hPad + 4.dp, vertical = if (isWide) 16.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AnimatedAntuLogo(size = logoSize, isPlaying = playbackState.isPlaying)
                        Spacer(Modifier.width(14.dp))
                        AntuMusicWordmark(
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = wordmarkSp,
                                letterSpacing = (-0.8).sp
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = cs.outlineVariant.copy(alpha = 0.30f)
                    )
                }
            }

            // 2. Adaptive Bento Dashboard Feed
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 14.dp, bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(if (isWide) 20.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Stats & Quick Actions (side-by-side on tablets/foldables, stacked on phones)
                item {
                    val statsRow: @Composable (Modifier) -> Unit = { mod ->
                        Row(
                            modifier = mod.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HomeStatCard(
                                label = "TRACKS",
                                value = "${allTracks.size}",
                                sub = "$losslessCount Lossless",
                                onClick = if (allTracks.isEmpty()) onScanStorage else onOpenLibrary,
                                modifier = Modifier.weight(1f)
                            )
                            HomeStatCard(
                                label = "HI-RES",
                                value = "$hiResCount",
                                sub = "24-bit+ Masters",
                                onClick = onOpenLibrary,
                                modifier = Modifier.weight(1f)
                            )
                            HomeStatCard(
                                label = if (hasUsbDac) "USB DAC" else "OUTPUT",
                                value = formatSampleRate(nativeMixerRateHz),
                                sub = activeOut?.productName?.take(14) ?: "Speaker",
                                onClick = onOpenAudioInfo,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_signal_path_card")
                            )
                        }
                    }

                    val actionsRow: @Composable (Modifier) -> Unit = { mod ->
                        Row(
                            modifier = mod.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HomeActionTile(
                                icon = Icons.Rounded.CreateNewFolder,
                                label = "Import Folder",
                                onClick = onImportFolder,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_import_folder_button")
                            )
                            HomeActionTile(
                                icon = Icons.Rounded.AudioFile,
                                label = "Open File",
                                onClick = onImportFile,
                                modifier = Modifier.weight(1f)
                            )
                            HomeActionTile(
                                icon = Icons.Rounded.Science,
                                label = "Audio Lab",
                                onClick = onOpenAudioLab,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1120.dp)
                                .padding(horizontal = hPad),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            statsRow(Modifier.weight(1f))
                            actionsRow(Modifier.weight(1f))
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = hPad),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            statsRow(Modifier)
                            actionsRow(Modifier)
                        }
                    }
                }

                // Active Signal Path Bento Card
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 1120.dp)
                            .padding(horizontal = hPad)
                            .clip(RoundedCornerShape(28.dp))
                            .clickable(onClick = onOpenAudioInfo),
                        shape = RoundedCornerShape(28.dp),
                        color = cs.surfaceContainerLow,
                        tonalElevation = 2.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(cs.primaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (hasUsbDac) Icons.Rounded.Usb else Icons.Rounded.Headphones,
                                            contentDescription = null,
                                            tint = cs.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        "SIGNAL PATH STATUS",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = cs.primary
                                    )
                                }
                                BitPerfectBadge(playbackState.telemetry.bitPerfectReport.status)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SignalStatChip("ENGINE", playbackState.telemetry.activeEngine.shortName, Modifier.weight(1f))
                                SignalStatChip("DECODER", playbackState.telemetry.activeDecoder.shortName, Modifier.weight(1f))
                                SignalStatChip(
                                    "DSP",
                                    if (settings.bitPerfectMode) "Bypass" else if (settings.dsp.hasActiveProcessing) "Active" else "Flat",
                                    Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Reference Test Signals (2-column grid on tablets/foldables)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 1120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            title = "Reference Signals",
                            subtitle = "Built-in studio tones to verify DAC & headphones",
                            actionLabel = "Audio Lab",
                            onAction = onOpenAudioLab,
                            modifier = Modifier.padding(horizontal = hPad + 4.dp)
                        )
                        val signals = remember { ReferenceSignals.ALL.take(4) }
                        if (isWide) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = hPad),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                signals.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        pair.forEach { sig ->
                                            ReferenceSignalCard(
                                                sig = sig,
                                                onClick = { onPlayTestSignal(sig) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("home_signal_${sig.id}")
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = hPad),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                signals.forEach { sig ->
                                    ReferenceSignalCard(
                                        sig = sig,
                                        onClick = { onPlayTestSignal(sig) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("home_signal_${sig.id}")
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
private fun ReferenceSignalCard(
    sig: ReferenceTestSignal,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(cs.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = "Play ${sig.title}",
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    sig.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    sig.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FormatBadge("${sig.bitDepth}/${sig.sampleRateHz / 1000}k", accent = SignalCyan)
        }
    }
}

@Composable
private fun HomeStatCard(
    label: String,
    value: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                textAlign = TextAlign.Center,
                maxLines = 2,
                softWrap = true
            )
        }
    }
}

@Composable
private fun SignalStatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
