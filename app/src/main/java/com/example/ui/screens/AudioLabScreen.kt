package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald

private enum class LabSection(
    val label: String,
    val icon: ImageVector
) {
    ENGINES("Engines", Icons.Rounded.Memory),
    DECODERS("Codecs", Icons.Rounded.Tune),
    SIGNALS("Signals", Icons.Rounded.Waves),
    OUTPUTS("Out", Icons.Rounded.Usb),
    FORMATS("Matrix", Icons.Rounded.Layers)
}

/**
 * Obsidian Studio Instrumentation Deck (Portrait-locked):
 * - Header with Re-probe & Export icon actions on the right
 * - Hairline-bordered Live Signal Monitor bezel
 *   (ALL visualizations — OpenGlSpectrumView, LiveWaveformCanvas, DbMeterBar — UNCHANGED!)
 * - Crisp underlined 5-tab navigation strip
 * - Precision hairline-bordered Engine / Codec / Output / Format spec cards & Signal list
 */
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
    bottomContentPadding: Dp = 16.dp
) {
    var activeSection by remember { mutableStateOf(LabSection.ENGINES) }
    var labFps by remember { mutableIntStateOf(60) }
    val selectedSpectrumMode = remember(spectrumViewMode) { SpectrumViewMode.fromId(spectrumViewMode) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    val cs = MaterialTheme.colorScheme
    val hairline = cs.outlineVariant.copy(alpha = 0.5f)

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
    } else Modifier

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Pinned Studio Header with Re-probe & Export actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(labSwipeModifier)
                .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Audio Lab",
                    style = MaterialTheme.typography.headlineMedium,
                    color = cs.onBackground,
                    maxLines = 1
                )
                Text(
                    text = "Engines, codecs & live signal telemetry",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onReprobeEngines,
                modifier = Modifier.testTag("lab_reprobe_engines_btn")
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = "Re-probe audio engines",
                    tint = cs.primary,
                    modifier = Modifier.size(21.dp)
                )
            }
            IconButton(
                onClick = onShareDiagnostics,
                modifier = Modifier.testTag("lab_export_report_btn")
            ) {
                Icon(
                    Icons.Rounded.Share,
                    contentDescription = "Export diagnostic report",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = hairline)

        // 2. Ultra-Compact Live Signal Monitor Bezel (keeps OpenGL + Waveform visualizations!)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            shape = RoundedCornerShape(14.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(0.75.dp, hairline)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = "MONITOR",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                fontSize = 10.sp
                            ),
                            color = cs.primary,
                            maxLines = 1
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(cs.surfaceContainerHigh)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "$labFps FPS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFont,
                                    fontSize = 9.sp
                                ),
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.testTag("lab_gl_fps")
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    BitPerfectBadge(playbackState.telemetry.bitPerfectReport.status)
                }

                val activeEngine = playbackState.telemetry.activeEngine
                val nonPcmLabel = if (playbackState.isPlaying &&
                    (activeEngine == AudioEngineId.PLATFORM_MEDIA || activeEngine == AudioEngineId.LIBVLC_BACKEND)
                ) activeEngine.shortName else null

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!suspendGlSurface) {
                            OpenGlSpectrumView(
                                spectrum = spectrum,
                                mode = selectedSpectrumMode,
                                peakLeftDb = playbackState.telemetry.peakLeftDb,
                                peakRightDb = playbackState.telemetry.peakRightDb,
                                rmsLeftDb = playbackState.telemetry.rmsLeftDb,
                                rmsRightDb = playbackState.telemetry.rmsRightDb,
                                backgroundColor = cs.surfaceContainerLow,
                                onFpsUpdated = { fps -> labFps = fps },
                                modifier = Modifier
                                    .weight(1.35f)
                                    .fillMaxSize()
                                    .testTag("lab_gl_spectrum")
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1.35f)
                                    .fillMaxSize()
                                    .background(cs.surfaceContainerLow, RoundedCornerShape(10.dp))
                            )
                        }
                        LiveWaveformCanvas(waveform, modifier = Modifier.weight(0.65f).fillMaxSize())
                    }
                    if (nonPcmLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.surfaceContainerHighest.copy(alpha = 0.94f),
                            border = BorderStroke(0.75.dp, hairline)
                        ) {
                            Text(
                                text = "No PCM tap on $nonPcmLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Side-by-side slim L/R meters + inline mode pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DbMeterBar("L", playbackState.telemetry.peakLeftDb, playbackState.telemetry.rmsLeftDb, modifier = Modifier.weight(1f))
                    DbMeterBar("R", playbackState.telemetry.peakRightDb, playbackState.telemetry.rmsRightDb, modifier = Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpectrumViewMode.entries.forEach { entry ->
                            val selected = entry == selectedSpectrumMode
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSpectrumViewModeChange(entry.id) }
                                    .testTag("lab_gl_mode_${entry.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 42.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) cs.primary else cs.surfaceContainerHigh)
                                        .padding(horizontal = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        entry.shortLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${playbackState.telemetry.bufferFrames}f · XR:${playbackState.telemetry.underrunCount}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 9.5.sp
                            ),
                            color = if (playbackState.telemetry.underrunCount > 0) SignalCrimson else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = formatSampleRate(nativeMixerRateHz).replace(" Hz", ""),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = cs.primary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        // 3. Crisp Underlined Tab Navigation Bar
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                LabSection.entries.forEach { sec ->
                    val selected = activeSection == sec
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clickable { activeSection = sec }
                            .testTag("lab_tab_${sec.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = sec.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) cs.primary else cs.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                .background(if (selected) cs.primary else Color.Transparent)
                        )
                    }
                }
            }
            HorizontalDivider(color = hairline)
        }

        // 4. Section Body
        AnimatedContent(
            targetState = activeSection,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
            label = "lab_section_content",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(labSwipeModifier)
        ) { currentSection ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (currentSection) {
                    LabSection.ENGINES -> {
                        item {
                            LabStudioCard(
                                selected = settings.preferredEngine == AudioEngineId.AUTO,
                                onClick = { onSelectEngine(AudioEngineId.AUTO) }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            "Automatic Selection",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            "Prioritizes Oboe / AAudio native when available, with automatic AudioTrack & MediaPlayer fallback.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    if (settings.preferredEngine == AudioEngineId.AUTO) {
                                        Spacer(Modifier.width(8.dp))
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = cs.primary, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        itemsIndexed(AudioRegistry.ENGINES, key = { _, e -> e.id.name }) { _, eng ->
                            val selected = settings.preferredEngine == eng.id
                            val runtime = engineStatuses[eng.id]
                            val runtimeStatus = runtime?.status ?: if (eng.id.isAvailable) EngineRuntimeStatus.AVAILABLE else EngineRuntimeStatus.NOT_INSTALLED
                            val canSelect = runtime?.isAvailable ?: eng.id.isAvailable
                            LabStudioCard(
                                selected = selected,
                                enabled = canSelect,
                                onClick = { onSelectEngine(eng.id) }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            eng.id.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        EngineRuntimeBadge(runtimeStatus)
                                    }
                                    Text(
                                        eng.apiBackend,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary
                                    )
                                    if (runtime != null) {
                                        Text(
                                            runtime.detail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (runtime.lastError != null) SignalCrimson else cs.onSurfaceVariant
                                        )
                                    }
                                    Text(eng.notes, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    Text(
                                        "Encodings: ${eng.supportedEncodings.joinToString(" · ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                    val testResult = engineTestResults[eng.id]
                                    if (testResult != null) {
                                        Text(
                                            testResult.summary,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (testResult.passed) SignalEmerald else SignalCrimson
                                        )
                                    }
                                    if (canSelect) {
                                        val isTesting = testingEngineId == eng.id
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            FilledTonalButton(
                                                enabled = testingEngineId == null,
                                                onClick = { onRunEngineTest(eng.id) },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = if (selected) cs.primary else cs.surfaceContainerHigh,
                                                    contentColor = if (selected) cs.onPrimary else cs.onSurface
                                                ),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("lab_test_${eng.id.name.lowercase()}")
                                            ) {
                                                if (isTesting) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Testing…")
                                                } else {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Run Test", fontWeight = FontWeight.SemiBold)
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
                            LabStudioCard(
                                selected = settings.preferredDecoder == AudioDecoderId.AUTO,
                                onClick = { onSelectDecoder(AudioDecoderId.AUTO) }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text("Automatic Optimal Decoder", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                        Text(
                                            "Routes FLAC→libFLAC, WAV/AIFF/CAF/W64→libsndfile, WV→WavPack, APE→Monkey's Audio, MOD/XM/S3M/IT→libopenmpt, with MediaCodec & FFmpeg fallback.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    if (settings.preferredDecoder == AudioDecoderId.AUTO) {
                                        Spacer(Modifier.width(8.dp))
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = cs.primary, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                        itemsIndexed(AudioRegistry.DECODERS, key = { _, d -> d.id.name }) { _, dec ->
                            val selected = settings.preferredDecoder == dec.id
                            val runtimeAvailable = remember(dec.id) { AudioRegistry.isDecoderBundled(dec.id) }
                            val displayStatus = remember(dec.id) { AudioRegistry.resolveDecoderRuntimeStatus(dec) }
                            val liveVersion = remember(dec.id) { AudioRegistry.resolveDecoderVersion(dec) }
                            LabStudioCard(
                                selected = selected,
                                enabled = runtimeAvailable,
                                onClick = { onSelectDecoder(dec.id) }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            dec.id.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        CompatibilityBadge(displayStatus)
                                    }
                                    Text(
                                        "v$liveVersion · ${dec.license}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary
                                    )
                                    Text(
                                        "Formats: ${dec.supportedFormats.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                    Text(dec.notes, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    LabSection.SIGNALS -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(0.75.dp, hairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    ReferenceSignals.ALL.forEachIndexed { idx, sig ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onPlayTestSignal(sig) }
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                                .testTag("lab_signal_${sig.id}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(cs.primary.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.GraphicEq,
                                                    contentDescription = "Play ${sig.title}",
                                                    tint = cs.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    sig.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = cs.onSurface,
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
                                            FormatBadge(
                                                "${sig.bitDepth}/${sig.sampleRateHz / 1000}k",
                                                accent = cs.primary
                                            )
                                        }
                                        if (idx < ReferenceSignals.ALL.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 66.dp),
                                                color = cs.outlineVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LabSection.OUTPUTS -> {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "USB DAC & Output Devices",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface
                                )
                                IconButton(onClick = onRefreshOutputs) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh devices", tint = cs.primary)
                                }
                            }
                        }
                        if (usbDevices.isNotEmpty()) {
                            items(usbDevices, key = { it.deviceId }) { usb ->
                                LabStudioCard(selected = usb.hasPermission, enabled = false, onClick = {}) {
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.Usb, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "${usb.manufacturerName} · ${usb.productName}",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = cs.onSurface
                                            )
                                        }
                                        Text(
                                            "VID:PID ${usb.vendorId.toString(16).uppercase()}:${usb.productId.toString(16).uppercase()} · USB ${usb.usbVersion} · AudioClass=${usb.isAudioClass}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                        if (!usb.hasPermission) {
                                            Spacer(Modifier.height(4.dp))
                                            Button(
                                                onClick = { onRequestUsbPermission(usb.deviceId) },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("Request USB Permission", fontWeight = FontWeight.Bold)
                                            }
                                        } else {
                                            FormatBadge("USB PERMISSION GRANTED", accent = SignalEmerald)
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                LabStudioCard(selected = false, enabled = false, onClick = {}) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Usb, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            "No external USB DAC detected. Connect a USB Audio Class device to inspect hardware capabilities.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        itemsIndexed(outputDevices, key = { _, d -> d.id }) { _, dev ->
                            val selected = settings.preferredOutputDeviceId == dev.id
                            LabStudioCard(
                                selected = selected,
                                onClick = { onSelectOutputDevice(dev.id) }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Rounded.Headphones, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(dev.productName, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                        }
                                        FormatBadge(dev.type.label.uppercase(), accent = cs.primary)
                                    }
                                    Text(
                                        "Rates: ${if (dev.sampleRates.isEmpty()) "System Managed" else dev.sampleRates.joinToString { "${it / 1000.0}k" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                    Text(
                                        "Encodings: ${dev.encodings.ifEmpty { listOf("PCM 16") }.joinToString(" · ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    LabSection.FORMATS -> {
                        itemsIndexed(AudioRegistry.FORMATS, key = { _, f -> f.formatName }) { _, fmt ->
                            LabStudioCard(selected = false, enabled = false, onClick = {}) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            fmt.formatName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        CompatibilityBadge(fmt.status)
                                    }
                                    Text(
                                        "${fmt.category} · ${fmt.containerType} · ${fmt.decoder.shortName} · ${fmt.maxCapability}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary
                                    )
                                    Text(fmt.notes, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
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
private fun LabStudioCard(
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = if (selected) cs.primary.copy(alpha = 0.08f) else cs.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) cs.primary.copy(alpha = 0.75f) else cs.outlineVariant.copy(alpha = 0.48f)
        )
    ) {
        Box(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun LabMetricItem(
    label: String,
    value: String,
    isWarning: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.8.sp
            ),
            color = cs.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.SemiBold
            ),
            color = if (isWarning) SignalCrimson else cs.onSurface,
            maxLines = 1
        )
    }
}
