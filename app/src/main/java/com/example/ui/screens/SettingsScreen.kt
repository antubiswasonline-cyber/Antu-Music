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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.audio.service.AntuPlaybackService
import com.example.core.database.DiagnosticLogEntity
import com.example.core.model.BitDepthEncoding
import com.example.core.model.DsdPlaybackMode
import com.example.core.preferences.AccentPalette
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserSettings
import com.example.core.registry.AudioRegistry
import com.example.ui.components.AnimatedAntuLogo
import com.example.ui.components.FormatBadge
import com.example.ui.theme.CyanGradEnd
import com.example.ui.theme.CyanGradStart
import com.example.ui.theme.GoldGradEnd
import com.example.ui.theme.GoldGradStart
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.RedGradEnd
import com.example.ui.theme.RedGradStart
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.VioletGradEnd
import com.example.ui.theme.VioletGradStart
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Obsidian Studio Preferences & Diagnostics Hub (Portrait-locked):
 * - Clean editorial header
 * - Hairline-divided preference cards with subtle leading icon badges
 * - Segmented Theme Mode bar & circular Accent Palette swatch chips
 * - Audio Quality, DSD Audio, Developer Diagnostics, Licenses, and About card
 */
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
    val cs = MaterialTheme.colorScheme
    val hairline = cs.outlineVariant.copy(alpha = 0.5f)
    val rowDivider = cs.outlineVariant.copy(alpha = 0.3f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Pinned Editorial Header (Always visible!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = cs.onBackground,
                maxLines = 1
            )
            Text(
                text = "Appearance, audio engine, DSD & diagnostics",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        HorizontalDivider(thickness = 0.75.dp, color = cs.outlineVariant.copy(alpha = 0.4f))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

        // 2. Appearance Card
        item {
            SettingsCardGroup(title = "APPEARANCE", icon = Icons.Rounded.Palette) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Segmented Theme Mode bar
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Theme Mode", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cs.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                ThemeMode.entries.forEach { mode ->
                                    val selected = settings.themeMode == mode
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .clickable { onSetThemeMode(mode) }
                                            .then(
                                                if (mode == ThemeMode.DARK) Modifier.testTag("settings_theme_switch")
                                                else Modifier
                                            ),
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (selected) cs.primary else Color.Transparent
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = rowDivider)

                    // Dynamic Color + Accent Swatches
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Dynamic System Colors",
                            subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                                "Match Material You wallpaper tones"
                            else
                                "Requires Android 12+ (using accent palette)",
                            checked = settings.dynamicColor,
                            onCheckedChange = onSetDynamicColor,
                            testTag = "settings_dynamic_color_switch"
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AccentPalette.entries, key = { it.name }) { palette ->
                                AccentPaletteChip(
                                    palette = palette,
                                    selected = settings.accentPalette == palette,
                                    onClick = { onSetAccentPalette(palette) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = rowDivider)

                    SettingsToggleRow(
                        title = "Gapless Transition Intent",
                        subtitle = "Minimize gaps between consecutive queue tracks",
                        checked = settings.gaplessEnabled,
                        onCheckedChange = onSetGapless
                    )

                    HorizontalDivider(color = rowDivider)

                    SettingsToggleRow(
                        title = "Gesture Controls",
                        subtitle = "Swipe and tap gestures across players, Library & Lab",
                        checked = settings.gestureControlsEnabled,
                        onCheckedChange = onSetGestureControls,
                        testTag = "settings_gesture_controls_switch"
                    )
                    if (settings.gestureControlsEnabled) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cs.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Swipe Left/Right: Skip · Swipe Down/Up: Minimize / Queue",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = "Double-tap Center: Play/Pause · Edges: ±10s · Hold: Audio Info",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Audio Quality & Controls Card
        item {
            SettingsCardGroup(title = "AUDIO QUALITY & CONTROLS", icon = Icons.Rounded.HighQuality) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsToggleRow(
                        title = "Bit-Perfect Mode",
                        subtitle = "Bypasses DSP, locks unity volume & matches source rate where supported",
                        checked = settings.bitPerfectMode,
                        onCheckedChange = onSetBitPerfect,
                        testTag = "settings_bit_perfect_switch"
                    )

                    HorizontalDivider(color = rowDivider)

                    SettingsToggleRow(
                        title = "Automatic Decoder Fallback",
                        subtitle = "Retry a compatible decoder if preferred decoder fails",
                        checked = settings.autoDecoderFallback,
                        onCheckedChange = onSetAutoFallback
                    )

                    HorizontalDivider(color = rowDivider)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "PCM Output Encoding (AudioTrack)",
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface
                        )
                        BitDepthEncoding.entries.forEach { enc ->
                            val selected = settings.bitDepthEncoding == enc
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) cs.primary.copy(alpha = 0.1f) else Color.Transparent)
                                    .clickable { onSetBitDepth(enc) }
                                    .padding(horizontal = 10.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    enc.displayName,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) cs.primary else cs.onSurface
                                )
                                if (selected) FormatBadge("ACTIVE", accent = cs.primary)
                            }
                        }
                    }

                    HorizontalDivider(color = rowDivider)

                    val nm = remember(context) { context.getSystemService(NotificationManager::class.java) }
                    val notifsEnabled = nm?.areNotificationsEnabled() != false
                    val channelBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        nm?.getNotificationChannel(AntuPlaybackService.CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
                    val notifStatusOk = notifsEnabled && !channelBlocked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                            .padding(vertical = 6.dp)
                            .testTag("settings_notification_controls_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Media Notification Controls",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface
                            )
                            Text(
                                if (notifStatusOk) "Enabled · Tap to manage shade & lockscreen"
                                else "Blocked in system settings · Tap to enable",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FormatBadge(
                            if (notifStatusOk) "ON" else "OFF",
                            accent = if (notifStatusOk) SignalEmerald else SignalCrimson
                        )
                    }
                }
            }
        }

        // 4. DSD Audio System Card
        item {
            SettingsCardGroup(title = "DSD AUDIO SYSTEM (DSF / DFF)", icon = Icons.Rounded.GraphicEq) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DsdPlaybackMode.entries.forEachIndexed { idx, mode ->
                        val selected = settings.dsdPlaybackMode == mode
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (selected) cs.primary.copy(alpha = 0.08f) else Color.Transparent)
                                .clickable { onSetDsdMode(mode) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    mode.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) cs.primary else cs.onSurface
                                )
                                if (selected) FormatBadge("SELECTED", accent = cs.primary)
                            }
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        if (idx < DsdPlaybackMode.entries.lastIndex) {
                            HorizontalDivider(color = rowDivider)
                        }
                    }
                }
            }
        }

        // 5. Developer & Diagnostics Card
        item {
            SettingsCardGroup(title = "DEVELOPER & DIAGNOSTICS", icon = Icons.Rounded.BugReport) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsToggleRow(
                        title = "Enable Developer Diagnostics",
                        subtitle = "Show live engine logs, heap usage & report export",
                        checked = settings.developerMode,
                        onCheckedChange = onSetDeveloperMode,
                        testTag = "settings_dev_mode_switch"
                    )
                    if (settings.developerMode) {
                        HorizontalDivider(color = rowDivider)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "DEVICE: ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                "MIXER:  $nativeMixerRateHz Hz / $nativeFramesPerBuffer frames",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                "HEAP:   $usedMb MB used / $maxMb MB max",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                color = cs.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onShareDiagnostics,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("export_diagnostics_btn")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export Report", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onClearLogs,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, hairline),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Clear logs")
                            }
                        }
                    }
                }
            }
        }

        if (settings.developerMode && logs.isNotEmpty()) {
            item {
                Text(
                    "RECENT LOGS",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val visibleLogs = logs.take(25)
                        visibleLogs.forEachIndexed { idx, log ->
                            val fmtTime = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestampMs))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (log.level == "ERROR") cs.errorContainer.copy(alpha = 0.3f) else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    "$fmtTime · [${log.level}] [${log.category}]",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFont,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (log.level == "ERROR") SignalCrimson else cs.primary
                                )
                                Text(
                                    log.message,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont),
                                    color = cs.onSurface
                                )
                            }
                            if (idx < visibleLogs.lastIndex) {
                                HorizontalDivider(color = rowDivider)
                            }
                        }
                    }
                }
            }
        }

        // 6. Open-Source Licenses Card
        item {
            SettingsCardGroup(title = "OPEN-SOURCE LICENSES", icon = Icons.Rounded.Policy) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val entries = AudioRegistry.OPEN_SOURCE_LICENSES
                    entries.forEachIndexed { idx, entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${entry.library} ${entry.version}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = cs.onSurface
                                )
                                FormatBadge(entry.license, accent = cs.primary)
                            }
                            Text(entry.notice, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                        if (idx < entries.lastIndex) {
                            HorizontalDivider(color = rowDivider)
                        }
                    }
                }
            }
        }

        // 7. About Antu Music Studio Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, cs.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AnimatedAntuLogo(size = 44.dp, isPlaying = false)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AntuMusic",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface
                            )
                            Text(
                                text = "Built by ${stringResource(R.string.developer_name)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { showContactDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("about_contact_button")
                    ) {
                        Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Contact Developer", fontWeight = FontWeight.SemiBold)
                    }

                    HorizontalDivider(color = rowDivider)

                    devEmails.forEach { email ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email"))
                                    runCatching { context.startActivity(intent) }.onFailure {
                                        Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(start = 4.dp, end = 0.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Email,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                email,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                                color = cs.onSurfaceVariant,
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
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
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
                        color = cs.onSurfaceVariant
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
                            modifier = Modifier.fillMaxWidth().height(48.dp)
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
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("settings_palette_${palette.name.lowercase()}"),
        shape = RoundedCornerShape(50),
        color = if (selected) cs.primary.copy(alpha = 0.14f) else cs.surfaceContainerHigh,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(gradColors))
            )
            Text(
                text = palette.label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) cs.primary else cs.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsCardGroup(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(cs.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.0.sp
                ),
                color = cs.onSurfaceVariant
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.5f))
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
