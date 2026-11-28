package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val WendyDropDarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    primaryContainer = PureWhiteContainer,
    onPrimaryContainer = PureWhite,
    secondary = PureWhite,
    onSecondary = PureBlack,
    secondaryContainer = AmoledSurfaceHighest,
    onSecondaryContainer = TextPrimary,
    tertiary = PureWhite,
    onTertiary = PureBlack,
    tertiaryContainer = AmoledSurfaceElevated,
    onTertiaryContainer = PureWhite,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = AmoledSurface,
    onSurface = TextPrimary,
    surfaceVariant = AmoledSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = AmoledSurface,
    surfaceContainer = AmoledSurfaceElevated,
    surfaceContainerHigh = AmoledSurfaceHighest,
    outline = AmoledBorder,
    outlineVariant = AmoledBorderStrong,
    error = SignalError,
    onError = PureWhite,
    errorContainer = SignalErrorContainer,
    onErrorContainer = SignalError
)

private val WendyDropShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun WendyDropTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WendyDropDarkColorScheme,
        typography = WendyDropTypography,
        shapes = WendyDropShapes,
        content = content
    )
}
