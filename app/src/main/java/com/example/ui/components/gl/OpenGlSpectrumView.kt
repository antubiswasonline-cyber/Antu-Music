package com.example.ui.components.gl

import android.app.ActivityManager
import android.content.Context
import android.graphics.Outline
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewOutlineProvider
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
 * Lifecycle-aware Jetpack Compose wrapper around the hardware-accelerated OpenGL ES 3.0
 * GLSurfaceView (with automatic ES 2.0 fallback) displaying real-time FFT Bars, Waterfall
 * spectrogram, or LED Peak Meter. Gracefully falls back to [LiveSpectrumCanvas] on legacy
 * environments without GLES 2.0 support.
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

    val glEsVersion = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
    }
    val supportsGlEs3 = glEsVersion >= 0x30000
    val supportsGlEs2 = glEsVersion >= 0x20000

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
    val viewHolder = remember {
        object {
            var view: GLSurfaceView? = null
            var isPaused: Boolean = true
            var isDisposed: Boolean = false
            fun resumeIfNeeded() {
                if (isDisposed) return
                val v = view ?: return
                if (isPaused) {
                    isPaused = false
                    runCatching { v.onResume() }
                }
            }
            fun pauseIfNeeded() {
                val v = view ?: return
                if (!isPaused) {
                    isPaused = true
                    runCatching { v.onPause() }
                }
            }
        }
    }

    val renderer = remember(supportsGlEs3) {
        OpenGlSpectrumRenderer(
            bandCount = 40,
            historyRows = 96,
            preferGlEs3 = supportsGlEs3,
            onFpsMeasured = onFpsUpdated?.let { cb ->
                { fps ->
                    if (!viewHolder.isDisposed) {
                        mainHandler.post {
                            if (!viewHolder.isDisposed) {
                                cb(fps)
                            }
                        }
                    }
                }
            }
        )
    }

    // Push latest FFT, stereo telemetry, view mode & theme synchronously without coroutine lag
    SideEffect {
        if (!viewHolder.isDisposed) {
            renderer.setViewMode(mode)
            renderer.setTheme(glTheme)
            renderer.updateAudioFrame(spectrum, peakLeftDb, peakRightDb, rmsLeftDb, rmsRightDb)
        }
    }

    DisposableEffect(lifecycleOwner) {
        viewHolder.isDisposed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewHolder.resumeIfNeeded()
                Lifecycle.Event.ON_PAUSE -> viewHolder.pauseIfNeeded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewHolder.resumeIfNeeded()
        }
        onDispose {
            viewHolder.isDisposed = true
            mainHandler.removeCallbacksAndMessages(null)
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewHolder.pauseIfNeeded()
            viewHolder.view = null
        }
    }

    AndroidView(
        modifier = modifier.clip(RoundedCornerShape(16.dp)),
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(if (supportsGlEs3) 3 else 2)
                preserveEGLContextOnPause = false
                // Opaque RGB888 framebuffer prevents SurfaceFlinger alpha-hole artifacts on hardware GPUs
                runCatching { setEGLConfigChooser(8, 8, 8, 0, 0, 0) }
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val cornerPx = 16f * ctx.resources.displayMetrics.density
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
                        }
                    }
                    clipToOutline = true
                }
                viewHolder.view = this
                viewHolder.isPaused = false
                if (viewHolder.isDisposed || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    viewHolder.pauseIfNeeded()
                }
            }
        },
        update = { view ->
            if (!viewHolder.isDisposed) {
                viewHolder.view = view
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    viewHolder.resumeIfNeeded()
                }
            }
        },
        onRelease = { view ->
            viewHolder.isDisposed = true
            mainHandler.removeCallbacksAndMessages(null)
            viewHolder.pauseIfNeeded()
            runCatching { view.onPause() }
            if (viewHolder.view === view) {
                viewHolder.view = null
            }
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
    nonPcmEngineLabel: String? = null,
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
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
                        .fillMaxSize()
                        .testTag("gl_spectrum_surface")
                )
                if (nonPcmEngineLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "No PCM tap on $nonPcmEngineLabel · switch engine for live FFT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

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
