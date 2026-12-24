package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = LiveTeal,
    onPrimary = LiveTealDark,
    primaryContainer = LiveTealContainer,
    onPrimaryContainer = OnLiveTealContainer,
    secondary = MockAmber,
    onSecondary = MockAmberDark,
    secondaryContainer = MockAmberContainer,
    onSecondaryContainer = OnMockAmberContainer,
    tertiary = LiveTeal,
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = ConsoleSurface,
    onSurface = InkPrimary,
    surfaceVariant = ConsoleSurfaceHigh,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ConsoleSurface,
    surfaceContainer = ConsoleSurfaceHigh,
    surfaceContainerHigh = ConsoleSurfaceHighest,
    surfaceContainerHighest = ConsoleSurfaceHighest,
    outline = HairlineOutline,
    outlineVariant = HairlineOutlineSubtle,
    error = SignalCoral,
    errorContainer = SignalCoralContainer,
    onErrorContainer = InkPrimary,
)

private val LightColorScheme = lightColorScheme(
    primary = LiveTealLight,
    onPrimary = LabLightSurface,
    primaryContainer = LiveTealLightContainer,
    onPrimaryContainer = LabLightInk,
    secondary = MockAmberLight,
    onSecondary = LabLightSurface,
    secondaryContainer = MockAmberLightContainer,
    onSecondaryContainer = LabLightInk,
    background = LabLightBg,
    onBackground = LabLightInk,
    surface = LabLightSurface,
    onSurface = LabLightInk,
    surfaceVariant = LabLightSurfaceHigh,
    onSurfaceVariant = LabLightInkSecondary,
    outline = LabLightOutline,
    outlineVariant = LabLightSurfaceHigh,
    error = SignalCoral,
)

private val LabShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun FrameSourceLabTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = LabShapes,
        content = content,
    )
}
