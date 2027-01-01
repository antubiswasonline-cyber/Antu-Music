package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import kotlinx.coroutines.delay
import com.example.core.model.BitPerfectStatus
import com.example.core.model.CompatibilityStatus
import com.example.ui.theme.AuroraAmber
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.AuroraEmerald
import com.example.ui.theme.AuroraRose
import com.example.ui.theme.AuroraViolet
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import java.io.File
import java.util.Locale

/**
 * Continuously flowing theme-adaptive gradient text used for the signature "ANTU MUSIC / অন্তু" wordmark.
 */
@Composable
fun AnimatedAntuText(
    text: String = "Antu",
    style: TextStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val infiniteTransition = rememberInfiniteTransition(label = "antu_color_flow")
    val shift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1400f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "antu_gradient_shift"
    )

    val highlight = remember(cs.primary, cs.onPrimaryContainer) {
        lerp(cs.primary, cs.onPrimaryContainer, 0.52f)
    }
    val gradientColors = remember(cs.primary, cs.secondary, cs.tertiary, highlight) {
        listOf(cs.primary, cs.tertiary, highlight, cs.secondary, cs.primary)
    }

    val brush = Brush.linearGradient(
        colors = gradientColors,
        start = Offset(shift, 0f),
        end = Offset(shift + 580f, 150f)
    )

    Text(
        text = text,
        style = style.copy(
            fontWeight = FontWeight.Black,
            brush = brush
        ),
        maxLines = 1,
        softWrap = false,
        modifier = modifier
    )
}

/**
 * Bilingual animated brand wordmark smoothly alternating between bold, large theme-adaptive
 * English ("ANTU MUSIC") and Bangla ("অন্তু").
 */
@Composable
fun AntuMusicWordmark(
    style: TextStyle = MaterialTheme.typography.headlineMedium.copy(
        fontWeight = FontWeight.Black,
        fontSize = 28.sp,
        letterSpacing = (-0.6).sp
    ),
    contentAlignment: Alignment = Alignment.CenterStart,
    modifier: Modifier = Modifier
) {
    var showBangla by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(3200L)
            showBangla = !showBangla
        }
    }

    val baseSp = if (style.fontSize.isSp) style.fontSize.value else 28f
    val fixedSlotHeight = with(LocalDensity.current) { (baseSp * 1.56f).sp.toDp() }

    AnimatedContent(
        targetState = showBangla,
        transitionSpec = {
            ((slideInVertically(
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            ) { fullHeight -> fullHeight / 2 } + fadeIn(tween(420))) togetherWith
                (slideOutVertically(
                    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
                ) { fullHeight -> -fullHeight / 2 } + fadeOut(tween(320))))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = contentAlignment,
        label = "antu_bilingual_wordmark",
        modifier = modifier.height(fixedSlotHeight)
    ) { isBangla ->
        AnimatedAntuText(
            text = if (isBangla) "অন্তু" else "ANTU MUSIC",
            style = style.copy(
                fontWeight = FontWeight.Black,
                fontSize = (if (isBangla) baseSp * 1.16f else baseSp).sp,
                lineHeight = (baseSp * 1.28f).sp,
                letterSpacing = if (isBangla) 0.sp else style.letterSpacing
            )
        )
    }
}

/**
 * Theme-adaptive animated circular Antu Music brand icon rendered live on Canvas:
 * features a bold geometric "A" emblem with 5 animated equalizer soundwave bars,
 * a flowing gradient synced to the active Accent Palette / Material You ColorScheme,
 * and a rotating outer halo ring (energy scales up while audio is playing).
 */
