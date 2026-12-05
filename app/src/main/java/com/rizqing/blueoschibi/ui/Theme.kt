package com.rizqing.blueoschibi.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.rizqing.blueoschibi.data.ChibiConfig
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeColorSpec
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.theme.ThemePaletteStyle

val AppearanceModeLabels = listOf("Follow System", "Light", "Dark")

val MonetPaletteStyles = listOf(
    "Tonal Spot (Default)" to ThemePaletteStyle.TonalSpot,
    "Vibrant" to ThemePaletteStyle.Vibrant,
    "Expressive" to ThemePaletteStyle.Expressive,
    "Content" to ThemePaletteStyle.Content,
    "Neutral" to ThemePaletteStyle.Neutral,
    "Rainbow" to ThemePaletteStyle.Rainbow,
    "Fidelity" to ThemePaletteStyle.Fidelity,
    "Monochrome" to ThemePaletteStyle.Monochrome,
)

val SeedColors = listOf(
    "Wallpaper Dynamic" to null,
    "Blue Archive Sky" to Color(0xFF128AFA),
    "ColorOS Blue" to Color(0xFF3482FF),
    "Arona Cyan" to Color(0xFF00BCD4),
    "Keqing Violet" to Color(0xFF7C4DFF),
    "Sakura Pink" to Color(0xFFE91E63),
    "Emerald" to Color(0xFF36D167),
    "Amber" to Color(0xFFFFB21D),
    "Crimson" to Color(0xFFE53935),
)

@Composable
fun BlueOSChibiTheme(
    config: ChibiConfig,
    content: @Composable () -> Unit,
) {
    val supportsMonet = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val useMonet = config.monetEnabled && supportsMonet
    val schemeMode = when {
        useMonet -> when (config.appearanceMode) {
            1 -> ColorSchemeMode.MonetLight
            2 -> ColorSchemeMode.MonetDark
            else -> ColorSchemeMode.MonetSystem
        }
        else -> when (config.appearanceMode) {
            1 -> ColorSchemeMode.Light
            2 -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.System
        }
    }
    val seed = SeedColors.getOrNull(config.seedColorIndex)?.second
    val style = MonetPaletteStyles.getOrNull(config.monetStyleIndex)?.second ?: ThemePaletteStyle.TonalSpot
    val spec = if (config.monetSpec2025) ThemeColorSpec.Spec2025 else ThemeColorSpec.Spec2021

    val controller = remember(schemeMode, seed, style, spec, useMonet) {
        if (useMonet) {
            ThemeController(
                colorSchemeMode = schemeMode,
                keyColor = seed,
                colorSpec = spec,
                paletteStyle = style,
            )
        } else {
            ThemeController(colorSchemeMode = schemeMode)
        }
    }
    val isDark = isThemeDark(config)
    COUITheme(controller = controller) {
        if (isDark) {
            val scheme = COUITheme.colorScheme
            val neutralScheme = remember(scheme) {
                scheme.copy(
                    background = Color(0xFF000000),
                    backgroundTop = Color(0xFF000000),
                    backgroundWithCard = Color(0xFF000000),
                    backgroundElevated = Color(0xFF151518),
                    backgroundElevatedWithCard = Color(0xFF151518),
                    surface = Color(0xFF000000),
                    surfaceTop = Color(0xFF000000),
                    surfaceWithCard = Color(0xFF151518),
                    surfaceContainerHighest = Color(0xFF1C1C20),
                    cardBackground = Color(0xFF16161A),
                    secondaryContainer = Color(0xFF1C1C20),
                    secondaryButton = Color(0xFF1C1C20),
                )
            }
            COUITheme(colors = neutralScheme, content = content)
        } else {
            content()
        }
    }
}

@Composable
fun isThemeDark(config: ChibiConfig): Boolean = when (config.appearanceMode) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}
