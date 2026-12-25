package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.model.PlaybackState
import com.example.ui.components.BitPerfectBadge
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatSampleRate
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioInfoSheet(
    state: PlaybackState,
    nativeMixerRateHz: Int,
    onDismiss: () -> Unit
) {
    val track = state.currentTrack
    val tel = state.telemetry

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Audio Signal Diagnostics", style = MaterialTheme.typography.headlineSmall)
            BitPerfectBadge(tel.bitPerfectReport.status)

            // SOURCE INFORMATION
            InfoSectionCard("SOURCE INFORMATION") {
                InfoRow("File Name", track?.fileName ?: "—")
                InfoRow("Container", track?.container?.ifBlank { "—" } ?: "—")
                InfoRow("Codec", track?.codec?.ifBlank { "—" } ?: "—")
                InfoRow("Source Rate", formatSampleRate(tel.sourceSampleRateHz))
                InfoRow("Source Bit Depth", if (track?.isDsd == true) "1-bit DSD" else if (tel.sourceBitDepth > 0) "${tel.sourceBitDepth}-bit" else "—")
                InfoRow("Channels", if (tel.sourceChannels > 0) "${tel.sourceChannels} ch" else "—")
                InfoRow("Bitrate", if ((track?.bitrateKbps ?: 0) > 0) "${track?.bitrateKbps} kbps" else "—")
                InfoRow("Duration", formatDuration(state.durationMs))
                InfoRow("File Size", formatFileSize(track?.fileSizeBytes ?: 0L))
            }

            // PROCESSING PIPELINE
            InfoSectionCard("PROCESSING PIPELINE") {
                InfoRow("Selected Decoder", tel.activeDecoder.displayName)
                InfoRow("Implementation", tel.decoderImplementationName)
                InfoRow("Active Engine", tel.activeEngine.displayName)
                InfoRow("DSD Mode", tel.dsdOutputModeLabel)
                InfoRow("DSP Status", if (tel.dspActive) "Active (Float32)" else "Bypassed")
                InfoRow("Resampler", if (tel.resamplerActive) "${tel.resamplerMethod.displayName} → ${formatSampleRate(tel.internalSampleRateHz)}" else "Bypassed (Source Rate)")
                InfoRow("Buffer Size", "${tel.bufferFrames} frames (~${tel.latencyEstimateMs} ms)")
                InfoRow("Underruns", "${tel.underrunCount}")
                InfoRow("Clipped Samples", "${tel.clippedSamples}")
            }

            // OUTPUT HARDWARE
            InfoSectionCard("OUTPUT INFORMATION") {
                InfoRow("Output Device", tel.outputDeviceName)
                InfoRow("Route Type", tel.outputRouteType.label)
                InfoRow("Engine Output Rate", formatSampleRate(tel.outputSampleRateHz))
                InfoRow("Output Encoding", tel.outputBitDepthLabel)
                InfoRow("Android OS Mixer", formatSampleRate(nativeMixerRateHz))
            }

            // BIT-PERFECT AUDIT
            InfoSectionCard("BIT-PERFECT AUDIT") {
                tel.bitPerfectReport.checks.forEach { (label, passed) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (passed) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (passed) SignalEmerald else SignalAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (tel.bitPerfectReport.reasons.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    tel.bitPerfectReport.reasons.forEach { reason ->
                        Text("• $reason", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoSectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
