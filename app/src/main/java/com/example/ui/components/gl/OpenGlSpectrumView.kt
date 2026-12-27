package com.example.ui.components.gl

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.LiveSpectrumCanvas
import com.example.ui.components.formatSampleRate
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import java.util.Locale

/**
 * Lifecycle-aware Jetpack Compose wrapper around the original hardware-accelerated OpenGL ES 2.0
 * GLSurfaceView displaying real-time FFT Bars, Waterfall spectrogram, or LED Peak Meter.
 * Gracefully falls back to [LiveSpectrumCanvas] on environments without GLES 2.0 support.
 */
@Composable
fun OpenGlSpectrumView(
    spectrum: FloatArray,
    mode: SpectrumViewMode,
    peakLeftDb: Float,
    peakRightDb: Float,
    rmsLeftDb: Float,
    rmsRightDb: Float,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onFpsUpdated: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cs = MaterialTheme.colorScheme

    val supportsGlEs2 = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x20000
    }

    if (!supportsGlEs2) {
        LiveSpectrumCanvas(magnitudes = spectrum, modifier = modifier)
        return
    }

    val glTheme = remember(backgroundColor, cs) {
        GlSpectrumTheme.fromColors(
            background = backgroundColor,
            onSurface = cs.onSurface,
            primary = cs.primary,
            secondary = cs.secondary,
            tertiary = cs.tertiary,
            emerald = SignalEmerald,
            amber = SignalAmber,
            crimson = SignalCrimson
        )
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val renderer = remember {
        OpenGlSpectrumRenderer(
            bandCount = 40,
            historyRows = 96,
            onFpsMeasured = onFpsUpdated?.let { cb ->
                { fps -> mainHandler.post { cb(fps) } }
            }
        )
    }

    // Push latest FFT & stereo telemetry directly into the renderer without coroutine lag
    SideEffect {
        renderer.updateAudioFrame(spectrum, peakLeftDb, peakRightDb, rmsLeftDb, rmsRightDb)
    }
    LaunchedEffect(mode) {
        renderer.setViewMode(mode)
    }
    LaunchedEffect(glTheme) {
        renderer.setTheme(glTheme)
    }

    val viewHolder = remember { object { var view: GLSurfaceView? = null } }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { viewHolder.view?.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { viewHolder.view?.onPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { viewHolder.view?.onPause() }
            viewHolder.view = null
        }
    }

    AndroidView(
        modifier = modifier.clip(RoundedCornerShape(16.dp)),
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                preserveEGLContextOnPause = true
                setEGLConfigChooser(8, 8, 8, 8, 0, 0)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                viewHolder.view = this
            }
        },
        update = { view ->
            viewHolder.view = view
        }
    )
}

/**
 * Full studio OpenGL FFT Spectrum Analyzer panel with live FPS indicator, peak dB readout,
 * frequency/scale legend, and a tactile 3-way switcher (Bars | Waterfall | Peak Meter).
 */
@Composable
fun OpenGlSpectrumAnalyzerPanel(
    spectrum: FloatArray,
    mode: SpectrumViewMode,
    onModeChange: (SpectrumViewMode) -> Unit,
    peakLeftDb: Float,
    peakRightDb: Float,
    rmsLeftDb: Float,
    rmsRightDb: Float,
    sampleRateHz: Int,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow
    var liveFps by remember { mutableIntStateOf(60) }
    val maxPeakDb = maxOf(peakLeftDb, peakRightDb)
    val peakText = if (maxPeakDb <= -90f) "-∞ dB" else String.format(Locale.US, "%+.1f dB", maxPeakDb)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(30.dp),
        color = surfaceBg,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 10.dp else 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .padding(end = 7.dp)
                            .width(8.dp)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(if (maxPeakDb > -55f) SignalEmerald else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    )
                    Text(
                        text = when (mode) {
                            SpectrumViewMode.BARS -> "GL 40-BAND FFT"
                            SpectrumViewMode.WATERFALL -> "GL SPECTROGRAM"
                            SpectrumViewMode.PEAK_METER -> "GL PEAK METER"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "$liveFps FPS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("gl_spectrum_fps")
                        )
                    }
                }
                Text(
                    text = if (mode == SpectrumViewMode.PEAK_METER) peakText else formatSampleRate(sampleRateHz),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = if (mode == SpectrumViewMode.PEAK_METER && maxPeakDb >= -1.0f) {
                        SignalCrimson
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(if (compact) 6.dp else 8.dp))

            OpenGlSpectrumView(
                spectrum = spectrum,
                mode = mode,
                peakLeftDb = peakLeftDb,
                peakRightDb = peakRightDb,
                rmsLeftDb = rmsLeftDb,
                rmsRightDb = rmsRightDb,
                backgroundColor = surfaceBg,
                onFpsUpdated = { fps -> liveFps = fps },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("gl_spectrum_surface")
            )

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "20Hz",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Text(
                    "250Hz",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Text(
                    "1kHz",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Text(
                    "6kHz",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Text(
                    if (mode == SpectrumViewMode.PEAK_METER) "L · R" else "20kHz",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }

            Spacer(Modifier.height(4.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SpectrumViewMode.entries.forEach { entry ->
                        val selected = entry == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable { onModeChange(entry) }
                                .testTag("gl_mode_${entry.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
