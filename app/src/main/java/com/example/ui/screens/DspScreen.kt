package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.DspPresetItem
import com.example.core.model.DspSettings
import com.example.core.model.EqFrequencies
import com.example.core.model.EqMode
import com.example.core.model.OutputRouteType
import com.example.core.model.ResamplerMethod
import com.example.core.preferences.UserSettings
import com.example.ui.components.FormatBadge
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import java.util.Locale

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
    bottomContentPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    val dsp = settings.dsp
    var showSaveDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Pinned Header + Master Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 980.dp)
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("DSP Studio", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "64-bit RBJ biquad filters · Float32 signal chain",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showSaveDialog = true }, modifier = Modifier.testTag("dsp_save_preset_btn")) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save preset", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = {
                    onUpdateDsp {
                        DspSettings(enabled = it.enabled, eqMode = it.eqMode, activePresetName = "Flat Reference")
                    }
                }) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset DSP flat")
                }
                Switch(
                    checked = dsp.enabled && !settings.bitPerfectMode,
                    enabled = !settings.bitPerfectMode,
                    onCheckedChange = { checked -> onUpdateDsp { it.copy(enabled = checked) } },
                    modifier = Modifier.testTag("dsp_master_switch")
                )
            }
        }

        // Pinned Signal Chain Preview
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 980.dp)
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("SIGNAL CHAIN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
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
                        FormatBadge(
                            text = name,
                            accent = if (active && !settings.bitPerfectMode) SignalAmber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Internal Scroll Container for presets, profiles, EQ bands, and resampler
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 980.dp)
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Bit-Perfect bypass warning
            if (settings.bitPerfectMode) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        tonalElevation = 2.dp
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = SignalEmerald)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Bit-Perfect Mode is enabled — all DSP & resampling are bypassed to preserve original PCM samples.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

        // Presets carousel
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DSP Presets", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(presets, key = { it.id }) { preset ->
                        val active = dsp.activePresetName == preset.name
                        Surface(
                            modifier = Modifier.clickable { onApplyPreset(preset) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = if (active) 4.dp else 1.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(preset.name, style = MaterialTheme.typography.labelLarge, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                    Text("${preset.eqMode.label} · ${String.format(Locale.US, "%+.1f", preset.preampDb)} dB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (!preset.isBuiltIn) {
                                    IconButton(onClick = { onDeletePreset(preset.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete preset", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Per-Output Route DSP Profiles
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 1.dp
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
                            Text("Output Route Profiles", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tap a route to save \"${dsp.activePresetName}\" or clear it",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(routes, key = { it.first.name }) { (route, icon) ->
                            val linkedPreset = settings.outputDspProfiles[route]
                            val isLinked = !linkedPreset.isNullOrBlank()
                            Surface(
                                modifier = Modifier
                                    .clickable {
                                        if (linkedPreset == dsp.activePresetName) {
                                            onBindOutputProfile(route, null)
                                        } else {
                                            onBindOutputProfile(route, dsp.activePresetName)
                                        }
                                    }
                                    .testTag("dsp_profile_${route.name.lowercase()}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isLinked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = route.label,
                                        tint = if (isLinked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column {
                                        Text(
                                            route.label.substringBefore(" /"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            linkedPreset ?: "Tap to link",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isLinked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Equalizer Mode Switcher & Bank
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Equalizer", style = MaterialTheme.typography.titleMedium)
                        Switch(
                            checked = dsp.eqEnabled,
                            onCheckedChange = { e -> onUpdateDsp { it.copy(eqEnabled = e) } }
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EqMode.entries.forEach { mode ->
                            FilterChip(
                                selected = dsp.eqMode == mode,
                                onClick = { onUpdateDsp { it.copy(eqMode = mode) } },
                                label = { Text(mode.label) },
                                shape = RoundedCornerShape(50),
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }
                    }

                    // Band Sliders
                    when (dsp.eqMode) {
                        EqMode.PARAMETRIC -> {
                            dsp.parametricBands.forEachIndexed { idx, band ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("${band.filterType.label} · ${EqFrequencies.formatFreq(band.frequencyHz)} Hz (Q=${String.format(Locale.US, "%.2f", band.q)})", style = MaterialTheme.typography.labelMedium)
                                        Text(String.format(Locale.US, "%+.1f dB", band.gainDb), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Slider(
                                        value = band.gainDb,
                                        valueRange = -12f..12f,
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
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                                thumbColor = MaterialTheme.colorScheme.primary,
                                                activeTrackColor = MaterialTheme.colorScheme.primary
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            String.format(Locale.US, "%+.1f", g),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (kotlin.math.abs(g) > 0.1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(40.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Spatial, Gain & Protection Controls
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gain, Stage & Dynamics", style = MaterialTheme.typography.titleMedium)

                    LabeledSlider(
                        label = "Preamp Gain",
                        valueText = String.format(Locale.US, "%+.1f dB", dsp.preampDb),
                        value = dsp.preampDb,
                        range = -12f..6f,
                        onChange = { v -> onUpdateDsp { it.copy(preampDb = v) } }
                    )
                    LabeledSlider(
                        label = "Stereo Width (M/S)",
                        valueText = "${(dsp.stereoWidth * 100).toInt()}%",
                        value = dsp.stereoWidth,
                        range = 0f..2f,
                        onChange = { v -> onUpdateDsp { it.copy(stereoWidth = v) } }
                    )
                    LabeledSlider(
                        label = "Channel Balance",
                        valueText = when {
                            dsp.channelBalance < -0.02f -> "L ${(kotlin.math.abs(dsp.channelBalance) * 100).toInt()}%"
                            dsp.channelBalance > 0.02f -> "R ${(dsp.channelBalance * 100).toInt()}%"
                            else -> "Center"
                        },
                        value = dsp.channelBalance,
                        range = -1f..1f,
                        onChange = { v -> onUpdateDsp { it.copy(channelBalance = v) } }
                    )

                    ToggleRow("Bass Boost (Low-Shelf 85 Hz)", "Double-precision RBJ shelf with headroom trim", dsp.bassBoostEnabled) {
                        onUpdateDsp { c -> c.copy(bassBoostEnabled = it) }
                    }
                    if (dsp.bassBoostEnabled) {
                        LabeledSlider("Bass Boost Gain", String.format(Locale.US, "+%.1f dB", dsp.bassBoostDb), dsp.bassBoostDb, 0f..12f) { v ->
                            onUpdateDsp { it.copy(bassBoostDb = v) }
                        }
                    }

                    ToggleRow("Headphone Virtualizer", "7 ms Haas ambience & gentle 4.5 kHz air lift", dsp.virtualizerEnabled) {
                        onUpdateDsp { c -> c.copy(virtualizerEnabled = it) }
                    }
                    if (dsp.virtualizerEnabled) {
                        LabeledSlider("Virtualizer Depth", "${(dsp.virtualizerLevel * 100).toInt()}%", dsp.virtualizerLevel, 0.05f..1.0f) { v ->
                            onUpdateDsp { it.copy(virtualizerLevel = v) }
                        }
                    }

                    ToggleRow("Headphone Crossfeed", "Subtle 300 µs delayed L/R blend", dsp.crossfeedEnabled) {
                        onUpdateDsp { c -> c.copy(crossfeedEnabled = it) }
                    }
                    if (dsp.crossfeedEnabled) {
                        LabeledSlider("Crossfeed Amount", "${(dsp.crossfeedLevel * 100).toInt()}%", dsp.crossfeedLevel, 0.05f..0.7f) { v ->
                            onUpdateDsp { it.copy(crossfeedLevel = v) }
                        }
                    }

                    ToggleRow("High-Pass Filter (HPF)", "Butterworth rumble cut", dsp.highPassEnabled) {
                        onUpdateDsp { c -> c.copy(highPassEnabled = it) }
                    }
                    if (dsp.highPassEnabled) {
                        LabeledSlider("HPF Cutoff", "${dsp.highPassFreqHz.toInt()} Hz", dsp.highPassFreqHz, 20f..250f) { v ->
                            onUpdateDsp { it.copy(highPassFreqHz = v) }
                        }
                    }

                    ToggleRow("Low-Pass Filter (LPF)", "Smooth upper harmonic roll-off", dsp.lowPassEnabled) {
                        onUpdateDsp { c -> c.copy(lowPassEnabled = it) }
                    }
                    if (dsp.lowPassEnabled) {
                        LabeledSlider("LPF Cutoff", "${(dsp.lowPassFreqHz / 1000f).toInt()} kHz", dsp.lowPassFreqHz, 4000f..20000f) { v ->
                            onUpdateDsp { it.copy(lowPassFreqHz = v) }
                        }
                    }

                    ToggleRow("ReplayGain Normalization", "Apply track ReplayGain metadata offset", dsp.replayGainEnabled) {
                        onUpdateDsp { c -> c.copy(replayGainEnabled = it) }
                    }
                    ToggleRow("Soft-Knee Peak Limiter", "Prevents digital clipping at -0.3 dBFS", dsp.limiterEnabled) {
                        onUpdateDsp { c -> c.copy(limiterEnabled = it) }
                    }
                }
            }
        }

        // Resampling Subsystem
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Resampling Engine", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Resampling changes engine output rate and does not create genuine hi-res source audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ResamplerMethod.entries.forEach { method ->
                        val active = settings.resamplerMethod == method
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetResampler(method) }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                method.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            FormatBadge(method.qualityTag, accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (settings.resamplerMethod != ResamplerMethod.NONE) {
                        Text("Target Output Sample Rate", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val rates = listOf(0 to "Source", 44100 to "44.1k", 48000 to "48k", 88200 to "88.2k", 96000 to "96k", 176400 to "176.4k", 192000 to "192k")
                            items(rates) { (hz, label) ->
                                FilterChip(
                                    selected = settings.targetSampleRateHz == hz,
                                    onClick = { onSetTargetSampleRate(hz) },
                                    label = { Text(label) }
                                )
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
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, valueRange = range, onValueChange = onChange)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
