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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.core.preferences.AccentPalette
import com.example.core.preferences.ThemeMode

/**
 * Crisp precision studio shape scale: balanced modern radii without cartoonish excess.
 */
private val AntuShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun isAntuDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun vividContainer(dark: Color, light: Color): Color = if (isAntuDark()) dark else light

@Composable
fun vividAccentText(vividColor: Color, lightModeDeep: Color): Color =
    if (isAntuDark()) vividColor else lightModeDeep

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
                    surface = Color.Black,
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = Color(0xFF0A0B0D),
                    surfaceContainer = Color(0xFF121417),
                    surfaceContainerHigh = Color(0xFF1A1D22),
                    surfaceContainerHighest = Color(0xFF23272E)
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

/**
 * Obsidian Studio dark color schemes: ultra-clean near-black neutral surfaces
 * paired with one unmistakable signature accent and subtle secondary/tertiary support.
 */
private fun buildDarkScheme(palette: AccentPalette, pureBlack: Boolean): ColorScheme {
    val scheme = when (palette) {
        AccentPalette.OCEAN_CYAN -> darkColorScheme(
            primary = Color(0xFF47E5D0),
            onPrimary = Color(0xFF00211D),
            primaryContainer = Color(0xFF0C3B36),
            onPrimaryContainer = Color(0xFFBAF7ED),
            secondary = Color(0xFF7EC8FF),
            onSecondary = Color(0xFF00233D),
            secondaryContainer = Color(0xFF11324D),
            onSecondaryContainer = Color(0xFFD2ECFF),
            tertiary = Color(0xFFF5C068),
            onTertiary = Color(0xFF2E1E00),
            tertiaryContainer = Color(0xFF473311),
            onTertiaryContainer = Color(0xFFFFE4B5),
            background = Color(0xFF090C10),
            onBackground = Color(0xFFF0F4F8),
            surface = Color(0xFF090C10),
            onSurface = Color(0xFFF0F4F8),
            surfaceVariant = Color(0xFF1F2733),
            onSurfaceVariant = Color(0xFF9AA7B6),
            surfaceContainerLowest = Color(0xFF06080B),
            surfaceContainerLow = Color(0xFF0F1319),
            surfaceContainer = Color(0xFF141A22),
            surfaceContainerHigh = Color(0xFF1C232E),
            surfaceContainerHighest = Color(0xFF252E3C),
            outline = Color(0xFF4A5768),
            outlineVariant = Color(0xFF242D3A)
        )
        AccentPalette.CRIMSON_RED -> darkColorScheme(
            primary = Color(0xFFFF3355),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF5A0D1E),
            onPrimaryContainer = Color(0xFFFFDCE2),
            secondary = Color(0xFFFF6B57),
            onSecondary = Color(0xFF3A0700),
            secondaryContainer = Color(0xFF4F1D16),
            onSecondaryContainer = Color(0xFFFFDDD7),
            tertiary = Color(0xFFF5C068),
            onTertiary = Color(0xFF2E1E00),
            tertiaryContainer = Color(0xFF473311),
            onTertiaryContainer = Color(0xFFFFE4B5),
            background = Color(0xFF0B0709),
            onBackground = Color(0xFFF7F1F3),
            surface = Color(0xFF0B0709),
            onSurface = Color(0xFFF7F1F3),
            surfaceVariant = Color(0xFF2B1D22),
            onSurfaceVariant = Color(0xFFBDA6AE),
            surfaceContainerLowest = Color(0xFF060405),
            surfaceContainerLow = Color(0xFF140D10),
            surfaceContainer = Color(0xFF1B1216),
            surfaceContainerHigh = Color(0xFF25181E),
            surfaceContainerHighest = Color(0xFF312027),
            outline = Color(0xFF664B54),
            outlineVariant = Color(0xFF35232A)
        )
        AccentPalette.ROYAL_VIOLET -> darkColorScheme(
            primary = Color(0xFFB8A1FF),
            onPrimary = Color(0xFF220961),
            primaryContainer = Color(0xFF332069),
            onPrimaryContainer = Color(0xFFE9E0FF),
            secondary = Color(0xFF4CE0B8),
            onSecondary = Color(0xFF00261D),
            secondaryContainer = Color(0xFF0F3E31),
            onSecondaryContainer = Color(0xFFBEF6E5),
            tertiary = Color(0xFFFFA9C3),
            onTertiary = Color(0xFF3E0F21),
            tertiaryContainer = Color(0xFF542034),
            onTertiaryContainer = Color(0xFFFFD8E4),
            background = Color(0xFF090910),
            onBackground = Color(0xFFF1EFF9),
            surface = Color(0xFF090910),
            onSurface = Color(0xFFF1EFF9),
            surfaceVariant = Color(0xFF232033),
            onSurfaceVariant = Color(0xFFA6A0BD),
            surfaceContainerLowest = Color(0xFF06050B),
            surfaceContainerLow = Color(0xFF100F19),
            surfaceContainer = Color(0xFF161522),
            surfaceContainerHigh = Color(0xFF1F1D2E),
            surfaceContainerHighest = Color(0xFF29263B),
            outline = Color(0xFF56506E),
            outlineVariant = Color(0xFF2A273B)
        )
        AccentPalette.AMBER_GOLD -> darkColorScheme(
            primary = Color(0xFFF7BC52),
            onPrimary = Color(0xFF2B1A00),
            primaryContainer = Color(0xFF473008),
            onPrimaryContainer = Color(0xFFFFE5B5),
            secondary = Color(0xFFF29270),
            onSecondary = Color(0xFF381205),
            secondaryContainer = Color(0xFF4E2314),
            onSecondaryContainer = Color(0xFFFFDBD0),
            tertiary = Color(0xFF7AD6A2),
            onTertiary = Color(0xFF042916),
            tertiaryContainer = Color(0xFF134028),
            onTertiaryContainer = Color(0xFFC5F4D8),
            background = Color(0xFF0B0A08),
            onBackground = Color(0xFFF4EFE8),
            surface = Color(0xFF0B0A08),
            onSurface = Color(0xFFF4EFE8),
            surfaceVariant = Color(0xFF28231B),
            onSurfaceVariant = Color(0xFFB5AA9A),
            surfaceContainerLowest = Color(0xFF070604),
            surfaceContainerLow = Color(0xFF12100C),
            surfaceContainer = Color(0xFF181510),
            surfaceContainerHigh = Color(0xFF211D16),
            surfaceContainerHighest = Color(0xFF2B261E),
            outline = Color(0xFF5E5445),
            outlineVariant = Color(0xFF302A21)
        )
    }

    val withError = scheme.copy(
        error = Color(0xFFFF7A75),
        onError = Color(0xFF400004),
        errorContainer = Color(0xFF5E1117),
        onErrorContainer = Color(0xFFFFDAD6)
    )

    return if (pureBlack) {
        withError.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0B0D),
            surfaceContainer = Color(0xFF111317),
            surfaceContainerHigh = Color(0xFF191C22),
            surfaceContainerHighest = Color(0xFF22262E)
        )
    } else withError
}

