package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.engine.EngineTestResult
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioEngineId
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.EngineStatusSnapshot
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.PlaybackState
import com.example.core.model.ReferenceSignals
import com.example.core.model.ReferenceTestSignal
import com.example.core.model.UsbDacDeviceInfo
import com.example.core.preferences.UserSettings
import com.example.core.registry.AudioRegistry
import com.example.ui.components.BitPerfectBadge
import com.example.ui.components.CompatibilityBadge
import com.example.ui.components.DbMeterBar
import com.example.ui.components.EngineRuntimeBadge
import com.example.ui.components.FormatBadge
import com.example.ui.components.LiveWaveformCanvas
import com.example.ui.components.formatSampleRate
import com.example.ui.components.gl.OpenGlSpectrumView
import com.example.ui.components.gl.SpectrumViewMode
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald

private enum class LabSection(val label: String) {
    ENGINES("Engines"),
    DECODERS("Decoders"),
    SIGNALS("Signals"),
    OUTPUTS("USB / Output"),
    FORMATS("Formats")
}

@Composable
fun AudioLabScreen(
    settings: UserSettings,
    playbackState: PlaybackState,
    engineStatuses: Map<AudioEngineId, EngineStatusSnapshot>,
    testingEngineId: AudioEngineId?,
    engineTestResults: Map<AudioEngineId, EngineTestResult>,
    spectrum: FloatArray,
    waveform: FloatArray,
    outputDevices: List<OutputDeviceInfo>,
    usbDevices: List<UsbDacDeviceInfo>,
    nativeMixerRateHz: Int,
    nativeFramesPerBuffer: Int,
    onSelectEngine: (AudioEngineId) -> Unit,
    onSelectDecoder: (AudioDecoderId) -> Unit,
    onSelectOutputDevice: (Int) -> Unit,
    onRequestUsbPermission: (Int) -> Unit,
    onRefreshOutputs: () -> Unit,
    onReprobeEngines: () -> Unit,
    onRunEngineTest: (AudioEngineId) -> Unit,
    onShareDiagnostics: () -> Unit,
    onPlayTestSignal: (ReferenceTestSignal) -> Unit,
    spectrumViewMode: Int = 0,
    onSpectrumViewModeChange: (Int) -> Unit = {},
    suspendGlSurface: Boolean = false,
    gestureControlsEnabled: Boolean = true,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    var activeSection by remember { mutableStateOf(LabSection.ENGINES) }
    var labFps by remember { mutableIntStateOf(60) }
    val selectedSpectrumMode = remember(spectrumViewMode) { SpectrumViewMode.fromId(spectrumViewMode) }
    val chipRowState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }

    LaunchedEffect(activeSection) {
        val idx = LabSection.entries.indexOf(activeSection)
        if (idx >= 0) chipRowState.animateScrollToItem(idx)
    }

    val labSwipeModifier = if (gestureControlsEnabled) {
        Modifier.pointerInput(activeSection, swipeThresholdPx) {
            var totalX = 0f
            detectHorizontalDragGestures(
                onDragStart = { totalX = 0f },
                onDragCancel = { totalX = 0f },
                onDragEnd = {
                    val entries = LabSection.entries
                    val cur = entries.indexOf(activeSection)
                    when {
                        totalX <= -swipeThresholdPx && cur < entries.lastIndex -> {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeSection = entries[cur + 1]
                        }
                        totalX >= swipeThresholdPx && cur > 0 -> {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeSection = entries[cur - 1]
                        }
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideLab = maxWidth >= 680.dp
        val vizHeight = if (isWideLab) 144.dp else 108.dp
    Column(
        modifier = Modifier
            .fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Pinned Header (swipe L/R to cycle lab sections)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1120.dp)
                .then(labSwipeModifier)
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "Audio Lab",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                "Engines, native decoders, USB DAC hardware & codec matrix",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        // Pinned Live Signal Monitor Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1120.dp)
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "LIVE SIGNAL MONITOR",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "$labFps FPS",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("lab_gl_fps")
                            )
                        }
                    }
                    BitPerfectBadge(playbackState.telemetry.bitPerfectReport.status)
                }
                val activeEngine = playbackState.telemetry.activeEngine
                val nonPcmLabel = if (playbackState.isPlaying &&
                    (activeEngine == AudioEngineId.PLATFORM_MEDIA || activeEngine == AudioEngineId.LIBVLC_BACKEND)
                ) {
                    activeEngine.shortName
                } else null
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(vizHeight),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!suspendGlSurface) {
                            OpenGlSpectrumView(
                                spectrum = spectrum,
                                mode = selectedSpectrumMode,
                                peakLeftDb = playbackState.telemetry.peakLeftDb,
                                peakRightDb = playbackState.telemetry.peakRightDb,
                                rmsLeftDb = playbackState.telemetry.rmsLeftDb,
                                rmsRightDb = playbackState.telemetry.rmsRightDb,
                                backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                onFpsUpdated = { fps -> labFps = fps },
                                modifier = Modifier
                                    .weight(1.3f)
                                    .fillMaxSize()
                                    .testTag("lab_gl_spectrum")
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1.3f)
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(16.dp))
                            )
                        }
                        LiveWaveformCanvas(waveform, modifier = Modifier.weight(0.7f).fillMaxSize())
                    }
                    if (nonPcmLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
                        ) {
                            Text(
                                text = "No PCM tap on $nonPcmLabel · switch engine for live FFT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpectrumViewMode.entries.forEach { entry ->
                        FilterChip(
                            selected = entry == selectedSpectrumMode,
                            onClick = { onSpectrumViewModeChange(entry.id) },
                            label = { Text(entry.shortLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            border = null,
                            modifier = Modifier.testTag("lab_gl_mode_${entry.name.lowercase()}")
                        )
                    }
                }
                DbMeterBar("L", playbackState.telemetry.peakLeftDb, playbackState.telemetry.rmsLeftDb)
                DbMeterBar("R", playbackState.telemetry.peakRightDb, playbackState.telemetry.rmsRightDb)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("BUF: ${playbackState.telemetry.bufferFrames}f", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("XRUN: ${playbackState.telemetry.underrunCount}", style = MaterialTheme.typography.labelSmall, color = if (playbackState.telemetry.underrunCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Text("MIXER: ${formatSampleRate(nativeMixerRateHz)}/${nativeFramesPerBuffer}f", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Pinned Section Chips
        LazyRow(
            state = chipRowState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LabSection.entries) { sec ->
                FilterChip(
                    selected = activeSection == sec,
                    onClick = { activeSection = sec },
                    label = { Text(sec.label) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    border = null,
                    modifier = Modifier.testTag("lab_tab_${sec.name.lowercase()}")
                )
            }
        }

        // Internal Scroll Container for active section list with swipe tab switching
        AnimatedContent(
            targetState = activeSection,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "lab_section_content",
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1120.dp)
                .weight(1f)
                .then(labSwipeModifier)
        ) { currentSection ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {

        when (currentSection) {
            LabSection.ENGINES -> {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Audio Engine Backends", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Live runtime status probed directly from device APIs & native loader.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onShareDiagnostics,
                                modifier = Modifier.testTag("lab_export_report_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = "Export diagnostic report",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onReprobeEngines,
                                modifier = Modifier.testTag("lab_reprobe_engines_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Re-probe audio engines",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { onSelectEngine(AudioEngineId.AUTO) },
                        shape = RoundedCornerShape(22.dp),
                        color = if (settings.preferredEngine == AudioEngineId.AUTO) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = if (settings.preferredEngine == AudioEngineId.AUTO) 4.dp else 1.dp
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Automatic Intelligent Selection", style = MaterialTheme.typography.titleSmall)
                                Text("Prioritizes Oboe / AAudio native when loaded, with auto-fallback to AudioTrack & MediaPlayer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (settings.preferredEngine == AudioEngineId.AUTO) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                items(AudioRegistry.ENGINES, key = { it.id.name }) { eng ->
                    val selected = settings.preferredEngine == eng.id
                    val runtime = engineStatuses[eng.id]
                    val runtimeStatus = runtime?.status ?: if (eng.id.isAvailable) EngineRuntimeStatus.AVAILABLE else EngineRuntimeStatus.NOT_INSTALLED
                    val canSelect = runtime?.isAvailable ?: eng.id.isAvailable
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable(enabled = canSelect) { onSelectEngine(eng.id) },
                        shape = RoundedCornerShape(22.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = if (selected) 4.dp else 1.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(eng.id.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                EngineRuntimeBadge(runtimeStatus)
                            }
                            Text(eng.apiBackend, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (runtime != null) {
                                Text(
                                    runtime.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (runtime.lastError != null) MaterialTheme.colorScheme.error else SignalCyan
                                )
                            }
                            Text(eng.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Encodings: ${eng.supportedEncodings.joinToString(" · ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val testResult = engineTestResults[eng.id]
                            if (testResult != null) {
                                Text(
                                    testResult.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (testResult.passed) SignalEmerald else MaterialTheme.colorScheme.error
                                )
                            }
                            if (canSelect) {
                                val isTesting = testingEngineId == eng.id
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    OutlinedButton(
                                        enabled = testingEngineId == null,
                                        onClick = { onRunEngineTest(eng.id) },
                                        modifier = Modifier.testTag("lab_test_${eng.id.name.lowercase()}")
                                    ) {
                                        if (isTesting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("Testing…")
                                        } else {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Run Engine Test")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LabSection.DECODERS -> {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text("Audio Decoder Framework", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Independent decoder selection with automatic fallback when a decoder rejects a format.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { onSelectDecoder(AudioDecoderId.AUTO) },
                        shape = RoundedCornerShape(22.dp),
                        color = if (settings.preferredDecoder == AudioDecoderId.AUTO) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = if (settings.preferredDecoder == AudioDecoderId.AUTO) 4.dp else 1.dp
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Automatic Optimal Decoder", style = MaterialTheme.typography.titleSmall)
                                Text("Routes FLAC→libFLAC, WAV/AIFF/CAF/W64→libsndfile, WV→WavPack, APE→Monkey's Audio, MOD/XM/S3M/IT→libopenmpt, with MediaCodec & FFmpeg fallback.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (settings.preferredDecoder == AudioDecoderId.AUTO) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                items(AudioRegistry.DECODERS, key = { it.id.name }) { dec ->
                    val selected = settings.preferredDecoder == dec.id
                    val runtimeAvailable = remember(dec.id) { AudioRegistry.isDecoderBundled(dec.id) }
                    val displayStatus = remember(dec.id) { AudioRegistry.resolveDecoderRuntimeStatus(dec) }
                    val liveVersion = remember(dec.id) { AudioRegistry.resolveDecoderVersion(dec) }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable(enabled = runtimeAvailable) { onSelectDecoder(dec.id) },
                        shape = RoundedCornerShape(22.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = if (selected) 4.dp else 1.dp
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(dec.id.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                CompatibilityBadge(displayStatus)
                            }
                            Text("Version: $liveVersion · License: ${dec.license}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text("Formats: ${dec.supportedFormats.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(dec.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            LabSection.SIGNALS -> {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text("Reference Test Signal Deck", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Real-time IEEE-float synthesized audio streams for verifying engines, EQ curves, crossfeed, resampling, and speaker/DAC balance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(ReferenceSignals.ALL, key = { it.id }) { sig ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { onPlayTestSignal(sig) }
                            .testTag("lab_signal_${sig.id}"),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${sig.title}", tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sig.title, style = MaterialTheme.typography.titleSmall)
                                Text(sig.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FormatBadge("${sig.bitDepth}/${sig.sampleRateHz / 1000}k", accent = SignalCyan)
                        }
                    }
                }
            }

            LabSection.OUTPUTS -> {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("USB DAC & Hardware Outputs", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = onRefreshOutputs) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh devices", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (usbDevices.isNotEmpty()) {
                    items(usbDevices, key = { it.deviceId }) { usb ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            tonalElevation = 2.dp
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Usb, contentDescription = null, tint = SignalCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("${usb.manufacturerName} · ${usb.productName}", style = MaterialTheme.typography.titleSmall)
                                }
                                Text(
                                    "VID:PID ${usb.vendorId.toString(16).uppercase()}:${usb.productId.toString(16).uppercase()} · USB ${usb.usbVersion} · AudioClass=${usb.isAudioClass}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!usb.hasPermission) {
                                    Spacer(Modifier.height(4.dp))
                                    Button(onClick = { onRequestUsbPermission(usb.deviceId) }) {
                                        Text("Request USB Permission")
                                    }
                                } else {
                                    FormatBadge("USB PERMISSION GRANTED", accent = SignalEmerald)
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 1.dp
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Usb, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                                Text("No external USB DAC detected. Plug in a USB Audio Class device to inspect capabilities.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                items(outputDevices, key = { it.id }) { dev ->
                    val selected = settings.preferredOutputDeviceId == dev.id
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { onSelectOutputDevice(dev.id) },
                        shape = RoundedCornerShape(22.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = if (selected) 4.dp else 1.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(dev.productName, style = MaterialTheme.typography.titleSmall)
                                }
                                FormatBadge(dev.type.label.uppercase(), accent = SignalCyan)
                            }
                            Text(
                                "Rates: ${if (dev.sampleRates.isEmpty()) "System Managed" else dev.sampleRates.joinToString { "${it / 1000.0}k" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "Encodings: ${dev.encodings.ifEmpty { listOf("PCM 16") }.joinToString(" · ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            LabSection.FORMATS -> {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text("Codec & Container Compatibility Matrix", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Honest capability registry distinguishing bundled decoders from unbundled NDK libraries.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(AudioRegistry.FORMATS, key = { it.formatName }) { fmt ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(fmt.formatName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                CompatibilityBadge(fmt.status)
                            }
                            Text(
                                "${fmt.category} · ${fmt.containerType} · Decoder: ${fmt.decoder.shortName} · ${fmt.maxCapability}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(fmt.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        }
        }
    }
    }
}
