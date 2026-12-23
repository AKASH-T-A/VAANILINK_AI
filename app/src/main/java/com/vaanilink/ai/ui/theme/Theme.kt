package com.vaanilink.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.vaanilink.ai.domain.model.ThemeMode

private val LightColors = lightColorScheme(
    primary = RoyalBlue,
    onPrimary = PureWhite,
    primaryContainer = RoyalBlueLight,
    onPrimaryContainer = NavyDeep,
    secondary = VioletAccent,
    onSecondary = PureWhite,
    secondaryContainer = VioletLight,
    onSecondaryContainer = NavyDeep,
    tertiary = NavyPrimary,
    onTertiary = PureWhite,
    background = SoftWhite,
    onBackground = NavyDeep,
    surface = PureWhite,
    onSurface = NavyDeep,
    surfaceVariant = SubtleGrey50,
    onSurfaceVariant = SubtleGrey600,
    outline = SubtleGrey200,
    error = androidx.compose.ui.graphics.Color(0xFFB3261E),
    onError = PureWhite
)

private val DarkColors = darkColorScheme(
    primary = RoyalBlueSoft,
    onPrimary = NavyDeep,
    primaryContainer = NavyContainer,
    onPrimaryContainer = PureWhite,
    secondary = VioletSoft,
    onSecondary = NavyDeep,
    secondaryContainer = ColorTokens.DarkVioletContainer,
    onSecondaryContainer = PureWhite,
    tertiary = RoyalBlueBright,
    onTertiary = PureWhite,
    background = DarkBackground,
    onBackground = PureWhite,
    surface = NavyDeep,
    onSurface = PureWhite,
    surfaceVariant = NavySurface,
    onSurfaceVariant = SubtleGrey400,
    outline = SubtleGrey800,
    error = androidx.compose.ui.graphics.Color(0xFFFFB4AB),
    onError = PureWhite
)

private object ColorTokens {
    val DarkVioletContainer = androidx.compose.ui.graphics.Color(0xFF3B1F73)
}

@Composable
fun VaaniLinkTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = VaaniTypography,
        shapes = VaaniShapes,
        content = content
    )
}