/**
 * Editorial Gallery light color schemes: crisp alabaster canvas with pure white cards
 * and high-contrast ink.
 */
private fun buildLightScheme(palette: AccentPalette): ColorScheme = when (palette) {
    AccentPalette.OCEAN_CYAN -> lightColorScheme(
        primary = Color(0xFF007A70),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCBF5EF),
        onPrimaryContainer = Color(0xFF00211D),
        secondary = Color(0xFF0E5E9C),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD6ECFF),
        onSecondaryContainer = Color(0xFF001E38),
        tertiary = Color(0xFF916000),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFE5B8),
        onTertiaryContainer = Color(0xFF2A1900),
        background = Color(0xFFF5F7F9),
        onBackground = Color(0xFF101418),
        surface = Color(0xFFF5F7F9),
        onSurface = Color(0xFF101418),
        surfaceVariant = Color(0xFFE4E9EE),
        onSurfaceVariant = Color(0xFF535E6B),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFEDF0F4),
        surfaceContainerHigh = Color(0xFFE4E9EF),
        surfaceContainerHighest = Color(0xFFDAE1E8),
        outline = Color(0xFF8A96A5),
        outlineVariant = Color(0xFFD5DCE4)
    )
    AccentPalette.CRIMSON_RED -> lightColorScheme(
        primary = Color(0xFFD60F38),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFD9E1),
        onPrimaryContainer = Color(0xFF400010),
        secondary = Color(0xFFA83924),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFDDD4),
        onSecondaryContainer = Color(0xFF3A0B02),
        tertiary = Color(0xFF8C5B00),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFE5B5),
        onTertiaryContainer = Color(0xFF2B1800),
        background = Color(0xFFFAF5F6),
        onBackground = Color(0xFF180F12),
        surface = Color(0xFFFAF5F6),
        onSurface = Color(0xFF180F12),
        surfaceVariant = Color(0xFFF0E1E5),
        onSurfaceVariant = Color(0xFF664F56),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFF4ECEE),
        surfaceContainerHigh = Color(0xFFEDE0E3),
        surfaceContainerHighest = Color(0xFFE5D4D8),
        outline = Color(0xFF9E848B),
        outlineVariant = Color(0xFFDFCFD3)
    )
    AccentPalette.ROYAL_VIOLET -> lightColorScheme(
        primary = Color(0xFF5B36CC),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE9E0FF),
        onPrimaryContainer = Color(0xFF1C005E),
        secondary = Color(0xFF09755B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFC4F6E6),
        onSecondaryContainer = Color(0xFF002218),
        tertiary = Color(0xFF993556),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFD9E5),
        onTertiaryContainer = Color(0xFF3A071A),
        background = Color(0xFFF6F5FA),
        onBackground = Color(0xFF14111D),
        surface = Color(0xFFF6F5FA),
        onSurface = Color(0xFF14111D),
        surfaceVariant = Color(0xFFE7E4F0),
        onSurfaceVariant = Color(0xFF59536B),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFEFECF5),
        surfaceContainerHigh = Color(0xFFE6E2EF),
        surfaceContainerHighest = Color(0xFFDDD8E8),
        outline = Color(0xFF8C85A0),
        outlineVariant = Color(0xFFD5CFE3)
    )
    AccentPalette.AMBER_GOLD -> lightColorScheme(
        primary = Color(0xFF8F5900),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFE5B5),
        onPrimaryContainer = Color(0xFF2B1800),
        secondary = Color(0xFFA04220),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFDDD2),
        onSecondaryContainer = Color(0xFF380C00),
        tertiary = Color(0xFF1F6B43),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC9F2DA),
        onTertiaryContainer = Color(0xFF002412),
        background = Color(0xFFF9F6F1),
        onBackground = Color(0xFF1A1510),
        surface = Color(0xFFF9F6F1),
        onSurface = Color(0xFF1A1510),
        surfaceVariant = Color(0xFFEDE6DC),
        onSurfaceVariant = Color(0xFF63584A),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFF2ECE4),
        surfaceContainerHigh = Color(0xFFE9E2D7),
        surfaceContainerHighest = Color(0xFFE0D7C9),
        outline = Color(0xFF968A7A),
        outlineVariant = Color(0xFFD9CFC1)
    )
}
