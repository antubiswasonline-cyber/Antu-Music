package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.core.preferences.AccentPalette
import com.example.core.preferences.ThemeMode

private val AntuShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AntuAudioTheme(
    darkTheme: Boolean = true,
    themeMode: ThemeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.WHITE,
    dynamicColor: Boolean = false,
    accentPalette: AccentPalette = AccentPalette.CRIMSON_RED,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val resolvedDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.BLACK -> true
        ThemeMode.WHITE -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val pureBlack = themeMode == ThemeMode.BLACK

    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (resolvedDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (pureBlack) {
                base.copy(
                    background = Color.Black,
                    surface = Color(0xFF0A0A0D),
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = Color(0xFF0E0E12),
                    surfaceContainer = Color(0xFF14141A),
                    surfaceContainerHigh = Color(0xFF1C1C24),
                    surfaceContainerHighest = Color(0xFF252530)
                )
            } else base
        }
        resolvedDark -> buildDarkScheme(accentPalette, pureBlack)
        else -> buildLightScheme(accentPalette)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !resolvedDark
            insetsController.isAppearanceLightNavigationBars = !resolvedDark
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AntuTypography,
        shapes = AntuShapes,
        content = content
    )
}

private fun buildDarkScheme(palette: AccentPalette, pureBlack: Boolean): ColorScheme {
    val bg: Color
    val surfLow: Color
    val surf: Color
    val surfHigh: Color
    val surfHighest: Color
    val outlineVar: Color
    val primary: Color
    val onPrimary: Color
    val secondary: Color
    val tertiary: Color
    val primaryContainer: Color
    val onPrimaryContainer: Color
    val secondaryContainer: Color
    val onSecondaryContainer: Color

    // Calm neutral editorial charcoal canvas so artwork and accent typography take center stage
    val editorialBg = if (pureBlack) Color.Black else Color(0xFF0C0C0F)
    val editorialLow = if (pureBlack) Color.Black else Color(0xFF121216)
    val editorialSurf = if (pureBlack) Color(0xFF101014) else Color(0xFF16161B)
    val editorialHigh = Color(0xFF1E1E25)
    val editorialHighest = Color(0xFF282831)
    val editorialHairline = Color(0xFF2C2C36)

    when (palette) {
        AccentPalette.CRIMSON_RED -> {
            bg = editorialBg
            surfLow = editorialLow
            surf = editorialSurf
            surfHigh = editorialHigh
            surfHighest = editorialHighest
            outlineVar = editorialHairline
            primary = Color(0xFFFF2E4C)
            onPrimary = Color(0xFFFFFFFF)
            secondary = Color(0xFFFF6E5A)
            tertiary = Color(0xFFFFA56B)
            primaryContainer = Color(0xFF3E141D)
            onPrimaryContainer = Color(0xFFFFD6DC)
            secondaryContainer = Color(0xFF331B1A)
            onSecondaryContainer = Color(0xFFFFDDD8)
        }
        AccentPalette.OCEAN_CYAN -> {
            bg = editorialBg
            surfLow = editorialLow
            surf = editorialSurf
            surfHigh = editorialHigh
            surfHighest = editorialHighest
            outlineVar = editorialHairline
            primary = Color(0xFF22C7F2)
            onPrimary = Color(0xFF001F2B)
            secondary = Color(0xFF38BDF8)
            tertiary = Color(0xFF2DD4BF)
            primaryContainer = Color(0xFF0B3242)
            onPrimaryContainer = Color(0xFFC2F1FF)
            secondaryContainer = Color(0xFF132A38)
            onSecondaryContainer = Color(0xFFCBEFFF)
        }
        AccentPalette.ROYAL_VIOLET -> {
            bg = editorialBg
            surfLow = editorialLow
            surf = editorialSurf
            surfHigh = editorialHigh
            surfHighest = editorialHighest
            outlineVar = editorialHairline
            primary = Color(0xFFA77BFF)
            onPrimary = Color(0xFF1F004D)
            secondary = Color(0xFFE879F9)
            tertiary = Color(0xFF60A5FA)
            primaryContainer = Color(0xFF2C1B4E)
            onPrimaryContainer = Color(0xFFEDE0FF)
            secondaryContainer = Color(0xFF351B3D)
            onSecondaryContainer = Color(0xFFFAD8FF)
        }
        AccentPalette.AMBER_GOLD -> {
            bg = editorialBg
            surfLow = editorialLow
            surf = editorialSurf
            surfHigh = editorialHigh
            surfHighest = editorialHighest
            outlineVar = editorialHairline
            primary = Color(0xFFFFB72B)
            onPrimary = Color(0xFF2E1B00)
            secondary = Color(0xFFF59E0B)
            tertiary = Color(0xFFFDE047)
            primaryContainer = Color(0xFF3B2809)
            onPrimaryContainer = Color(0xFFFFE5B0)
            secondaryContainer = Color(0xFF35230D)
            onSecondaryContainer = Color(0xFFFFE2BA)
        }
    }

    return darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onPrimary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = Color(0xFF001C26),
        tertiaryContainer = Color(0xFF1C1C24),
        onTertiaryContainer = Color(0xFFE7E7EE),
        background = bg,
        onBackground = InkLight,
        surface = surf,
        onSurface = InkLight,
        surfaceVariant = surfHigh,
        onSurfaceVariant = InkMuted,
        surfaceContainerLowest = if (pureBlack) Color.Black else Color(0xFF08080A),
        surfaceContainerLow = surfLow,
        surfaceContainer = surf,
        surfaceContainerHigh = surfHigh,
        surfaceContainerHighest = surfHighest,
        outline = Color(0xFF4B4B57),
        outlineVariant = outlineVar,
        error = SignalCrimson,
        onError = Color(0xFF33060C),
        errorContainer = Color(0xFF42161C),
        onErrorContainer = SignalCrimson
    )
}

