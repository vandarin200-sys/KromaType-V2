package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val KromaStudioColorScheme = darkColorScheme(
    primary = AccentIvory,
    onPrimary = StudioBackdrop,
    primaryContainer = StudioCardElevated,
    onPrimaryContainer = InkPrimary,
    secondary = AccentCoral,
    onSecondary = StudioBackdrop,
    secondaryContainer = AccentCoralSoft,
    onSecondaryContainer = AccentCoral,
    background = StudioBackdrop,
    onBackground = InkPrimary,
    surface = StudioSheet,
    onSurface = InkPrimary,
    surfaceVariant = StudioCard,
    onSurfaceVariant = InkSecondary,
    outline = StudioDivider,
    outlineVariant = StudioBorderSubtle,
    error = AccentCoral,
    onError = StudioBackdrop
)

private val KromaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun KromaTypeV2Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KromaStudioColorScheme,
        typography = KromaTypography,
        shapes = KromaShapes,
        content = content
    )
}
