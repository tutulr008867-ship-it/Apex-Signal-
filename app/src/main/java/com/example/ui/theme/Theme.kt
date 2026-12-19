package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ApexDarkColorScheme = darkColorScheme(
    primary = EmeraldBull,
    onPrimary = ObsidianVoid,
    primaryContainer = EmeraldBullMuted,
    onPrimaryContainer = EmeraldBull,
    secondary = CyanAccent,
    onSecondary = ObsidianVoid,
    secondaryContainer = CyanMuted,
    onSecondaryContainer = CyanAccent,
    tertiary = GoldTarget,
    onTertiary = ObsidianVoid,
    tertiaryContainer = GoldMuted,
    onTertiaryContainer = GoldTarget,
    error = RoseBear,
    onError = ObsidianVoid,
    errorContainer = RoseBearMuted,
    onErrorContainer = RoseBear,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderBright
)

val ApexShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ApexSignalsTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ApexDarkColorScheme,
        typography = Typography,
        shapes = ApexShapes,
        content = content
    )
}
