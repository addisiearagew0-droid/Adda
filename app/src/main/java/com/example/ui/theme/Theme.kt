package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val HighContrastColorScheme = darkColorScheme(
    primary = ReadyBlue,
    onPrimary = PureWhite,
    primaryContainer = ReadyBlueContainer,
    onPrimaryContainer = PureWhite,
    secondary = AccentAmber,
    onSecondary = ObsidianBackground,
    secondaryContainer = AccentAmberContainer,
    onSecondaryContainer = AccentAmber,
    tertiary = ListeningGreen,
    onTertiary = PureWhite,
    tertiaryContainer = ListeningGreenContainer,
    onTertiaryContainer = PureWhite,
    background = ObsidianBackground,
    onBackground = PureWhite,
    surface = SlateSurface,
    onSurface = SoftFrost,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = SoftFrost,
    outline = SlateBorder,
    outlineVariant = MutedSlate,
    error = DangerCrimson,
    onError = PureWhite,
    errorContainer = DangerCrimsonContainer,
    onErrorContainer = PureWhite
)

@Composable
fun VoiceAssistantTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HighContrastColorScheme,
        typography = VoiceAssistantTypography,
        content = content
    )
}
