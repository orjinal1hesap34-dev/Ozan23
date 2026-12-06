package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val RadarDarkColorScheme = darkColorScheme(
    primary = ElectricEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = EmeraldDim,
    onPrimaryContainer = ElectricEmerald,
    secondary = CyanTelemetry,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanDim,
    onSecondaryContainer = CyanTelemetry,
    tertiary = SignalAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberDim,
    onTertiaryContainer = SignalAmber,
    error = CrimsonAlert,
    onError = TextPrimary,
    errorContainer = CrimsonDim,
    onErrorContainer = CrimsonAlert,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = TacticalSlate,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = BorderSlate,
)

private val RadarShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun OranRadarTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = RadarDarkColorScheme,
        typography = Typography,
        shapes = RadarShapes,
        content = content,
    )
}
