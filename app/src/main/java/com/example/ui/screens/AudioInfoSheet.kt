package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.PlaybackState
import com.example.ui.components.BitPerfectBadge
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatSampleRate
import com.example.ui.theme.JetBrainsMonoFont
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
    val cs = MaterialTheme.colorScheme
    val hairline = cs.outlineVariant.copy(alpha = 0.5f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = cs.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Path Flow Header Card (SRC → DEC → ENG → OUT)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.75.dp, cs.primary.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Signal Diagnostics",
                                style = MaterialTheme.typography.titleLarge,
                                color = cs.onSurface
                            )
                            Text(
                                track?.title ?: "No active stream",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        BitPerfectBadge(tel.bitPerfectReport.status)
                    }

                    // Signal flow nodes
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PathFlowNode("SRC", formatSampleRate(tel.sourceSampleRateHz))
                        PathFlowArrow()
                        PathFlowNode("DEC", tel.activeDecoder.shortName)
                        PathFlowArrow()
                        PathFlowNode("ENG", tel.activeEngine.shortName)
                        PathFlowArrow()
                        PathFlowNode("OUT", formatSampleRate(tel.outputSampleRateHz))
                    }

                    HorizontalDivider(color = hairline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagStatPill("LATENCY", "${tel.latencyEstimateMs} ms", modifier = Modifier.weight(1f))
                        DiagStatPill("BUFFER", "${tel.bufferFrames}f", modifier = Modifier.weight(1f))
                        DiagStatPill("XRUN", "${tel.underrunCount}", modifier = Modifier.weight(1f))
                    }
                }
            }

            InfoGroupCard("SOURCE INFORMATION") {
                InfoRow("File Name", track?.fileName ?: "—")
                InfoRow("Container", track?.container?.ifBlank { "—" } ?: "—")
                InfoRow("Codec", track?.codec?.ifBlank { "—" } ?: "—")
                InfoRow("Source Rate", formatSampleRate(tel.sourceSampleRateHz))
                InfoRow("Source Bit Depth", if (track?.isDsd == true) "1-bit DSD" else if (tel.sourceBitDepth > 0) "${tel.sourceBitDepth}-bit" else "—")
                InfoRow("Channels", if (tel.sourceChannels > 0) "${tel.sourceChannels} ch" else "—")
                InfoRow("Bitrate", if ((track?.bitrateKbps ?: 0) > 0) "${track?.bitrateKbps} kbps" else "—")
                InfoRow("Duration", formatDuration(state.durationMs))
                InfoRow("File Size", formatFileSize(track?.fileSizeBytes ?: 0L), showDivider = false)
            }

            InfoGroupCard("PROCESSING PIPELINE") {
                InfoRow("Selected Decoder", tel.activeDecoder.displayName)
                InfoRow("Implementation", tel.decoderImplementationName)
                InfoRow("Active Engine", tel.activeEngine.displayName)
                InfoRow("DSD Mode", tel.dsdOutputModeLabel)
                InfoRow("DSP Status", if (tel.dspActive) "Active (Float32)" else "Bypassed")
                InfoRow("Resampler", if (tel.resamplerActive) "${tel.resamplerMethod.displayName} → ${formatSampleRate(tel.internalSampleRateHz)}" else "Bypassed (Source Rate)")
                InfoRow("Buffer Size", "${tel.bufferFrames} frames (~${tel.latencyEstimateMs} ms)")
                InfoRow("Underruns", "${tel.underrunCount}")
                InfoRow("Clipped Samples", "${tel.clippedSamples}", showDivider = false)
            }

            InfoGroupCard("OUTPUT INFORMATION") {
                InfoRow("Output Device", tel.outputDeviceName)
                InfoRow("Route Type", tel.outputRouteType.label)
                InfoRow("Engine Output Rate", formatSampleRate(tel.outputSampleRateHz))
                InfoRow("Output Encoding", tel.outputBitDepthLabel)
                InfoRow("Android OS Mixer", formatSampleRate(nativeMixerRateHz), showDivider = false)
            }

            InfoGroupCard("BIT-PERFECT AUDIT") {
                tel.bitPerfectReport.checks.forEachIndexed { idx, (label, passed) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (passed) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (passed) SignalEmerald else SignalAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
                    }
                    if (idx < tel.bitPerfectReport.checks.lastIndex) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                    }
                }
                if (tel.bitPerfectReport.reasons.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = hairline)
                    Spacer(Modifier.height(6.dp))
                    tel.bitPerfectReport.reasons.forEach { reason ->
                        Text("• $reason", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PathFlowNode(stage: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stage,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                letterSpacing = 0.8.sp
            ),
            color = cs.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFont,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = cs.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun PathFlowArrow() {
    Icon(
        Icons.Rounded.ArrowForward,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.size(12.dp)
    )
}

@Composable
private fun DiagStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
            color = cs.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.SemiBold
            ),
            color = cs.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun InfoGroupCard(title: String, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.0.sp
            ),
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, showDivider: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(
                value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.SemiBold
                ),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showDivider) {
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
        }
    }
}
