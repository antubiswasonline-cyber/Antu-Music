package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DspPresetItem
import com.example.core.model.DspSettings
import com.example.core.model.EqFrequencies
import com.example.core.model.EqMode
import com.example.core.model.OutputRouteType
import com.example.core.model.ResamplerMethod
import com.example.core.preferences.UserSettings
import com.example.ui.components.FormatBadge
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.SignalAmber
import java.util.Locale

/**
 * Obsidian Studio DSP Mixing Console (Portrait-locked):
 * - Header with Save, Reset & Master Switch
 * - Hairline-bordered Presets, 4-tile Output Route Profile bar, and Equalizer Console
 * - Subtle monospace Signal Chain node strip
 * - Hairline-divided Dynamics/Spatial & Resampling Engine cards
 */
@Composable
fun DspScreen(
    settings: UserSettings,
    presets: List<DspPresetItem>,
    onUpdateDsp: ((DspSettings) -> DspSettings) -> Unit,
    onApplyPreset: (DspPresetItem) -> Unit,
    onSavePreset: (String, String) -> Unit,
    onDeletePreset: (Long) -> Unit,
    onSetResampler: (ResamplerMethod) -> Unit,
    onSetTargetSampleRate: (Int) -> Unit,
    onBindOutputProfile: (OutputRouteType, String?) -> Unit,
    onToggleAutoSwitchProfile: (Boolean) -> Unit,
    bottomContentPadding: Dp = 16.dp
) {
    val dsp = settings.dsp
    var showSaveDialog by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val hairline = cs.outlineVariant.copy(alpha = 0.5f)
    val dspActive = dsp.enabled && !settings.bitPerfectMode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Pinned Studio Header + Save + Reset + Master Switch (Always visible!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DSP Studio",
                    style = MaterialTheme.typography.headlineMedium,
                    color = cs.onBackground,
                    maxLines = 1
                )
                Text(
                    text = "64-bit RBJ biquad · Float32 chain",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { showSaveDialog = true },
                modifier = Modifier.testTag("dsp_save_preset_btn")
            ) {
                Icon(
                    Icons.Rounded.BookmarkAdd,
                    contentDescription = "Save preset",
                    tint = cs.primary,
                    modifier = Modifier.size(21.dp)
                )
            }
            IconButton(
                onClick = {
                    onUpdateDsp {
                        DspSettings(enabled = it.enabled, eqMode = it.eqMode, activePresetName = "Flat Reference")
                    }
                }
            ) {
                Icon(
                    Icons.Rounded.RestartAlt,
                    contentDescription = "Reset DSP flat",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
            Switch(
                checked = dspActive,
                enabled = !settings.bitPerfectMode,
                onCheckedChange = { checked -> onUpdateDsp { it.copy(enabled = checked) } },
                modifier = Modifier.testTag("dsp_master_switch")
            )
        }

        HorizontalDivider(thickness = 0.75.dp, color = cs.outlineVariant.copy(alpha = 0.4f))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

        // Bit-Perfect bypass banner
        if (settings.bitPerfectMode) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = SignalAmber.copy(alpha = 0.1f),
                    border = BorderStroke(0.75.dp, SignalAmber.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = SignalAmber, modifier = Modifier.size(18.dp))
                        Text(
                            "Bit-Perfect Mode is active — DSP and resampling are bypassed to preserve raw PCM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurface
                        )
                    }
                }
            }
        }

        // 2. Presets Carousel
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "PRESETS",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(presets, key = { _, p -> p.id }) { _, preset ->
                        val active = dsp.activePresetName == preset.name
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onApplyPreset(preset) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) cs.primary.copy(alpha = 0.12f) else cs.surfaceContainerLow,
                            border = BorderStroke(
                                if (active) 1.dp else 0.75.dp,
                                if (active) cs.primary.copy(alpha = 0.8f) else hairline
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 13.dp, end = if (!preset.isBuiltIn) 2.dp else 13.dp, top = 9.dp, bottom = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        preset.name,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (active) cs.primary else cs.onSurface
                                    )
                                    Text(
                                        "${preset.eqMode.label} · ${String.format(Locale.US, "%+.1f", preset.preampDb)} dB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                                if (!preset.isBuiltIn) {
                                    IconButton(onClick = { onDeletePreset(preset.id) }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Delete preset",
                                            tint = if (active) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Output Route Profiles 4-tile bar
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, hairline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Output Route Profiles",
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onSurface
                            )
                            Text(
                                "Tap a route to bind \"${dsp.activePresetName}\"",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoSwitchOutputProfile,
                            onCheckedChange = onToggleAutoSwitchProfile,
                            modifier = Modifier.testTag("dsp_auto_profile_switch")
                        )
                    }
                    val routes = listOf(
                        OutputRouteType.SPEAKER to Icons.Rounded.Speaker,
                        OutputRouteType.WIRED to Icons.Rounded.Headphones,
                        OutputRouteType.USB_DAC to Icons.Rounded.Usb,
                        OutputRouteType.BLUETOOTH to Icons.Rounded.BluetoothAudio
                    )
                    routes.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (route, icon) ->
                                val linkedPreset = settings.outputDspProfiles[route]
                                val isLinked = !linkedPreset.isNullOrBlank()
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (linkedPreset == dsp.activePresetName) {
                                                onBindOutputProfile(route, null)
                                            } else {
                                                onBindOutputProfile(route, dsp.activePresetName)
                                            }
                                        }
                                        .testTag("dsp_profile_${route.name.lowercase()}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isLinked) cs.primary.copy(alpha = 0.1f) else cs.surfaceContainerHigh,
                                    border = if (isLinked) BorderStroke(0.75.dp, cs.primary.copy(alpha = 0.6f)) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = route.label,
                                            tint = if (isLinked) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                route.label.substringBefore(" /"),
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                                color = if (isLinked) cs.primary else cs.onSurface,
                                                maxLines = 1
                                            )
                                            Text(
                                                linkedPreset ?: "Unlinked",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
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
            }
        }

        // 4. Signal Chain Status Strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val stages = listOf(
                    "PREAMP" to (dsp.enabled && dsp.preampDb != 0f),
                    "HPF" to (dsp.enabled && dsp.highPassEnabled),
                    "BASS" to (dsp.enabled && dsp.bassBoostEnabled && dsp.bassBoostDb > 0.05f),
                    "${dsp.eqMode.label.uppercase()} EQ" to (dsp.enabled && dsp.eqEnabled),
                    "LPF" to (dsp.enabled && dsp.lowPassEnabled),
                    "CROSSFEED" to (dsp.enabled && dsp.crossfeedEnabled),
                    "VIRT" to (dsp.enabled && dsp.virtualizerEnabled && dsp.virtualizerLevel > 0.01f),
                    "WIDTH" to (dsp.enabled && dsp.stereoWidth != 1f),
                    "LIMITER" to (dsp.enabled && dsp.limiterEnabled)
                )
                items(stages) { (name, active) ->
                    val on = active && !settings.bitPerfectMode
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (on) cs.primary.copy(alpha = 0.14f) else cs.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, if (on) cs.primary.copy(alpha = 0.55f) else hairline)
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (on) cs.primary else cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // 5. Equalizer Console Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, hairline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Equalizer Console",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Switch(
                            checked = dsp.eqEnabled,
                            onCheckedChange = { e -> onUpdateDsp { it.copy(eqEnabled = e) } }
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EqMode.entries.forEach { mode ->
                            val selected = dsp.eqMode == mode
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) cs.primary else cs.surfaceContainerHigh)
                                    .clickable { onUpdateDsp { it.copy(eqMode = mode) } }
                                    .padding(horizontal = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    mode.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) cs.onPrimary else cs.onSurfaceVariant
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = hairline)

                    when (dsp.eqMode) {
                        EqMode.PARAMETRIC -> {
                            dsp.parametricBands.forEachIndexed { idx, band ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${band.filterType.label} · ${EqFrequencies.formatFreq(band.frequencyHz)} Hz (Q=${String.format(Locale.US, "%.2f", band.q)})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            String.format(Locale.US, "%+.1f dB", band.gainDb),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFont,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (kotlin.math.abs(band.gainDb) > 0.1f) cs.primary else cs.onSurfaceVariant
                                        )
                                    }
                                    Slider(
                                        value = band.gainDb,
                                        valueRange = -12f..12f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = cs.primary,
                                            activeTrackColor = cs.primary,
                                            inactiveTrackColor = cs.surfaceContainerHighest
                                        ),
                                        onValueChange = { v ->
                                            onUpdateDsp { cur ->
                                                val list = cur.parametricBands.toMutableList()
                                                list[idx] = list[idx].copy(gainDb = v)
                                                cur.copy(parametricBands = list, activePresetName = "Custom")
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        else -> {
                            val freqs = when (dsp.eqMode) {
                                EqMode.BAND_10 -> EqFrequencies.BAND_10
                                EqMode.BAND_20 -> EqFrequencies.BAND_20
                                else -> EqFrequencies.BAND_31
                            }
                            val gains = dsp.currentEqGains()
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                freqs.forEachIndexed { idx, freq ->
                                    val g = gains.getOrElse(idx) { 0f }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            EqFrequencies.formatFreq(freq),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                            color = cs.onSurfaceVariant,
                                            modifier = Modifier.width(42.dp)
                                        )
                                        Slider(
                                            value = g,
                                            valueRange = -12f..12f,
                                            onValueChange = { v ->
                                                onUpdateDsp { cur ->
                                                    when (cur.eqMode) {
                                                        EqMode.BAND_10 -> {
                                                            val m = cur.band10GainsDb.toMutableList()
                                                            if (idx in m.indices) m[idx] = v
                                                            cur.copy(band10GainsDb = m, activePresetName = "Custom")
                                                        }
                                                        EqMode.BAND_20 -> {
                                                            val m = cur.band20GainsDb.toMutableList()
                                                            if (idx in m.indices) m[idx] = v
                                                            cur.copy(band20GainsDb = m, activePresetName = "Custom")
                                                        }
                                                        else -> {
                                                            val m = cur.band31GainsDb.toMutableList()
                                                            if (idx in m.indices) m[idx] = v
                                                            cur.copy(band31GainsDb = m, activePresetName = "Custom")
                                                        }
                                                    }
                                                }
                                            },
                                            colors = SliderDefaults.colors(
                                                thumbColor = cs.primary,
                                                activeTrackColor = cs.primary,
                                                inactiveTrackColor = cs.surfaceContainerHighest
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            String.format(Locale.US, "%+.1f", g),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                            color = if (kotlin.math.abs(g) > 0.1f) cs.primary else cs.onSurfaceVariant,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(42.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Dynamics & Spatial Card (hairline-divided)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, hairline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Dynamics & Spatial",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface
                    )
                    Spacer(Modifier.height(2.dp))

                    LabeledStudioSlider("Preamp Gain", String.format(Locale.US, "%+.1f dB", dsp.preampDb), dsp.preampDb, -12f..6f) { v ->
                        onUpdateDsp { it.copy(preampDb = v) }
                    }
                    LabeledStudioSlider("Stereo Width (M/S)", "${(dsp.stereoWidth * 100).toInt()}%", dsp.stereoWidth, 0f..2f) { v ->
                        onUpdateDsp { it.copy(stereoWidth = v) }
                    }
                    LabeledStudioSlider(
                        "Channel Balance",
                        when {
                            dsp.channelBalance < -0.02f -> "L ${(kotlin.math.abs(dsp.channelBalance) * 100).toInt()}%"
                            dsp.channelBalance > 0.02f -> "R ${(dsp.channelBalance * 100).toInt()}%"
                            else -> "Center"
                        },
                        dsp.channelBalance,
                        -1f..1f
                    ) { v -> onUpdateDsp { it.copy(channelBalance = v) } }

                    HorizontalDivider(color = hairline)

                    DspToggleRow("Bass Boost (Low-Shelf 85 Hz)", "Double-precision RBJ shelf with headroom trim", dsp.bassBoostEnabled) {
                        onUpdateDsp { c -> c.copy(bassBoostEnabled = it) }
                    }
                    if (dsp.bassBoostEnabled) {
                        LabeledStudioSlider("Bass Boost Gain", String.format(Locale.US, "+%.1f dB", dsp.bassBoostDb), dsp.bassBoostDb, 0f..12f) { v ->
                            onUpdateDsp { it.copy(bassBoostDb = v) }
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                    DspToggleRow("Headphone Virtualizer", "7 ms Haas ambience & gentle 4.5 kHz air lift", dsp.virtualizerEnabled) {
                        onUpdateDsp { c -> c.copy(virtualizerEnabled = it) }
                    }
                    if (dsp.virtualizerEnabled) {
                        LabeledStudioSlider("Virtualizer Depth", "${(dsp.virtualizerLevel * 100).toInt()}%", dsp.virtualizerLevel, 0.05f..1.0f) { v ->
                            onUpdateDsp { it.copy(virtualizerLevel = v) }
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                    DspToggleRow("Headphone Crossfeed", "Subtle 300 µs delayed L/R blend", dsp.crossfeedEnabled) {
                        onUpdateDsp { c -> c.copy(crossfeedEnabled = it) }
                    }
                    if (dsp.crossfeedEnabled) {
                        LabeledStudioSlider("Crossfeed Amount", "${(dsp.crossfeedLevel * 100).toInt()}%", dsp.crossfeedLevel, 0.05f..0.7f) { v ->
                            onUpdateDsp { it.copy(crossfeedLevel = v) }
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                    DspToggleRow("High-Pass Filter (HPF)", "Butterworth rumble cut", dsp.highPassEnabled) {
                        onUpdateDsp { c -> c.copy(highPassEnabled = it) }
                    }
                    if (dsp.highPassEnabled) {
                        LabeledStudioSlider("HPF Cutoff", "${dsp.highPassFreqHz.toInt()} Hz", dsp.highPassFreqHz, 20f..250f) { v ->
                            onUpdateDsp { it.copy(highPassFreqHz = v) }
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                    DspToggleRow("Low-Pass Filter (LPF)", "Smooth upper harmonic roll-off", dsp.lowPassEnabled) {
                        onUpdateDsp { c -> c.copy(lowPassEnabled = it) }
                    }
                    if (dsp.lowPassEnabled) {
                        LabeledStudioSlider("LPF Cutoff", "${(dsp.lowPassFreqHz / 1000f).toInt()} kHz", dsp.lowPassFreqHz, 4000f..20000f) { v ->
                            onUpdateDsp { it.copy(lowPassFreqHz = v) }
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                    DspToggleRow("ReplayGain Normalization", "Apply track ReplayGain metadata offset", dsp.replayGainEnabled) {
                        onUpdateDsp { c -> c.copy(replayGainEnabled = it) }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                    DspToggleRow("Soft-Knee Peak Limiter", "Prevents digital clipping at -0.3 dBFS", dsp.limiterEnabled) {
                        onUpdateDsp { c -> c.copy(limiterEnabled = it) }
                    }
                }
            }
        }

        // 7. Resampling Engine Card (hairline-divided)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, hairline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Resampling Engine",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface
                    )
                    Text(
                        "Changes engine output rate without adding genuine hi-res source data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    ResamplerMethod.entries.forEachIndexed { idx, method ->
                        val active = settings.resamplerMethod == method
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) cs.primary.copy(alpha = 0.1f) else cs.surfaceContainerLow)
                                .clickable { onSetResampler(method) }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                method.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) cs.primary else cs.onSurface,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            FormatBadge(method.qualityTag, accent = if (active) cs.primary else cs.onSurfaceVariant)
                        }
                        if (idx < ResamplerMethod.entries.lastIndex) {
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        }
                    }

                    if (settings.resamplerMethod != ResamplerMethod.NONE) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "TARGET OUTPUT SAMPLE RATE",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            color = cs.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val rates = listOf(0 to "Source", 44100 to "44.1k", 48000 to "48k", 88200 to "88.2k", 96000 to "96k", 176400 to "176.4k", 192000 to "192k")
                            items(rates) { (hz, label) ->
                                val selected = settings.targetSampleRateHz == hz
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) cs.primary else cs.surfaceContainerHigh)
                                        .clickable { onSetTargetSampleRate(hz) }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) cs.onPrimary else cs.onSurfaceVariant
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

    if (showSaveDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save DSP Preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Preset Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Notes (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSavePreset(name, desc)
                    showSaveDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LabeledStudioSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
            Text(
                valueText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.SemiBold
                ),
                color = cs.primary
            )
        }
        Slider(
            value = value,
            valueRange = range,
            onValueChange = onChange,
            colors = SliderDefaults.colors(
                thumbColor = cs.primary,
                activeTrackColor = cs.primary,
                inactiveTrackColor = cs.surfaceContainerHighest
            )
        )
    }
}

@Composable
private fun DspToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
