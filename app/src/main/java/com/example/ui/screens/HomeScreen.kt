package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.ui.components.AlbumArtImage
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
    val hiResCount = allTracks.count { it.isHiRes }
    val losslessCount = allTracks.count { it.isLossless }
    val activeOut = outputDevices.firstOrNull { it.id == settings.preferredOutputDeviceId }
        ?: outputDevices.firstOrNull { it.type == OutputRouteType.USB_DAC }
        ?: outputDevices.firstOrNull { it.type == OutputRouteType.WIRED }
        ?: outputDevices.firstOrNull()
    val hasUsbDac = usbDevices.any { it.isAudioClass } || outputDevices.any { it.type == OutputRouteType.USB_DAC }
    val featuredTrack = playbackState.currentTrack ?: recentlyPlayed.firstOrNull() ?: favorites.firstOrNull() ?: allTracks.firstOrNull()
    val recentSource = remember(recentlyPlayed, favorites, allTracks) {
        (recentlyPlayed + favorites + allTracks).distinctBy { it.id }.take(10)
    }

    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    val cs = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Pinned Top App Header with opaque backing (never scrolls away or bleeds through)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = cs.background,
            tonalElevation = 0.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AnimatedAntuLogo(size = 42.dp, isPlaying = playbackState.isPlaying)
                        Spacer(Modifier.width(12.dp))
                        AntuMusicWordmark(
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp
                            )
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onOpenAudioInfo,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = cs.surfaceContainerHigh,
                            contentColor = cs.onSurface
                        )
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = "Audio signal info", modifier = Modifier.size(20.dp))
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = cs.outlineVariant.copy(alpha = 0.35f)
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(cs.background),
            contentPadding = PaddingValues(top = 14.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {

        // 2. Full-Width Hero Featured / Scan Card
        item {
            val heroSwipe = if (settings.gestureControlsEnabled) {
                Modifier
                    .pointerInput(swipeThresholdPx, onOpenLibrary, onOpenAudioLab) {
                        var totalX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalX = 0f },
                            onDragCancel = { totalX = 0f },
                            onDragEnd = {
                                when {
                                    totalX <= -swipeThresholdPx -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenLibrary()
                                    }
                                    totalX >= swipeThresholdPx -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenAudioLab()
                                    }
                                }
                                totalX = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                totalX += dragAmount
                                if (kotlin.math.abs(totalX) > 12f) change.consume()
                            }
                        )
                    }
                    .pointerInput(allTracks, onPlayTrack, onScanStorage) {
                        detectTapGestures(
                            onDoubleTap = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (allTracks.isNotEmpty()) onPlayTrack(allTracks, 0) else onScanStorage()
                            }
                        )
                    }
            } else Modifier

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .then(heroSwipe)
                    .clickable {
                        when {
                            featuredTrack != null && allTracks.isNotEmpty() -> {
                                val idx = allTracks.indexOfFirst { it.id == featuredTrack.id }.coerceAtLeast(0)
                                onPlayTrack(allTracks, idx)
                            }
                            else -> onScanStorage()
                        }
                    }
                    .testTag("home_scan_button"),
                shape = RoundedCornerShape(28.dp),
                color = cs.primaryContainer,
                tonalElevation = 3.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    lerp(cs.primaryContainer, cs.primary, 0.24f),
                                    cs.surfaceContainerHigh
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (playbackState.isPlaying) "NOW PLAYING" else if (featuredTrack != null) "RESUME LISTENING" else "HI-RES AUDIO ENGINE",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary
                            )
                            Text(
                                text = featuredTrack?.title ?: "Antu Hi-Res Player",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = featuredTrack?.let { "${it.artist} · ${it.formatShort}" }
                                    ?: "Tap to scan local FLAC, WAV, Opus & DSD files",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            shape = CircleShape,
                            color = cs.primary,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (allTracks.isNotEmpty()) Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,
                                    contentDescription = if (allTracks.isNotEmpty()) "Play featured" else "Scan music",
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Three-Column Library & Output Stats Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeStatCard("TRACKS", "${allTracks.size}", "$losslessCount Lossless", onOpenLibrary, Modifier.weight(1f))
                HomeStatCard("HI-RES", "$hiResCount", "24-bit+ Masters", onOpenLibrary, Modifier.weight(1f))
                HomeStatCard(
                    if (hasUsbDac) "USB DAC" else "OUTPUT",
                    formatSampleRate(nativeMixerRateHz),
                    activeOut?.productName?.take(12) ?: "Speaker",
                    onOpenAudioInfo,
                    Modifier.weight(1f).testTag("home_signal_path_card")
                )
            }
        }

        // 4. Quick Action Grid
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeActionTile(Icons.Rounded.CreateNewFolder, "Import Folder", onImportFolder, Modifier.weight(1f).testTag("home_import_folder_button"))
                HomeActionTile(Icons.Rounded.AudioFile, "Open File", onImportFile, Modifier.weight(1f))
                HomeActionTile(Icons.Rounded.Science, "Audio Lab", onOpenAudioLab, Modifier.weight(1f))
            }
        }

        // 5. Recently Played / Collection Carousel
        if (recentSource.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = if (recentlyPlayed.isNotEmpty()) "Recently Played" else "Your Collection",
                        subtitle = "Tap any artwork to start listening",
                        actionLabel = "Library",
                        onAction = onOpenLibrary,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(recentSource, key = { it.id }) { track ->
                            Surface(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable {
                                        val idx = recentSource.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                        onPlayTrack(recentSource, idx)
                                    },
                                shape = RoundedCornerShape(22.dp),
                                color = cs.surfaceContainerLow
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    AlbumArtImage(
                                        artworkPath = track.artworkPath,
                                        contentDescription = track.title,
                                        size = 116.dp,
                                        cornerRadius = 16.dp
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${track.artist} · ${track.formatShort}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Active Signal Path Status Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onOpenAudioInfo),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (hasUsbDac) Icons.Rounded.Usb else Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("SIGNAL PATH STATUS", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                        }
                        BitPerfectBadge(playbackState.telemetry.bitPerfectReport.status)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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

        // 7. Reference Test Signals
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(
                    title = "Reference Signals",
                    subtitle = "Built-in tones to verify DAC & headphones",
                    actionLabel = "Audio Lab",
                    onAction = onOpenAudioLab,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReferenceSignals.ALL.take(4).forEach { sig ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onPlayTestSignal(sig) }
                                .testTag("home_signal_${sig.id}"),
                            shape = RoundedCornerShape(20.dp),
                            color = cs.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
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
                                    Text(sig.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(sig.subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FormatBadge("${sig.bitDepth}/${sig.sampleRateHz / 1000}k", accent = SignalCyan)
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
private fun HomeStatCard(
    label: String,
    value: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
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
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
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
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
