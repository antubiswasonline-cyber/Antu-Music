package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.SignalEmerald

@OptIn(ExperimentalFoundationApi::class)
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
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isCompactHeight = maxHeight < 620.dp
        val heroHeight = if (isCompactHeight) 146.dp else 174.dp
        val heroPad = if (isCompactHeight) 16.dp else 22.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(if (isCompactHeight) 8.dp else 14.dp))

            // Open Editorial Header with live animated A+wave logo & bilingual brand wordmark
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedAntuLogo(
                        size = if (isCompactHeight) 38.dp else 42.dp,
                        isPlaying = playbackState.isPlaying
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        AntuMusicWordmark(
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp
                            )
                        )
                        Text(
                            text = if (hasUsbDac) "USB DAC Connected" else "Hi-Res · ${formatSampleRate(nativeMixerRateHz)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FormatBadge(
                    text = if (hasUsbDac) "USB DAC" else formatSampleRate(nativeMixerRateHz),
                    accent = if (hasUsbDac) SignalCyan else MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(if (isCompactHeight) 10.dp else 14.dp))

            // Minimal Typographic Editorial Hero Card (swipe L→Library, R→Audio Lab, double-tap→Play/Scan)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(heroHeight)
                    .clip(RoundedCornerShape(26.dp))
                    .then(
                        if (settings.gestureControlsEnabled) {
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
                        } else {
                            Modifier
                        }
                    ),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    Color.Transparent,
                                    Color.Transparent
                                )
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(heroPad),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "HI-FIDELITY LISTENING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 4.dp else 6.dp)) {
                            Text(
                                text = "Feel Every Detail.",
                                style = (if (isCompactHeight) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium).copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = "FLAC · WAV · APE · WV · DSD · DSP",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        if (allTracks.isNotEmpty()) onPlayTrack(allTracks, 0)
                                        else onScanStorage()
                                    },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("home_scan_button")
                                ) {
                                    Icon(
                                        imageVector = if (allTracks.isNotEmpty()) Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (allTracks.isNotEmpty()) "Play All" else "Scan Music", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onImportFolder,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("home_import_folder_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.CreateNewFolder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Folder", color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

            // Quiet Outlined Quick Action Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickEditorialPill(Icons.Rounded.AudioFile, "Open File", Modifier.weight(1f), onImportFile)
                QuickEditorialPill(Icons.Rounded.Refresh, "Rescan", Modifier.weight(1f), onScanStorage)
                QuickEditorialPill(Icons.Rounded.GraphicEq, "Audio Lab", Modifier.weight(1f), onOpenAudioLab)
            }

            Spacer(Modifier.height(8.dp))

            // Spacious Internal Scroll Canvas
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 10.dp, bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Jump Back In — borderless editorial artwork shelf
                if (recentlyPlayed.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Jump Back In",
                            actionLabel = "See All",
                            onAction = onOpenLibrary,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(recentlyPlayed.take(10), key = { it.id }) { track ->
                                EditorialShelfTile(track = track) {
                                    val idx = recentlyPlayed.indexOf(track).coerceAtLeast(0)
                                    onPlayTrack(recentlyPlayed, idx)
                                }
                            }
                        }
                    }
                }

                // Favorites — borderless editorial artwork shelf
                if (favorites.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Favorites",
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(favorites.take(10), key = { "fav_${it.id}" }) { track ->
                                EditorialShelfTile(track = track) {
                                    val idx = favorites.indexOf(track).coerceAtLeast(0)
                                    onPlayTrack(favorites, idx)
                                }
                            }
                        }
                    }
                }

                // Unified Editorial Library Snapshot Strip (hairline dividers instead of 4 heavy boxes)
                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        SectionHeader(title = "Library", actionLabel = "Browse", onAction = onOpenLibrary)
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatColumn("TRACKS", "${allTracks.size}", MaterialTheme.colorScheme.onBackground, Modifier.weight(1f))
                            VerticalDivider(modifier = Modifier.height(32.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            StatColumn("LOSSLESS", "$losslessCount", SignalEmerald, Modifier.weight(1f))
                            VerticalDivider(modifier = Modifier.height(32.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            StatColumn("HI-RES", "$hiResCount", SignalCyan, Modifier.weight(1f))
                            VerticalDivider(modifier = Modifier.height(32.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            StatColumn("LOVED", "${favorites.size}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }
                }

                // Minimalist Signal Path Section
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .then(
                                if (settings.gestureControlsEnabled) {
                                    Modifier.pointerInput(swipeThresholdPx, onOpenAudioInfo) {
                                        var totalX = 0f
                                        detectHorizontalDragGestures(
                                            onDragStart = { totalX = 0f },
                                            onDragCancel = { totalX = 0f },
                                            onDragEnd = {
                                                if (totalX >= swipeThresholdPx * 0.85f) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onOpenAudioInfo()
                                                }
                                                totalX = 0f
                                            },
                                            onHorizontalDrag = { _, dragAmount ->
                                                totalX += dragAmount
                                            }
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .clickable(onClick = onOpenAudioInfo)
                            .padding(18.dp)
                            .testTag("home_signal_path_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (hasUsbDac) Icons.Rounded.Usb else Icons.Rounded.Headphones,
                                    contentDescription = "Active output",
                                    tint = if (hasUsbDac) SignalCyan else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Signal Path", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(onClick = onOpenAudioInfo) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = "Open full audio diagnostics",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        BitPerfectBadge(playbackState.telemetry.bitPerfectReport.status)
                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            PipelineMetric("ENGINE", playbackState.telemetry.activeEngine.shortName, Modifier.weight(1f))
                            PipelineMetric("DECODER", playbackState.telemetry.activeDecoder.shortName, Modifier.weight(1f))
                            PipelineMetric("OUTPUT", activeOut?.productName?.take(14) ?: "Speaker", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Mixer ${formatSampleRate(nativeMixerRateHz)} · " +
                                if (settings.bitPerfectMode) "Bit-Perfect locked"
                                else if (settings.dsp.hasActiveProcessing) "DSP active (${settings.dsp.activePresetName})"
                                else "DSP bypassed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Editorial Hairline Sound Check Rows
                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        SectionHeader(
                            title = "Sound Check",
                            subtitle = "Reference PCM tones for engine & DAC verification",
                            actionLabel = "All Lab",
                            onAction = onOpenAudioLab
                        )
                        Spacer(Modifier.height(8.dp))
                        val deckSignals = ReferenceSignals.ALL.take(3)
                        deckSignals.forEachIndexed { idx, sig ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onPlayTestSignal(sig) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp)
                                    .testTag("home_signal_${sig.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Play test signal",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sig.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        sig.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                FormatBadge("${sig.bitDepth}/${sig.sampleRateHz / 1000}k", accent = SignalCyan)
                            }
                            if (idx < deckSignals.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 58.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickEditorialPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EditorialShelfTile(
    track: AudioTrackItem,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp)
    ) {
        AlbumArtImage(
            artworkPath = track.artworkPath,
            contentDescription = track.title,
            size = 148.dp,
            cornerRadius = 18.dp
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${track.artist} · ${track.formatShort}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PipelineMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatColumn(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(
                color = accent,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
