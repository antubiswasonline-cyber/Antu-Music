package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Shared aurora spectrum for animated "Antu" wordmark & live audio visualizers
val AuroraCyan = Color(0xFF38E8D6)
val AuroraViolet = Color(0xFFB197FC)
val AuroraRose = Color(0xFFFF546C)
val AuroraAmber = Color(0xFFF7B948)
val AuroraEmerald = Color(0xFF34D399)

// Refined semantic audiophile telemetry accents
val SignalEmerald = Color(0xFF34D399)
val SignalCyan = Color(0xFF47D7F5)
val SignalCrimson = Color(0xFFFF2E4D)
val SignalAmber = Color(0xFFF5B84B)

// Legacy compatibility tokens (aligned cleanly to Studio Reference palette)
val VividRed = Color(0xFFFF2E4D)
val VividRedDeep = Color(0xFFD60F36)
val VividRedSoft = Color(0xFFFF8EA0)
val VividRedDarkContainer = Color(0xFF560D1E)
val VividRedLightContainer = Color(0xFFFFDCE2)

val VividGreen = Color(0xFF34D399)
val VividGreenDeep = Color(0xFF0A7F58)
val VividGreenSoft = Color(0xFF86E8C3)
val VividGreenDarkContainer = Color(0xFF0A3829)
val VividGreenLightContainer = Color(0xFFD3F8E9)

val VividBlue = Color(0xFF56A8FF)
val VividBlueDeep = Color(0xFF1A5CC2)
val VividBlueSoft = Color(0xFFA6D0FF)
val VividBlueDarkContainer = Color(0xFF102B52)
val VividBlueLightContainer = Color(0xFFDCEBFF)

val VividOrange = Color(0xFFF28D50)
val VividOrangeDeep = Color(0xFFC95A15)
val VividOrangeSoft = Color(0xFFFFC19A)
val VividOrangeDarkContainer = Color(0xFF4A2309)
val VividOrangeLightContainer = Color(0xFFFFE6D6)

val VividYellow = Color(0xFFF5C04C)
val VividYellowDeep = Color(0xFFA6790A)
val VividYellowSoft = Color(0xFFFFDF94)
val VividYellowDarkContainer = Color(0xFF423209)
val VividYellowLightContainer = Color(0xFFFFF2CF)

val OnVividDark = Color(0xFF0B0E12)
val OnVividLight = Color(0xFFFFFFFF)

val VividSpectrumBrush: Brush = Brush.horizontalGradient(
    colors = listOf(SignalCrimson, SignalAmber, SignalEmerald, SignalCyan)
)

val VividHeroRedOrangeBrush: Brush = Brush.linearGradient(
    colors = listOf(Color(0xFF8E0F2C), Color(0xFFB52B2B))
)

val VividHeroBlueGreenBrush: Brush = Brush.linearGradient(
    colors = listOf(Color(0xFF0F3D5E), Color(0xFF0A5C52))
)

// Accent palette preview swatch gradients (Settings picker)
val RedGradStart = Color(0xFFD60F36)
val RedGradEnd = Color(0xFFFF5974)

val CyanGradStart = Color(0xFF0D7C92)
val CyanGradEnd = Color(0xFF47E5D0)

val VioletGradStart = Color(0xFF6B42D9)
val VioletGradEnd = Color(0xFFCBB8FF)

val GoldGradStart = Color(0xFFB3620B)
val GoldGradEnd = Color(0xFFFCD278)

// Neutral ink tokens
val InkLight = Color(0xFFF2F5F8)
val InkMuted = Color(0xFF94A0B0)
val InkDark = Color(0xFF11151B)
val InkDarkMuted = Color(0xFF566070)