private fun buildLightScheme(palette: AccentPalette): ColorScheme {
    val primary: Color
    val secondary: Color
    val tertiary: Color
    val primaryContainer: Color
    val secondaryContainer: Color
    val onPrimary: Color = Color.White

    when (palette) {
        AccentPalette.CRIMSON_RED -> {
            primary = Color(0xFFD91636)
            secondary = Color(0xFFE14938)
            tertiary = Color(0xFFC85A17)
            primaryContainer = Color(0xFFFFE0E5)
            secondaryContainer = Color(0xFFFFE9E5)
        }
        AccentPalette.OCEAN_CYAN -> {
            primary = Color(0xFF0284C7)
            secondary = Color(0xFF0891B2)
            tertiary = Color(0xFF0D9488)
            primaryContainer = Color(0xFFD6F2FF)
            secondaryContainer = Color(0xFFD7FAFE)
        }
        AccentPalette.ROYAL_VIOLET -> {
            primary = Color(0xFF6D28D9)
            secondary = Color(0xFFA21CAF)
            tertiary = Color(0xFF2563EB)
            primaryContainer = Color(0xFFEDE2FF)
            secondaryContainer = Color(0xFFF6D9FE)
        }
        AccentPalette.AMBER_GOLD -> {
            primary = Color(0xFFB45309)
            secondary = Color(0xFFD97706)
            tertiary = Color(0xFFCA8A04)
            primaryContainer = Color(0xFFFDEBC8)
            secondaryContainer = Color(0xFFFEF5D3)
        }
    }

    return lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = InkDark,
        secondary = secondary,
        onSecondary = onPrimary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = InkDark,
        tertiary = tertiary,
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEDEDF2),
        onTertiaryContainer = InkDark,
        background = Color(0xFFFAFAFC),
        onBackground = InkDark,
        surface = Color(0xFFFFFFFF),
        onSurface = InkDark,
        surfaceVariant = Color(0xFFF1F1F5),
        onSurfaceVariant = InkDarkMuted,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF5F5F8),
        surfaceContainer = Color(0xFFF0F0F4),
        surfaceContainerHigh = Color(0xFFE8E8EE),
        surfaceContainerHighest = Color(0xFFDFDFE7),
        outline = Color(0xFFB8B8C6),
        outlineVariant = Color(0xFFE4E4EC),
        error = Color(0xFFBA1A1A),
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002)
    )
}