@Composable
fun AnimatedAntuLogo(
    size: Dp = 40.dp,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ringRotation: Float
    val gradPhase: Float
    val wavePhase: Float
    val pulseScale: Float
    val tiltDeg: Float
    if (isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "antu_logo_anim")
        val rot by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "antu_logo_ring_rot"
        )
        val gPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "antu_logo_grad_phase"
        )
        val wPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "antu_logo_wave_phase"
        )
        val pScale by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.055f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "antu_logo_pulse"
        )
        val tilt by infiniteTransition.animateFloat(
            initialValue = -3.0f,
            targetValue = 3.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "antu_logo_tilt"
        )
        ringRotation = rot
        gradPhase = gPhase
        wavePhase = wPhase
        pulseScale = pScale
        tiltDeg = tilt
    } else {
        ringRotation = 0f
        gradPhase = 0.5f
        wavePhase = 0f
        pulseScale = 1f
        tiltDeg = 0f
    }

    val cs = MaterialTheme.colorScheme
    val highlight = remember(cs.primary, cs.onPrimaryContainer) { lerp(cs.primary, cs.onPrimaryContainer, 0.42f) }
    val ringColors = remember(cs.primary, cs.secondary, cs.tertiary, highlight) {
        listOf(cs.primary, cs.secondary, cs.tertiary, highlight, cs.primary)
    }
    val emblemColors = remember(highlight, cs.primary, cs.secondary, cs.tertiary) {
        listOf(highlight, cs.primary, cs.secondary, cs.tertiary)
    }
    val discBg = remember(cs.surfaceContainerLowest, cs.primaryContainer) {
        lerp(cs.surfaceContainerLowest, cs.primaryContainer, 0.24f)
    }
    val aTopPath = remember { Path() }
    val leftLegPath = remember { Path() }
    val rightLegPath = remember { Path() }
    val baseHeights = remember { floatArrayOf(0.11f, 0.21f, 0.28f, 0.19f, 0.10f) }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Rotating outer theme-adaptive gradient ring
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = ringRotation }
        ) {
            val strokePx = (size.toPx() * 0.068f).coerceAtLeast(2.dp.toPx())
            drawCircle(
                brush = Brush.sweepGradient(ringColors),
                radius = (this.size.minDimension - strokePx) / 2f,
                style = Stroke(width = strokePx)
            )
        }

        // Theme-adaptive inner disc + bold animated "A" + soundwave equalizer bars
        Canvas(
            modifier = Modifier
                .size(size * 0.84f)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                    rotationZ = tiltDeg
                }
                .clip(CircleShape)
        ) {
            val w = this.size.width
            val h = this.size.height

            // Soft theme-matched circular backdrop
            drawCircle(color = discBg)

            val shift = (gradPhase - 0.5f) * h * 0.45f
            val emblemBrush = Brush.linearGradient(
                colors = emblemColors,
                start = Offset(w * 0.18f, shift),
                end = Offset(w * 0.82f, h + shift)
            )

            // Crisp geometric uppercase "A" with open center crossbar gap for the soundwave
            val apexHalfW = w * 0.095f
            val topY = h * 0.16f
            val botY = h * 0.83f
            val outerBotHalfW = w * 0.34f
            val gapTopY = h * 0.515f
            val gapBotY = h * 0.575f
            val legThickness = w * 0.145f

            aTopPath.reset()
            aTopPath.moveTo(w * 0.5f - apexHalfW, topY)
            aTopPath.lineTo(w * 0.5f + apexHalfW, topY)
            val tGapTop = (gapTopY - topY) / (botY - topY)
            val rightOuterX = w * 0.5f + apexHalfW + (outerBotHalfW - apexHalfW) * tGapTop
            val leftOuterX = w * 0.5f - apexHalfW - (outerBotHalfW - apexHalfW) * tGapTop
            aTopPath.lineTo(rightOuterX, gapTopY)
            aTopPath.lineTo(rightOuterX - legThickness * 0.92f, gapTopY)
            aTopPath.lineTo(w * 0.5f, h * 0.335f)
            aTopPath.lineTo(leftOuterX + legThickness * 0.92f, gapTopY)
            aTopPath.lineTo(leftOuterX, gapTopY)
            aTopPath.close()
            drawPath(path = aTopPath, brush = emblemBrush)

            // Left lower leg
            val tGapBot = (gapBotY - topY) / (botY - topY)
            val leftOuterBotGapX = w * 0.5f - apexHalfW - (outerBotHalfW - apexHalfW) * tGapBot
            val leftOuterBaseX = w * 0.5f - outerBotHalfW
            leftLegPath.reset()
            leftLegPath.moveTo(leftOuterBotGapX, gapBotY)
            leftLegPath.lineTo(leftOuterBotGapX + legThickness * 0.92f, gapBotY)
            leftLegPath.lineTo(leftOuterBaseX + legThickness * 0.96f, botY)
            leftLegPath.lineTo(leftOuterBaseX, botY)
            leftLegPath.close()
            drawPath(path = leftLegPath, brush = emblemBrush)

            // Right lower leg
            val rightOuterBotGapX = w * 0.5f + apexHalfW + (outerBotHalfW - apexHalfW) * tGapBot
            val rightOuterBaseX = w * 0.5f + outerBotHalfW
            rightLegPath.reset()
            rightLegPath.moveTo(rightOuterBotGapX - legThickness * 0.92f, gapBotY)
            rightLegPath.lineTo(rightOuterBotGapX, gapBotY)
            rightLegPath.lineTo(rightOuterBaseX, botY)
            rightLegPath.lineTo(rightOuterBaseX - legThickness * 0.96f, botY)
            rightLegPath.close()
            drawPath(path = rightLegPath, brush = emblemBrush)

            // 5 live animated soundwave equalizer bars centered inside the "A" crossbar
            val barCount = 5
            val barW = (w * 0.042f).coerceAtLeast(1.8f)
            val barGap = w * 0.025f
            val totalBarsW = barCount * barW + (barCount - 1) * barGap
            val startX = (w - totalBarsW) / 2f
            val centerBarY = (gapTopY + gapBotY) * 0.5f
            val ampFactor = if (isPlaying) 0.42f else 0.0f

            for (i in 0 until barCount) {
                val wave = kotlin.math.sin(wavePhase + i * 1.15f)
                val barH = h * (baseHeights[i] * (1f + wave * ampFactor)).coerceIn(0.06f, 0.34f)
                val bx = startX + i * (barW + barGap)
                drawRoundRect(
                    brush = emblemBrush,
                    topLeft = Offset(bx, centerBarY - barH / 2f),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
    }
}

@Composable
fun FormatBadge(
    text: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.SemiBold,
                color = accent
            ),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun BitPerfectBadge(status: BitPerfectStatus, modifier: Modifier = Modifier) {
    val color = when (status) {
        BitPerfectStatus.VERIFIED -> SignalEmerald
        BitPerfectStatus.DSD_CONVERTED -> SignalCyan
        BitPerfectStatus.DSP_ACTIVE, BitPerfectStatus.RESAMPLING_ACTIVE -> SignalAmber
        BitPerfectStatus.OUTPUT_LIMITATION, BitPerfectStatus.HARDWARE_CONVERSION -> SignalCrimson
        BitPerfectStatus.NOT_VERIFIED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    FormatBadge(text = status.label.uppercase(), accent = color, modifier = modifier)
}

@Composable
fun CompatibilityBadge(status: CompatibilityStatus, modifier: Modifier = Modifier) {
    val color = when (status) {
        CompatibilityStatus.FULLY_SUPPORTED, CompatibilityStatus.BUNDLED -> SignalEmerald
        CompatibilityStatus.PARTIALLY_SUPPORTED -> SignalCyan
        CompatibilityStatus.HARDWARE_DEPENDENT, CompatibilityStatus.EXPERIMENTAL -> SignalAmber
        CompatibilityStatus.NOT_BUNDLED -> MaterialTheme.colorScheme.onSurfaceVariant
        CompatibilityStatus.UNSUPPORTED -> SignalCrimson
    }
    FormatBadge(text = status.label.uppercase(), accent = color, modifier = modifier)
}

@Composable
fun EngineRuntimeBadge(status: com.example.core.model.EngineRuntimeStatus, modifier: Modifier = Modifier) {
    val color = when (status) {
        com.example.core.model.EngineRuntimeStatus.ACTIVE -> SignalEmerald
        com.example.core.model.EngineRuntimeStatus.AVAILABLE -> SignalCyan
        com.example.core.model.EngineRuntimeStatus.INITIALIZING -> SignalAmber
        com.example.core.model.EngineRuntimeStatus.ERROR -> SignalCrimson
        com.example.core.model.EngineRuntimeStatus.UNSUPPORTED -> SignalCrimson
        com.example.core.model.EngineRuntimeStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    FormatBadge(text = status.label.uppercase(), accent = color, modifier = modifier)
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
fun AlbumArtImage(
    artworkPath: String?,
    contentDescription: String,
    size: Dp = 48.dp,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fileExists = artworkPath != null && File(artworkPath).exists()
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
    ) {
        if (fileExists) {
            AsyncImage(
                model = File(artworkPath!!),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            MaterialYouDefaultArtwork(
                contentDescription = contentDescription,
                size = size,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Minimal Material You adaptive default album art featuring a smooth diagonal
 * two-tone gradient backdrop and a bold centered music note, matching the active
 * ColorScheme (Dark, Black, White, System, Dynamic System Colors & Accent Palettes).
 */
@Composable
private fun MaterialYouDefaultArtwork(
    contentDescription: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val isDynamic = cs.secondary != cs.primary
    val topLeftColor = if (isDynamic) {
        lerp(cs.primaryContainer, cs.primary, 0.22f)
    } else {
        lerp(cs.surfaceContainerHighest, cs.primary, 0.24f)
    }
    val bottomRightColor = if (isDynamic) {
        lerp(cs.tertiaryContainer, cs.secondaryContainer, 0.55f)
    } else {
        lerp(cs.primaryContainer, cs.secondaryContainer, 0.65f)
    }
    val noteTint = lerp(cs.onPrimaryContainer, cs.onBackground, 0.20f)

    Box(
        modifier = modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(topLeftColor, bottomRightColor),
                start = Offset.Zero,
                end = Offset.Infinite
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = contentDescription,
            tint = noteTint,
            modifier = Modifier.size((size * 0.48f).coerceIn(22.dp, 136.dp))
        )
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector = Icons.Rounded.GraphicEq,
    title: String,
    message: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(actionText)
                }
            }
        }
    }
}

private class SpectrumBallistics {
    var smoothed = FloatArray(0)
    var peaks = FloatArray(0)

    fun update(input: FloatArray): Pair<FloatArray, FloatArray> {
        val n = input.size
        if (smoothed.size != n) {
            smoothed = FloatArray(n)
            peaks = FloatArray(n)
        }
        for (i in 0 until n) {
            val target = input[i].coerceIn(0f, 1f)
            val prev = smoothed[i]
            // Fast attack on transients, smooth studio decay on fall
            val coeff = if (target > prev) 0.68f else 0.22f
            val next = prev + (target - prev) * coeff
            smoothed[i] = next
            val held = peaks[i] - 0.011f
            peaks[i] = if (next >= held) next else held.coerceAtLeast(0f)
        }
        return smoothed to peaks
    }
}

/**
 * Pro-studio real-time FFT Spectrum Analyzer visualization with exponential
 * attack/decay ballistics, floating peak-hold caps, soft ambient bloom,
 * baseline mirror reflection, and subtle dB reference grid ticks.
 */
@Composable
fun LiveSpectrumCanvas(
    magnitudes: FloatArray,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val gridColor = cs.onSurface.copy(alpha = 0.11f)
    val baselineColor = cs.onSurface.copy(alpha = 0.22f)
    val isDynamic = cs.secondary != cs.primary
    val topColor = if (isDynamic) cs.tertiary else lerp(cs.primary, cs.onPrimaryContainer, 0.42f)
    val midColor = cs.primary
    val bottomColor = if (isDynamic) cs.secondary.copy(alpha = 0.78f) else lerp(cs.primary, cs.primaryContainer, 0.40f)
    val peakCapColor = lerp(topColor, cs.onSurface, 0.28f)
    val ballistics = remember { SpectrumBallistics() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || magnitudes.isEmpty()) return@Canvas

        val showReflection = h >= 84.dp.toPx()
        val baselineY = if (showReflection) h * 0.80f else h * 0.94f
        val mainHeight = baselineY - 4.dp.toPx()
        val reflectionHeight = (h - baselineY - 2.dp.toPx()).coerceAtLeast(0f)

        // Subtle dashed horizontal dB reference grid lines
        val gridSteps = if (showReflection) 4 else 2
        for (i in 1..gridSteps) {
            val y = baselineY - mainHeight * (i.toFloat() / (gridSteps + 0.35f))
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
                pathEffect = dashEffect
            )
        }
        // Crisp baseline horizon rule
        drawLine(
            color = baselineColor,
            start = Offset(0f, baselineY),
            end = Offset(w, baselineY),
            strokeWidth = 1.2f
        )

        val (smoothed, peaks) = ballistics.update(magnitudes)
        val count = smoothed.size
        val gap = (if (w < 220.dp.toPx()) 2.dp else 3.2.dp).toPx()
        val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(2f)
        val barBrush = Brush.verticalGradient(
            colors = listOf(topColor, midColor, bottomColor),
            startY = baselineY - mainHeight,
            endY = baselineY
        )
        val reflBrush = if (showReflection) {
            Brush.verticalGradient(
                colors = listOf(midColor.copy(alpha = 0.24f), Color.Transparent),
                startY = baselineY,
                endY = h
            )
        } else null
        val capH = if (showReflection) 3.dp.toPx() else 2.dp.toPx()
        val capLift = if (showReflection) 4.dp.toPx() else 2.5.dp.toPx()

        for (i in 0 until count) {
            val v = smoothed[i].coerceIn(0f, 1f)
            val p = peaks[i].coerceIn(0f, 1f)
            val barH = (v * mainHeight * 0.95f).coerceAtLeast(2.5f)
            val x = i * (barW + gap)
            val topY = baselineY - barH

            // Soft glow bloom behind energetic bars
            if (showReflection && v > 0.16f) {
                val glowPad = (barW * 0.32f).coerceAtMost(4.dp.toPx())
                drawRoundRect(
                    color = midColor.copy(alpha = (0.10f + 0.12f * v).coerceAtMost(0.24f)),
                    topLeft = Offset(x - glowPad * 0.5f, (topY - 2.dp.toPx()).coerceAtLeast(0f)),
                    size = Size(barW + glowPad, barH + 2.dp.toPx()),
                    cornerRadius = CornerRadius((barW + glowPad) / 2f, (barW + glowPad) / 2f)
                )
            }

            // Main vertical gradient bar
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(x, topY),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )

            // Floating peak-hold cap
            if (p > 0.04f) {
                val peakY = (baselineY - p * mainHeight * 0.95f - capLift).coerceAtLeast(0f)
                drawRoundRect(
                    color = peakCapColor.copy(alpha = (0.45f + 0.55f * p).coerceIn(0f, 1f)),
                    topLeft = Offset(x, peakY),
                    size = Size(barW, capH),
                    cornerRadius = CornerRadius(capH / 2f, capH / 2f)
                )
            }

            // Mirror reflection beneath baseline
            if (reflBrush != null && reflectionHeight > 4f && v > 0.02f) {
                val reflH = (v * reflectionHeight * 0.92f).coerceAtLeast(2f)
                drawRoundRect(
                    brush = reflBrush,
                    topLeft = Offset(x, baselineY + 1.5.dp.toPx()),
                    size = Size(barW, reflH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
    }
}

/**
 * Pro dual-trace PCM Oscilloscope Waveform visualization featuring subtle
 * reticle grid, mirrored translucent area fill, 3-layer phosphor glow, and
 * live positive/negative peak marker dots.
 */
@Composable
fun LiveWaveformCanvas(
    samples: FloatArray,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val centerColor = cs.onSurface.copy(alpha = 0.20f)
    val reticleColor = cs.onSurface.copy(alpha = 0.09f)
    val isDynamic = cs.secondary != cs.primary
    val waveColors = if (isDynamic) {
        listOf(
            lerp(cs.tertiary, cs.primary, 0.25f),
            cs.primary,
            lerp(cs.primary, cs.secondary, 0.45f),
            lerp(cs.secondary, cs.onPrimaryContainer, 0.20f)
        )
    } else {
        val isMono = kotlin.math.abs(cs.primary.red - cs.primary.green) < 0.02f &&
            kotlin.math.abs(cs.primary.green - cs.primary.blue) < 0.02f
        val isCoolTeal = cs.primary.green > cs.primary.red && cs.primary.blue > cs.primary.red
        when {
            isMono -> listOf(
                cs.primary.copy(alpha = 0.65f),
                cs.primary,
                cs.onPrimaryContainer,
                cs.primary.copy(alpha = 0.80f)
            )
            isCoolTeal -> listOf(
                lerp(cs.tertiary, cs.onPrimaryContainer, 0.20f),
                lerp(cs.tertiary, cs.primary, 0.45f),
                cs.primary,
                lerp(cs.primary, cs.onPrimaryContainer, 0.32f)
            )
            else -> listOf(
                lerp(cs.primary, cs.primaryContainer, 0.35f),
                cs.primary,
                lerp(cs.primary, cs.onPrimaryContainer, 0.48f),
                cs.primary
            )
        }
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f) }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || samples.size < 2) return@Canvas

        val showReticle = h >= 84.dp.toPx()
        val midY = h / 2f
        val amp = h * 0.42f

        // Subtle studio oscilloscope reticle grid
        if (showReticle) {
            drawLine(reticleColor, Offset(0f, midY - amp * 0.5f), Offset(w, midY - amp * 0.5f), 1f, pathEffect = dashEffect)
            drawLine(reticleColor, Offset(0f, midY + amp * 0.5f), Offset(w, midY + amp * 0.5f), 1f, pathEffect = dashEffect)
            drawLine(reticleColor, Offset(w * 0.25f, 0f), Offset(w * 0.25f, h), 1f, pathEffect = dashEffect)
            drawLine(reticleColor, Offset(w * 0.50f, 0f), Offset(w * 0.50f, h), 1f, pathEffect = dashEffect)
            drawLine(reticleColor, Offset(w * 0.75f, 0f), Offset(w * 0.75f, h), 1f, pathEffect = dashEffect)
        }
        drawLine(centerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.2f)

        val stepX = w / (samples.size - 1).coerceAtLeast(1)
        val path = Path()
        val fillPath = Path()

        var maxVal = 0f
        var maxIdx = 0
        var minVal = 0f
        var minIdx = 0

        var prevX = 0f
        val firstSample = samples[0].coerceIn(-1f, 1f)
        var prevY = midY - firstSample * amp
        path.moveTo(prevX, prevY)
        fillPath.moveTo(0f, midY)
        fillPath.lineTo(prevX, prevY)

        if (firstSample > maxVal) { maxVal = firstSample; maxIdx = 0 }
        if (firstSample < minVal) { minVal = firstSample; minIdx = 0 }

        for (idx in 1 until samples.size) {
            val s = samples[idx].coerceIn(-1f, 1f)
            if (s > maxVal) { maxVal = s; maxIdx = idx }
            if (s < minVal) { minVal = s; minIdx = idx }
            val currX = idx * stepX
            val currY = midY - s * amp
            val midPx = (prevX + currX) * 0.5f
            val midPy = (prevY + currY) * 0.5f
            path.quadraticTo(prevX, prevY, midPx, midPy)
            fillPath.quadraticTo(prevX, prevY, midPx, midPy)
            prevX = currX
            prevY = currY
        }
        path.lineTo(prevX, prevY)
        fillPath.lineTo(prevX, prevY)
        fillPath.lineTo(w, midY)
        fillPath.close()

        val gradientBrush = Brush.horizontalGradient(waveColors)
        val fillBrush = Brush.verticalGradient(
            colors = listOf(
                cs.primary.copy(alpha = 0.24f),
                cs.primary.copy(alpha = 0.02f),
                (if (isDynamic) cs.secondary else cs.primary).copy(alpha = 0.22f)
            ),
            startY = midY - amp,
            endY = midY + amp
        )

        // Mirrored translucent area fill
        drawPath(path = fillPath, brush = fillBrush)

        // Subtle inverted harmonic shadow trace for extra studio depth
        val shadowPath = Path()
        var spx = 0f
        var spy = midY + firstSample * amp * 0.42f
        shadowPath.moveTo(spx, spy)
        for (idx in 1 until samples.size) {
            val s = samples[idx].coerceIn(-1f, 1f)
            val cx = idx * stepX
            val cy = midY + s * amp * 0.42f
            shadowPath.quadraticTo(spx, spy, (spx + cx) * 0.5f, (spy + cy) * 0.5f)
            spx = cx
            spy = cy
        }
        drawPath(
            path = shadowPath,
            color = (if (isDynamic) cs.tertiary else cs.secondary).copy(alpha = 0.22f),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Outer wide phosphor bloom
        drawPath(
            path = path,
            brush = gradientBrush,
            alpha = 0.16f,
            style = Stroke(width = if (showReticle) 11.dp.toPx() else 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Mid phosphor glow
        drawPath(
            path = path,
            brush = gradientBrush,
            alpha = 0.34f,
            style = Stroke(width = if (showReticle) 5.dp.toPx() else 3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Razor-sharp core trace
        drawPath(
            path = path,
            brush = gradientBrush,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Live peak-amplitude marker dots on full-height scopes
        if (showReticle) {
            if (maxVal > 0.08f) {
                val px = maxIdx * stepX
                val py = midY - maxVal * amp
                drawCircle(color = cs.primary.copy(alpha = 0.30f), radius = 9.dp.toPx(), center = Offset(px, py))
                drawCircle(color = lerp(cs.primary, cs.onSurface, 0.42f), radius = 3.5.dp.toPx(), center = Offset(px, py))
            }
            if (minVal < -0.08f) {
                val nx = minIdx * stepX
                val ny = midY - minVal * amp
                drawCircle(color = (if (isDynamic) cs.secondary else cs.primary).copy(alpha = 0.30f), radius = 9.dp.toPx(), center = Offset(nx, ny))
                drawCircle(color = lerp(if (isDynamic) cs.secondary else cs.primary, cs.onSurface, 0.42f), radius = 3.5.dp.toPx(), center = Offset(nx, ny))
            }
        }
    }
}

/**
 * 360-degree studio radial visualizer combining smoothed FFT bars, orbiting
 * peak-hold dots, a waveform-reactive inner contour ring, rotating harmonic
 * halo, and bass-reactive core disc.
 */
@Composable
fun LiveRadialVisualizerCanvas(
    spectrum: FloatArray,
    waveform: FloatArray,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val isDynamic = cs.secondary != cs.primary
    val outerColor = if (isDynamic) cs.tertiary else lerp(cs.primary, cs.onPrimaryContainer, 0.42f)
    val midColor = cs.primary
    val innerColor = if (isDynamic) cs.secondary else lerp(cs.primary, cs.primaryContainer, 0.45f)
    val ballistics = remember { SpectrumBallistics() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f) }

    val haloAngle: Float
    if (isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "radial_viz_anim")
        val rot by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "radial_halo_rot"
        )
        haloAngle = rot
    } else {
        haloAngle = 0f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val minDim = minOf(w, h)
        if (minDim <= 0f) return@Canvas

        val center = Offset(w / 2f, h / 2f)
        val maxRadius = minDim * 0.46f

        val (smoothed, peaks) = ballistics.update(spectrum)
        if (smoothed.isEmpty()) return@Canvas
        // Bass energy from lowest frequency bands drives subtle breathing pulse
        var bassSum = 0f
        val bassCount = smoothed.size.coerceAtMost(4).coerceAtLeast(1)
        for (i in 0 until bassCount) bassSum += smoothed[i]
        val bassEnergy = (bassSum / bassCount).coerceIn(0f, 1f)

        val baseInnerR = maxRadius * (0.44f + bassEnergy * 0.055f)
        val barMaxLen = maxRadius * 0.48f

        // Ambient layered radial glow behind the disc driven by sub-bass energy
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    midColor.copy(alpha = 0.30f + bassEnergy * 0.24f),
                    outerColor.copy(alpha = 0.10f + bassEnergy * 0.08f),
                    Color.Transparent
                ),
                center = center,
                radius = maxRadius * 1.15f
            ),
            radius = maxRadius * 1.15f,
            center = center
        )

        // Dual counter-rotating harmonic orbital dashed rings
        val outerRingR = baseInnerR + barMaxLen * 0.96f
        val innerOrbitR = baseInnerR * 0.72f
        val ringPath = Path()
        val innerRingPath = Path()
        val ringSteps = 64
        for (i in 0..ringSteps) {
            val rad = Math.toRadians((haloAngle + i * (360.0 / ringSteps)))
            val rx = center.x + (kotlin.math.cos(rad) * outerRingR).toFloat()
            val ry = center.y + (kotlin.math.sin(rad) * outerRingR).toFloat()
            if (i == 0) ringPath.moveTo(rx, ry) else ringPath.lineTo(rx, ry)

            val irad = Math.toRadians((-haloAngle * 1.4f + i * (360.0 / ringSteps)))
            val irx = center.x + (kotlin.math.cos(irad) * innerOrbitR).toFloat()
            val iry = center.y + (kotlin.math.sin(irad) * innerOrbitR).toFloat()
            if (i == 0) innerRingPath.moveTo(irx, iry) else innerRingPath.lineTo(irx, iry)
        }
        drawPath(
            path = ringPath,
            color = outerColor.copy(alpha = 0.20f + bassEnergy * 0.16f),
            style = Stroke(width = 1.2.dp.toPx(), pathEffect = dashEffect)
        )
        drawPath(
            path = innerRingPath,
            color = midColor.copy(alpha = 0.22f),
            style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect)
        )

        // 64-bar 360-degree radial FFT spectrum (symmetrically mirrored for balanced organic stereo field)
        val totalBars = 64
        val srcCount = smoothed.size.coerceAtLeast(1)
        val barStrokeW = (minDim * 0.0115f).coerceIn(1.8.dp.toPx(), 4.8.dp.toPx())
        val sweepBrush = Brush.sweepGradient(
            colors = listOf(outerColor, midColor, innerColor, outerColor, midColor, outerColor),
            center = center
        )

        for (i in 0 until totalBars) {
            val mirrored = if (i < totalBars / 2) i else (totalBars - 1 - i)
            val srcIdx = ((mirrored.toFloat() / (totalBars / 2)) * srcCount).toInt().coerceIn(0, srcCount - 1)
            val v = smoothed[srcIdx].coerceIn(0f, 1f)
            val p = peaks[srcIdx].coerceIn(0f, 1f)

            val angleDeg = -90.0 + i * (360.0 / totalBars)
            val angleRad = Math.toRadians(angleDeg)
            val cosA = kotlin.math.cos(angleRad).toFloat()
            val sinA = kotlin.math.sin(angleRad).toFloat()

            val barLen = (v * barMaxLen * 0.92f).coerceAtLeast(3.dp.toPx())
            val startOff = Offset(center.x + cosA * baseInnerR, center.y + sinA * baseInnerR)
            val endOff = Offset(center.x + cosA * (baseInnerR + barLen), center.y + sinA * (baseInnerR + barLen))

            // Inward harmonic ghost tick
            val innerTick = (v * baseInnerR * 0.20f).coerceAtLeast(1.8.dp.toPx())
            drawLine(
                color = midColor.copy(alpha = 0.28f),
                start = Offset(center.x + cosA * (baseInnerR - innerTick), center.y + sinA * (baseInnerR - innerTick)),
                end = startOff,
                strokeWidth = barStrokeW * 0.65f,
                cap = StrokeCap.Round
            )

            // Soft glow halo on energetic bars
            if (v > 0.22f) {
                drawLine(
                    color = midColor.copy(alpha = 0.16f + 0.14f * v),
                    start = startOff,
                    end = endOff,
                    strokeWidth = barStrokeW * 2.1f,
                    cap = StrokeCap.Round
                )
            }

            // Crisp main radial bar
            drawLine(
                brush = sweepBrush,
                start = startOff,
                end = endOff,
                strokeWidth = barStrokeW,
                cap = StrokeCap.Round
            )

            // Orbiting peak-hold dot
            if (p > 0.05f) {
                val dotR = baseInnerR + p * barMaxLen * 0.92f + 6.dp.toPx()
                drawCircle(
                    color = lerp(outerColor, cs.onSurface, 0.35f).copy(alpha = (0.45f + 0.55f * p).coerceIn(0f, 1f)),
                    radius = (barStrokeW * 0.48f).coerceAtLeast(1.8.dp.toPx()),
                    center = Offset(center.x + cosA * dotR, center.y + sinA * dotR)
                )
            }
        }

        // Waveform-reactive inner contour loop
        if (waveform.size >= 8) {
            val wavePath = Path()
            val loopPoints = 72
            for (i in 0..loopPoints) {
                val idx = ((i % loopPoints).toFloat() / loopPoints * waveform.size).toInt().coerceIn(0, waveform.lastIndex)
                val s = waveform[idx].coerceIn(-1f, 1f)
                val r = baseInnerR * (0.82f + s * 0.16f)
                val rad = Math.toRadians((i.toDouble() / loopPoints) * 360.0)
                val wx = center.x + (kotlin.math.cos(rad) * r).toFloat()
                val wy = center.y + (kotlin.math.sin(rad) * r).toFloat()
                if (i == 0) wavePath.moveTo(wx, wy) else wavePath.lineTo(wx, wy)
            }
            wavePath.close()
            drawPath(
                path = wavePath,
                color = midColor.copy(alpha = 0.28f),
                style = Stroke(width = 4.6.dp.toPx(), join = StrokeJoin.Round)
            )
            drawPath(
                path = wavePath,
                color = lerp(midColor, cs.onSurface, 0.36f),
                style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round)
            )
        }

        // Center bass-reactive core disc
        val coreR = baseInnerR * 0.56f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(midColor.copy(alpha = 0.32f + bassEnergy * 0.20f), cs.surfaceContainerHigh),
                center = center,
                radius = coreR
            ),
            radius = coreR,
            center = center
        )
        drawCircle(
            color = midColor.copy(alpha = 0.55f),
            radius = coreR,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )
        drawCircle(
            color = lerp(outerColor, cs.onSurface, 0.30f),
            radius = (coreR * (0.20f + bassEnergy * 0.10f)).coerceAtLeast(3.dp.toPx()),
            center = center
        )
    }
}

@Composable
fun DbMeterBar(
    label: String,
    peakDb: Float,
    rmsDb: Float,
    modifier: Modifier = Modifier
) {
    val normPeak = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
    val normRms = ((rmsDb + 60f) / 60f).coerceIn(0f, 1f)
    val barColor = when {
        peakDb >= -0.5f -> SignalCrimson
        peakDb >= -6f -> SignalAmber
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(20.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(normPeak)
                    .height(6.dp)
                    .background(barColor.copy(alpha = 0.45f), RoundedCornerShape(50))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(normRms)
                    .height(6.dp)
                    .background(barColor, RoundedCornerShape(50))
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (peakDb <= -90f) "-∞" else String.format(Locale.US, "%+.1f", peakDb),
            style = MaterialTheme.typography.labelSmall,
            color = barColor,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.width(42.dp)
        )
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", min, sec)
}

fun formatSampleRate(hz: Int): String = when {
    hz <= 0 -> "—"
    hz >= 1_000_000 -> String.format(Locale.US, "%.2f MHz", hz / 1_000_000.0)
    hz % 1000 == 0 -> "${hz / 1000} kHz"
    else -> String.format(Locale.US, "%.1f kHz", hz / 1000.0)
}

fun formatFileSize(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
