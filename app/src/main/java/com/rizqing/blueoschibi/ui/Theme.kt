package com.rizqing.blueoschibi.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeColorSpec
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.theme.ThemePaletteStyle

enum class CouiColorMode(val label: String, val isMonet: Boolean) {
    System("System", false),
    Light("Light", false),
    Dark("Dark", false),
    MonetSystem("Monet System", true),
    MonetLight("Monet Light", true),
    MonetDark("Monet Dark", true),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        Light, MonetLight -> false
        Dark, MonetDark -> true
        System, MonetSystem -> systemDark
    }
}

val SeedColors = listOf(
    "System Default" to null,
    "Blue Archive Sky" to Color(0xFF128AFA),
    "ColorOS Blue" to Color(0xFF3482FF),
    "Arona Cyan" to Color(0xFF00BCD4),
    "Keqing Violet" to Color(0xFF7C4DFF),
    "Sakura Pink" to Color(0xFFE91E63),
    "Emerald" to Color(0xFF36D167),
    "Amber" to Color(0xFFFFB21D),
)

@Composable
fun BlueOSChibiTheme(
    themeModeIndex: Int,
    seedColorIndex: Int,
    content: @Composable () -> Unit,
) {
    val mode = CouiColorMode.entries.getOrNull(themeModeIndex) ?: CouiColorMode.MonetSystem
    val seed = SeedColors.getOrNull(seedColorIndex)?.second
    val controller = remember(mode, seed) {
        when (mode) {
            CouiColorMode.System -> ThemeController(ColorSchemeMode.System)
            CouiColorMode.Light -> ThemeController(ColorSchemeMode.Light)
            CouiColorMode.Dark -> ThemeController(ColorSchemeMode.Dark)
            CouiColorMode.MonetSystem -> ThemeController(
                ColorSchemeMode.MonetSystem,
                keyColor = seed,
                colorSpec = ThemeColorSpec.Spec2021,
                paletteStyle = ThemePaletteStyle.Content,
            )
            CouiColorMode.MonetLight -> ThemeController(
                ColorSchemeMode.MonetLight,
                keyColor = seed,
                colorSpec = ThemeColorSpec.Spec2021,
                paletteStyle = ThemePaletteStyle.Content,
            )
            CouiColorMode.MonetDark -> ThemeController(
                ColorSchemeMode.MonetDark,
                keyColor = seed,
                colorSpec = ThemeColorSpec.Spec2021,
                paletteStyle = ThemePaletteStyle.Content,
            )
        }
    }
    COUITheme(controller = controller, content = content)
}

@Composable
fun isThemeDark(themeModeIndex: Int): Boolean {
    val mode = CouiColorMode.entries.getOrNull(themeModeIndex) ?: CouiColorMode.MonetSystem
    return mode.isDark(isSystemInDarkTheme())
}
