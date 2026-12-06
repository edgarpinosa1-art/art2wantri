package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ClipForgeDarkColorScheme = darkColorScheme(
    primary = VoltLime,
    onPrimary = OnVoltLime,
    primaryContainer = VoltLimeContainer,
    onPrimaryContainer = VoltLime,
    secondary = HyperCyan,
    onSecondary = OnHyperCyan,
    secondaryContainer = HyperCyanContainer,
    onSecondaryContainer = HyperCyan,
    tertiary = CoralFlame,
    onTertiary = OnCoralFlame,
    tertiaryContainer = CoralContainer,
    onTertiaryContainer = CoralFlame,
    background = ObsidianBg,
    onBackground = StudioWhite,
    surface = CarbonSurface,
    onSurface = StudioWhite,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = MutedSlate,
    outline = CarbonBorder,
    outlineVariant = DimSlate
)

val ClipForgeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ClipForgeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ClipForgeDarkColorScheme,
        typography = ClipForgeTypography,
        shapes = ClipForgeShapes,
        content = content
    )
}
