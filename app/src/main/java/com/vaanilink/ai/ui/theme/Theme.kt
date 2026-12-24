package com.vaanilink.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.vaanilink.ai.domain.model.ThemeMode

private fun monochrome(dark: Boolean): ColorScheme {
    val paper = if (dark) Color.Black else Color.White
    val ink = if (dark) Color.White else Color.Black
    fun gray(light: Int, night: Int): Color {
        val shade = if (dark) night else light
        return Color(shade, shade, shade)
    }
    val panel = gray(243, 24)
    val secondary = gray(65, 213)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = ink, onPrimary = paper, primaryContainer = panel, onPrimaryContainer = ink,
        secondary = ink, onSecondary = paper, secondaryContainer = gray(231, 42), onSecondaryContainer = ink,
        tertiary = ink, onTertiary = paper, tertiaryContainer = panel, onTertiaryContainer = ink,
        background = paper, onBackground = ink, surface = paper, onSurface = ink,
        surfaceVariant = panel, onSurfaceVariant = secondary, surfaceTint = paper,
        inverseSurface = ink, inverseOnSurface = paper, inversePrimary = paper,
        error = ink, onError = paper, errorContainer = gray(228, 48), onErrorContainer = ink,
        outline = gray(116, 146), outlineVariant = gray(219, 53), scrim = Color.Black,
        surfaceDim = gray(225, 0), surfaceBright = gray(255, 62),
        surfaceContainerLowest = paper, surfaceContainerLow = gray(249, 15),
        surfaceContainer = panel, surfaceContainerHigh = gray(236, 34), surfaceContainerHighest = gray(224, 50)
    )
}

@Composable
fun VaaniLinkTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = remember(dark) { monochrome(dark) },
        typography = VaaniTypography,
        shapes = VaaniShapes,
        content = content
    )
}
