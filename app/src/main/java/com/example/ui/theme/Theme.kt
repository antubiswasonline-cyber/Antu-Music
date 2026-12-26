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

/**
 * Expressive Material 3 / Material You shape scale tailored for modern phones.
 */
private val AntuShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AntuAudioTheme(
    darkTheme: Boolean = true,
    themeMode: ThemeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.WHITE,
    dynamicColor: Boolean = true,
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
                    surfaceContainerLow = Color(0xFF0C0C0E),
                    surfaceContainer = Color(0xFF131317),
                    surfaceContainerHigh = Color(0xFF1C1C22),
                    surfaceContainerHighest = Color(0xFF26262E)
                )
            } else {
                base
            }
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
 * Tonal Material You dark color schemes (used on Android 7–11 or when Dynamic Color is off).
 * Every surfaceContainer tier receives a subtle hue infusion from the selected seed palette
 * so the UI maintains authentic Material 3 tonal depth instead of flat gray/charcoal.
 */
private fun buildDarkScheme(palette: AccentPalette, pureBlack: Boolean): ColorScheme {
    val scheme = when (palette) {
        AccentPalette.CRIMSON_RED -> darkColorScheme(
            primary = Color(0xFFFFB2BE),
            onPrimary = Color(0xFF660020),
            primaryContainer = Color(0xFF8E0A33),
            onPrimaryContainer = Color(0xFFFFD9DF),
            secondary = Color(0xFFE5BDC2),
            onSecondary = Color(0xFF43292E),
            secondaryContainer = Color(0xFF5C3F44),
            onSecondaryContainer = Color(0xFFFFD9DF),
            tertiary = Color(0xFFEFBD94),
            onTertiary = Color(0xFF47290B),
            tertiaryContainer = Color(0xFF613F1F),
            onTertiaryContainer = Color(0xFFFFDCC1),
            background = Color(0xFF1A1113),
            onBackground = Color(0xFFF0DEE0),
            surface = Color(0xFF1A1113),
            onSurface = Color(0xFFF0DEE0),
            surfaceVariant = Color(0xFF524346),
            onSurfaceVariant = Color(0xFFD7C1C4),
            surfaceContainerLowest = Color(0xFF140C0E),
            surfaceContainerLow = Color(0xFF22191B),
            surfaceContainer = Color(0xFF271D1F),
            surfaceContainerHigh = Color(0xFF322729),
            surfaceContainerHighest = Color(0xFF3D3234),
            outline = Color(0xFF9F8C8F),
            outlineVariant = Color(0xFF524346)
        )
        AccentPalette.OCEAN_CYAN -> darkColorScheme(
            primary = Color(0xFF7FD0FF),
            onPrimary = Color(0xFF00344A),
            primaryContainer = Color(0xFF004C6A),
            onPrimaryContainer = Color(0xFFC5E7FF),
            secondary = Color(0xFFB5CAD8),
            onSecondary = Color(0xFF20333F),
            secondaryContainer = Color(0xFF364956),
            onSecondaryContainer = Color(0xFFD1E6F5),
            tertiary = Color(0xFFCBC1EA),
            onTertiary = Color(0xFF332C4C),
            tertiaryContainer = Color(0xFF4A4264),
            onTertiaryContainer = Color(0xFFE7DEFF),
            background = Color(0xFF0F1418),
            onBackground = Color(0xFFDFE3E8),
            surface = Color(0xFF0F1418),
            onSurface = Color(0xFFDFE3E8),
            surfaceVariant = Color(0xFF40484E),
            onSurfaceVariant = Color(0xFFC0C7CE),
            surfaceContainerLowest = Color(0xFF0A0F12),
            surfaceContainerLow = Color(0xFF171C20),
            surfaceContainer = Color(0xFF1B2024),
            surfaceContainerHigh = Color(0xFF262B2F),
            surfaceContainerHighest = Color(0xFF30353A),
            outline = Color(0xFF8A9298),
            outlineVariant = Color(0xFF40484E)
        )
        AccentPalette.ROYAL_VIOLET -> darkColorScheme(
            primary = Color(0xFFD1BCFF),
            onPrimary = Color(0xFF391C72),
            primaryContainer = Color(0xFF51358A),
            onPrimaryContainer = Color(0xFFEADDFF),
            secondary = Color(0xFFCCC2DB),
            onSecondary = Color(0xFF332D41),
            secondaryContainer = Color(0xFF4A4458),
            onSecondaryContainer = Color(0xFFE8DEF8),
            tertiary = Color(0xFFEFB8C8),
            onTertiary = Color(0xFF492532),
            tertiaryContainer = Color(0xFF633B48),
            onTertiaryContainer = Color(0xFFFFD8E4),
            background = Color(0xFF141218),
            onBackground = Color(0xFFE6E0E9),
            surface = Color(0xFF141218),
            onSurface = Color(0xFFE6E0E9),
            surfaceVariant = Color(0xFF49454E),
            onSurfaceVariant = Color(0xFFCAC4D0),
            surfaceContainerLowest = Color(0xFF0F0D13),
            surfaceContainerLow = Color(0xFF1D1B20),
            surfaceContainer = Color(0xFF211F26),
            surfaceContainerHigh = Color(0xFF2B2930),
            surfaceContainerHighest = Color(0xFF36343B),
            outline = Color(0xFF948F99),
            outlineVariant = Color(0xFF49454E)
        )
        AccentPalette.AMBER_GOLD -> darkColorScheme(
            primary = Color(0xFFF6BE57),
            onPrimary = Color(0xFF432C00),
            primaryContainer = Color(0xFF604100),
            onPrimaryContainer = Color(0xFFFFDFAA),
            secondary = Color(0xFFDCC39E),
            onSecondary = Color(0xFF3D2E15),
            secondaryContainer = Color(0xFF554429),
            onSecondaryContainer = Color(0xFFFADFB9),
            tertiary = Color(0xFFB7CE9F),
            onTertiary = Color(0xFF233614),
            tertiaryContainer = Color(0xFF394D28),
            onTertiaryContainer = Color(0xFFD3EBBA),
            background = Color(0xFF17130C),
            onBackground = Color(0xFFECE1D4),
            surface = Color(0xFF17130C),
            onSurface = Color(0xFFECE1D4),
            surfaceVariant = Color(0xFF4D4539),
            onSurfaceVariant = Color(0xFFD1C5B4),
            surfaceContainerLowest = Color(0xFF120E07),
            surfaceContainerLow = Color(0xFF201B13),
            surfaceContainer = Color(0xFF241F17),
            surfaceContainerHigh = Color(0xFF2F2921),
            surfaceContainerHighest = Color(0xFF3A342B),
            outline = Color(0xFF9A8F80),
            outlineVariant = Color(0xFF4D4539)
        )
    }

    val withError = scheme.copy(
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6)
    )

    return if (pureBlack) {
        withError.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0C0C0E),
            surfaceContainer = Color(0xFF141418),
            surfaceContainerHigh = Color(0xFF1C1C22),
            surfaceContainerHighest = Color(0xFF26262E)
        )
    } else {
        withError
    }
}

