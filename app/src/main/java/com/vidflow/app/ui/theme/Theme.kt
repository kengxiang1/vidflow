package com.vidflow.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.vidflow.app.data.preferences.AccentColorPreference
import com.vidflow.app.data.preferences.ThemePreference

/** Material shape scale — DESIGN_SYSTEM.md §4. */
val VidFlowShapes = Shapes(
    extraSmall = AppShapes.extraSmall,
    small = AppShapes.small,
    medium = AppShapes.medium,
    large = AppShapes.large,
    extraLarge = AppShapes.extraLarge
)

private data class Accent(val primary: Color, val onPrimary: Color)

private fun accentFor(pref: AccentColorPreference, isDark: Boolean): Accent = when (pref) {
    AccentColorPreference.MONOCHROME ->
        if (isDark) Accent(AccentMonochromeDark, Color.Black) else Accent(AccentMonochromeLight, Color.White)
    AccentColorPreference.CHAMPAGNE ->
        if (isDark) Accent(AccentBeigeDark, Color.Black) else Accent(AccentBeigeLight, Color.White)
    AccentColorPreference.BLUE ->
        if (isDark) Accent(AccentBlueDark, Color.Black) else Accent(AccentBlueLight, Color.White)
    AccentColorPreference.INDIGO ->
        if (isDark) Accent(AccentPurpleDark, Color.Black) else Accent(AccentPurpleLight, Color.White)
    AccentColorPreference.EMERALD ->
        if (isDark) Accent(AccentGreenDark, Color.Black) else Accent(AccentGreenLight, Color.White)
    AccentColorPreference.ORANGE ->
        if (isDark) Accent(AccentOrangeDark, Color.Black) else Accent(AccentOrangeLight, Color.White)
}

/** Accent @ 12% over the surface; monochrome uses onSurface @ 10% (§1.3, §6.8). */
private fun selectedContainer(pref: AccentColorPreference, accent: Color, onSurface: Color, surface: Color): Color =
    if (pref == AccentColorPreference.MONOCHROME) onSurface.copy(alpha = 0.10f).compositeOver(surface)
    else accent.copy(alpha = 0.12f).compositeOver(surface)

