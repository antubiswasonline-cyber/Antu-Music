package com.example.ui.screens

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.example.audio.service.AntuPlaybackService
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.database.DiagnosticLogEntity
import com.example.core.model.BitDepthEncoding
import com.example.core.model.DsdPlaybackMode
import com.example.core.preferences.AccentPalette
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserSettings
import com.example.core.registry.AudioRegistry
import com.example.ui.components.AnimatedAntuLogo
import com.example.ui.components.AntuMusicWordmark
import com.example.ui.components.FormatBadge
import com.example.ui.theme.CyanGradEnd
import com.example.ui.theme.CyanGradStart
import com.example.ui.theme.GoldGradEnd
import com.example.ui.theme.GoldGradStart
import com.example.ui.theme.RedGradEnd
import com.example.ui.theme.RedGradStart
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.VioletGradEnd
import com.example.ui.theme.VioletGradStart
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: UserSettings,
    logs: List<DiagnosticLogEntity>,
    nativeMixerRateHz: Int,
    nativeFramesPerBuffer: Int,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetAccentPalette: (AccentPalette) -> Unit,
    onSetBitPerfect: (Boolean) -> Unit,
    onSetAutoFallback: (Boolean) -> Unit,
    onSetGapless: (Boolean) -> Unit,
    onSetGestureControls: (Boolean) -> Unit,
    onSetDsdMode: (DsdPlaybackMode) -> Unit,
    onSetBitDepth: (BitDepthEncoding) -> Unit,
    onSetDeveloperMode: (Boolean) -> Unit,
    onShareDiagnostics: () -> Unit,
    onClearLogs: () -> Unit,
    onScanStorage: () -> Unit,
    bottomContentPadding: Dp = 16.dp
) {
    val rt = Runtime.getRuntime()
    val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
    val maxMb = rt.maxMemory() / (1024 * 1024)
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    var showContactDialog by remember { mutableStateOf(false) }
    val primaryEmail = stringResource(R.string.developer_email)
    val devEmails = remember(primaryEmail) { listOf(primaryEmail, "antu.biswas.online@gmail.com") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 860.dp)
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Material You colors, audio pipeline, diagnostics & notices",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 860.dp)
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

        // Appearance & Material You
        item {
            SettingsCard("MATERIAL YOU & APPEARANCE") {
                Text("Theme Mode", style = MaterialTheme.typography.bodyMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        SelectableChipBox(
                            label = mode.label,
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (mode == ThemeMode.DARK) Modifier.testTag("settings_theme_switch")
                                    else Modifier
                                )
                        )
                    }
                }
                SettingToggle(
                    "Dynamic System Colors (Android 12+)",
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                        "Use wallpaper colors instead of custom accent palette"
                    else
                        "Requires Android 12+ (using selected accent palette)",
                    settings.dynamicColor,
                    onSetDynamicColor,
                    "settings_dynamic_color_switch"
                )
                Text("Accent Palette", style = MaterialTheme.typography.bodyMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AccentPalette.entries, key = { it.name }) { palette ->
                        AccentPaletteChip(
                            palette = palette,
                            selected = settings.accentPalette == palette,
                            onClick = { onSetAccentPalette(palette) }
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                SettingToggle(
                    "Gapless Transition Intent",
                    "Minimize gaps between consecutive queue tracks",
                    settings.gaplessEnabled,
                    onSetGapless
                )
                SettingToggle(
                    "Gesture Controls",
                    "Dock, Players, Queue, Home, Library & Audio Lab swipe/tap gestures",
                    settings.gestureControlsEnabled,
                    onSetGestureControls,
                    "settings_gesture_controls_switch"
                )
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = onScanStorage, modifier = Modifier.fillMaxWidth()) {
                    Text("Rescan Device Music Library")
                }
            }
        }

        // Audio Quality & Bit-Perfect
        item {
            SettingsCard("AUDIO QUALITY & BIT-PERFECT") {
                SettingToggle(
                    "Bit-Perfect Mode",
                    "Bypasses DSP, locks unity volume & matches source rate where hardware permits",
                    settings.bitPerfectMode,
                    onSetBitPerfect,
                    "settings_bit_perfect_switch"
                )
                SettingToggle(
                    "Automatic Decoder Fallback",
                    "Retry compatible decoder automatically if preferred decoder fails",
                    settings.autoDecoderFallback,
                    onSetAutoFallback
                )
                Spacer(Modifier.height(6.dp))
                Text("PCM Output Encoding (AudioTrack)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BitDepthEncoding.entries.forEach { enc ->
                    val selected = settings.bitDepthEncoding == enc
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSetBitDepth(enc) }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            enc.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        if (selected) FormatBadge("ACTIVE", accent = SignalEmerald)
                    }
                }
                Spacer(Modifier.height(6.dp))
                val nm = remember(context) { context.getSystemService(NotificationManager::class.java) }
                val notifsEnabled = nm?.areNotificationsEnabled() != false
                val channelBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    nm?.getNotificationChannel(AntuPlaybackService.CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
                val notifStatusOk = notifsEnabled && !channelBlocked
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .testTag("settings_notification_controls_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Media Notification Controls", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (notifStatusOk) "Enabled · Tap to manage shade & lockscreen controls"
                            else "Blocked in system settings · Tap to enable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FormatBadge(
                        if (notifStatusOk) "ON" else "OFF",
                        accent = if (notifStatusOk) SignalEmerald else MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // DSD Playback
        item {
            SettingsCard("DSD AUDIO SYSTEM (DSF / DFF)") {
                DsdPlaybackMode.entries.forEach { mode ->
                    val selected = settings.dsdPlaybackMode == mode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSetDsdMode(mode) }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                mode.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) FormatBadge("SELECTED", accent = SignalCyan)
                        }
                        Text(mode.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Developer & Diagnostics
        item {
            SettingsCard("DEVELOPER & DIAGNOSTIC MODE") {
                SettingToggle(
                    "Enable Developer Diagnostics",
                    "Show live engine logs, memory telemetry, and export tools",
                    settings.developerMode,
                    onSetDeveloperMode,
                    "settings_dev_mode_switch"
                )
                if (settings.developerMode) {
                    Spacer(Modifier.height(6.dp))
                    Text("Device: ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Native Mixer: $nativeMixerRateHz Hz / $nativeFramesPerBuffer frames", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("JVM Heap: $usedMb MB used / $maxMb MB max", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onShareDiagnostics, modifier = Modifier.weight(1f).testTag("export_diagnostics_btn")) {
                            Icon(Icons.Rounded.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Export Report")
                        }
                        OutlinedButton(onClick = onClearLogs) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Clear logs")
                        }
                    }
                }
            }
        }

        if (settings.developerMode && logs.isNotEmpty()) {
            item {
                Text("Recent Engine & Decoder Logs", style = MaterialTheme.typography.titleMedium)
            }
            items(logs.take(25), key = { it.id }) { log ->
                val fmtTime = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestampMs))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 1.dp
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "$fmtTime · [${log.level}] [${log.category}]",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (log.level == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Text(log.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        // Open-Source Licenses (Verified Redistributed Libraries)
        item {
            SettingsCard("OPEN-SOURCE LIBRARIES & LICENSES") {
                Text(
                    "All bundled native audio decoders are dynamically linked (.so) with verified open-source licenses for arm64-v8a, armeabi-v7a, and x86_64.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                AudioRegistry.OPEN_SOURCE_LICENSES.forEach { entry ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${entry.library} ${entry.version}", style = MaterialTheme.typography.titleSmall)
                                FormatBadge(entry.license, accent = MaterialTheme.colorScheme.primary)
                            }
                            Text(
                                entry.notice,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // About Antu Music
        item {
            SettingsCard("ABOUT ANTU MUSIC") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedAntuLogo(size = 56.dp, isPlaying = false)
                    Column {
                        AntuMusicWordmark(
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Black
                            )
                        )
                        Text(
                            "High-Fidelity Multi-Engine Music Player · v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.brand_tagline), style = MaterialTheme.typography.bodyMedium)
                Text("Developer: ${stringResource(R.string.developer_name)}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                devEmails.forEach { email ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email"))
                                runCatching { context.startActivity(intent) }.onFailure {
                                    Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                }
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Email,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = email,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Developer Email", email))
                                    Toast.makeText(context, "Copied: $email", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy $email",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { showContactDialog = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("about_contact_button")
                ) {
                    Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Contact")
                }
            }
        }
    }
    }

    if (showContactDialog) {
        AlertDialog(
            onDismissRequest = { showContactDialog = false },
            title = { Text("Contact Antu Biswas") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose an email address to send a message:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    devEmails.forEach { email ->
                        FilledTonalButton(
                            onClick = {
                                showContactDialog = false
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
                                    putExtra(Intent.EXTRA_SUBJECT, "Antu Music Feedback")
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(email, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContactDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SelectableChipBox(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccentPaletteChip(
    palette: AccentPalette,
    selected: Boolean,
    onClick: () -> Unit
) {
    val gradColors = when (palette) {
        AccentPalette.CRIMSON_RED -> listOf(RedGradStart, RedGradEnd)
        AccentPalette.OCEAN_CYAN -> listOf(CyanGradStart, CyanGradEnd)
        AccentPalette.ROYAL_VIOLET -> listOf(VioletGradStart, VioletGradEnd)
        AccentPalette.AMBER_GOLD -> listOf(GoldGradStart, GoldGradEnd)
    }

    Surface(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("settings_palette_${palette.name.lowercase()}"),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(gradColors))
            )
            Text(
                text = palette.label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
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
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