/**
 * Tonal Material You light color schemes with warm/cool seed-tinted surface containers.
 */
private fun buildLightScheme(palette: AccentPalette): ColorScheme = when (palette) {
    AccentPalette.CRIMSON_RED -> lightColorScheme(
        primary = Color(0xFFB31B45),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFD9DF),
        onPrimaryContainer = Color(0xFF3F0013),
        secondary = Color(0xFF75565B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFD9DF),
        onSecondaryContainer = Color(0xFF2B1519),
        tertiary = Color(0xFF7B5633),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFDCC1),
        onTertiaryContainer = Color(0xFF2D1600),
        background = Color(0xFFFFF8F7),
        onBackground = Color(0xFF22191B),
        surface = Color(0xFFFFF8F7),
        onSurface = Color(0xFF22191B),
        surfaceVariant = Color(0xFFF3DDE0),
        onSurfaceVariant = Color(0xFF524346),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFFF0F2),
        surfaceContainer = Color(0xFFFBEAEC),
        surfaceContainerHigh = Color(0xFFF5E4E7),
        surfaceContainerHighest = Color(0xFFEFDEE1),
        outline = Color(0xFF847376),
        outlineVariant = Color(0xFFD7C1C4)
    )
    AccentPalette.OCEAN_CYAN -> lightColorScheme(
        primary = Color(0xFF00658B),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFC5E7FF),
        onPrimaryContainer = Color(0xFF001E2C),
        secondary = Color(0xFF4E616E),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD1E6F5),
        onSecondaryContainer = Color(0xFF091E29),
        tertiary = Color(0xFF61597D),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE7DEFF),
        onTertiaryContainer = Color(0xFF1E1636),
        background = Color(0xFFF6FAFE),
        onBackground = Color(0xFF171C20),
        surface = Color(0xFFF6FAFE),
        onSurface = Color(0xFF171C20),
        surfaceVariant = Color(0xFFDCE3EA),
        onSurfaceVariant = Color(0xFF40484E),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF0F4F8),
        surfaceContainer = Color(0xFFEAEFF3),
        surfaceContainerHigh = Color(0xFFE4E9ED),
        surfaceContainerHighest = Color(0xFFDFE3E8),
        outline = Color(0xFF70787F),
        outlineVariant = Color(0xFFC0C7CE)
    )
    AccentPalette.ROYAL_VIOLET -> lightColorScheme(
        primary = Color(0xFF684DA2),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFEADDFF),
        onPrimaryContainer = Color(0xFF23005C),
        secondary = Color(0xFF625B71),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE8DEF8),
        onSecondaryContainer = Color(0xFF1D192B),
        tertiary = Color(0xFF7D5260),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFD8E4),
        onTertiaryContainer = Color(0xFF31111D),
        background = Color(0xFFFEF7FF),
        onBackground = Color(0xFF1D1B20),
        surface = Color(0xFFFEF7FF),
        onSurface = Color(0xFF1D1B20),
        surfaceVariant = Color(0xFFE7E0EC),
        onSurfaceVariant = Color(0xFF49454E),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F2FA),
        surfaceContainer = Color(0xFFF3EDF7),
        surfaceContainerHigh = Color(0xFFECE6F0),
        surfaceContainerHighest = Color(0xFFE6E0E9),
        outline = Color(0xFF7A757F),
        outlineVariant = Color(0xFFCAC4D0)
    )
    AccentPalette.AMBER_GOLD -> lightColorScheme(
        primary = Color(0xFF7E5700),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDFAA),
        onPrimaryContainer = Color(0xFF281900),
        secondary = Color(0xFF6E5B3E),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFADFB9),
        onSecondaryContainer = Color(0xFF261904),
        tertiary = Color(0xFF50653D),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD3EBBA),
        onTertiaryContainer = Color(0xFF102003),
        background = Color(0xFFFFF8F2),
        onBackground = Color(0xFF201B13),
        surface = Color(0xFFFFF8F2),
        onSurface = Color(0xFF201B13),
        surfaceVariant = Color(0xFFEEE1CF),
        onSurfaceVariant = Color(0xFF4D4539),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAF2E6),
        surfaceContainer = Color(0xFFF5ECE0),
        surfaceContainerHigh = Color(0xFFEFE6DA),
        surfaceContainerHighest = Color(0xFFE9E0D4),
        outline = Color(0xFF7F7667),
        outlineVariant = Color(0xFFD1C5B4)
    )
}
