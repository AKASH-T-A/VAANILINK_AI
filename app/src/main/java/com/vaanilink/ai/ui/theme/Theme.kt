package com.vaanilink.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.vaanilink.ai.domain.model.ThemeMode

private val LightColors = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = PureWhite,
    primaryContainer = RoyalBlueLight,
    onPrimaryContainer = NavyDeep,
    secondary = RoyalBlue,
    onSecondary = PureWhite,
    secondaryContainer = MistBlue,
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
    onError = PureWhite,
    surfaceContainer = SubtleGrey50,
    surfaceContainerHigh = MistBlue,
    surfaceContainerHighest = RoyalBlueLight,
    surfaceTint = NavyPrimary
)

private val DarkColors = darkColorScheme(
    primary = IceBlue,
    onPrimary = InkSurface,
    primaryContainer = NavyContainer,
    onPrimaryContainer = PureWhite,
    secondary = SilverBlue,
    onSecondary = NavyDeep,
    secondaryContainer = NavySurface,
    onSecondaryContainer = PureWhite,
    tertiary = RoyalBlueBright,
    onTertiary = PureWhite,
    background = DarkBackground,
    onBackground = PureWhite,
    surface = InkSurface,
    onSurface = PureWhite,
    surfaceVariant = SlateSurface,
    onSurfaceVariant = SubtleGrey400,
    outline = androidx.compose.ui.graphics.Color(0xFF384B63),
    error = androidx.compose.ui.graphics.Color(0xFFFFB4AB),
    onError = DarkBackground,
    surfaceContainer = InkSurface,
    surfaceContainerHigh = SlateSurface,
    surfaceContainerHighest = NavySurface,
    surfaceTint = IceBlue
)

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