private fun createColorScheme(accentPref: AccentColorPreference, isDark: Boolean): ColorScheme {
    val accent = accentFor(accentPref, isDark)
    return if (isDark) {
        val container = selectedContainer(accentPref, accent.primary, NeutralDarkOnSurface, NeutralDarkBackground)
        darkColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = container,
            onPrimaryContainer = if (accentPref == AccentColorPreference.MONOCHROME) NeutralDarkOnSurface else accent.primary,
            inversePrimary = accentFor(accentPref, false).primary,
            secondary = NeutralDarkOnSurfaceVariant,
            onSecondary = Color.Black,
            secondaryContainer = NeutralDarkContainerHighest,
            onSecondaryContainer = NeutralDarkOnSurface,
            tertiary = NeutralDarkOnSurfaceVariant,
            onTertiary = Color.Black,
            background = NeutralDarkBackground,
            onBackground = NeutralDarkOnSurface,
            surface = NeutralDarkBackground,
            onSurface = NeutralDarkOnSurface,
            surfaceVariant = NeutralDarkContainer,
            onSurfaceVariant = NeutralDarkOnSurfaceVariant,
            surfaceTint = Color.Transparent,
            inverseSurface = NeutralLightBackground,
            inverseOnSurface = NeutralLightOnSurface,
            surfaceBright = NeutralDarkContainerHighest,
            surfaceDim = NeutralDarkBackground,
            surfaceContainerLowest = NeutralDarkBackground,
            surfaceContainerLow = NeutralDarkContainerLow,
            surfaceContainer = NeutralDarkContainer,
            surfaceContainerHigh = NeutralDarkContainerHigh,
            surfaceContainerHighest = NeutralDarkContainerHighest,
            outline = NeutralDarkOutline,
            outlineVariant = NeutralDarkOutlineVariant,
            error = ErrorDark,
            onError = Color.Black,
            errorContainer = ErrorDark.copy(alpha = 0.12f).compositeOver(NeutralDarkBackground),
            onErrorContainer = ErrorDark,
            scrim = Color.Black
        )
    } else {
        val container = selectedContainer(accentPref, accent.primary, NeutralLightOnSurface, NeutralLightBackground)
        lightColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = container,
            onPrimaryContainer = if (accentPref == AccentColorPreference.MONOCHROME) NeutralLightOnSurface else accent.primary,
            inversePrimary = accentFor(accentPref, true).primary,
            secondary = NeutralLightOnSurfaceVariant,
            onSecondary = Color.White,
            secondaryContainer = NeutralLightContainerHighest,
            onSecondaryContainer = NeutralLightOnSurface,
            tertiary = NeutralLightOnSurfaceVariant,
            onTertiary = Color.White,
            background = NeutralLightBackground,
            onBackground = NeutralLightOnSurface,
            surface = NeutralLightBackground,
            onSurface = NeutralLightOnSurface,
            surfaceVariant = NeutralLightContainer,
            onSurfaceVariant = NeutralLightOnSurfaceVariant,
            surfaceTint = Color.Transparent,
            inverseSurface = NeutralDarkContainerHigh,
            inverseOnSurface = NeutralDarkOnSurface,
            surfaceBright = NeutralLightBackground,
            surfaceDim = NeutralLightContainerHighest,
            surfaceContainerLowest = NeutralLightBackground,
            surfaceContainerLow = NeutralLightContainerLow,
            surfaceContainer = NeutralLightContainer,
            surfaceContainerHigh = NeutralLightContainerHigh,
            surfaceContainerHighest = NeutralLightContainerHighest,
            outline = NeutralLightOutline,
            outlineVariant = NeutralLightOutlineVariant,
            error = ErrorLight,
            onError = Color.White,
            errorContainer = ErrorLight.copy(alpha = 0.10f).compositeOver(NeutralLightBackground),
            onErrorContainer = ErrorLight,
            scrim = Color.Black
        )
    }
}

private fun createExtendedColors(scheme: ColorScheme, isDark: Boolean) = VidFlowColors(
    textTertiary = if (isDark) NeutralDarkTextTertiary else NeutralLightTextTertiary,
    success = if (isDark) SuccessDark else SuccessLight,
    warning = if (isDark) WarningDark else WarningLight,
    chromeTranslucent = scheme.surfaceContainerHigh.copy(alpha = 0.80f),
    selectedContainer = scheme.primaryContainer,
    pressedOverlay = scheme.onSurface.copy(alpha = PressScale.overlayAlpha),
    isDark = isDark
)

/**
 * VidFlow theme — DESIGN_SYSTEM.md.
 *
 * Three appearance modes: Automatic (system), Light (white), Dark (true black OLED).
 * The legacy [ThemePreference.DARK] value is kept for stored-preference compatibility and
 * renders identically to [ThemePreference.OLED_DARK]. Dynamic color is intentionally disabled;
 * the user-selected accent drives every interactive color.
 */
@Composable
fun VidFlowTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    accentColorPreference: AccentColorPreference = AccentColorPreference.MONOCHROME,
    content: @Composable () -> Unit
) {
    val systemInDark = isSystemInDarkTheme()
    val isDark = when (themePreference) {
        ThemePreference.SYSTEM -> systemInDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK, ThemePreference.OLED_DARK -> true
    }

    val colorScheme = createColorScheme(accentColorPreference, isDark)
    val extendedColors = createExtendedColors(colorScheme, isDark)
    val reduceMotion = rememberReduceMotion()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.Transparent.toArgb()

            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalVidFlowColors provides extendedColors,
        LocalVidFlowType provides VidFlowType(),
        LocalReduceMotion provides reduceMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VidFlowTypography,
            shapes = VidFlowShapes,
            content = content
        )
    }
}
