package com.darmix.darmixrec.ui.theme

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DxScheme = lightColorScheme(
    primary = DxColors.Green,
    onPrimary = Color.White,
    primaryContainer = DxColors.GreenTint,
    onPrimaryContainer = DxColors.Ink,
    secondary = DxColors.Blue,
    onSecondary = Color.White,
    secondaryContainer = DxColors.BlueTint,
    onSecondaryContainer = DxColors.Ink,
    tertiary = DxColors.Amber,
    onTertiary = DxColors.Ink,
    background = DxColors.Canvas,
    onBackground = DxColors.Ink,
    surface = DxColors.Surface,
    onSurface = DxColors.Ink,
    surfaceVariant = DxColors.Field,
    onSurfaceVariant = DxColors.InkSoft,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = DxColors.Surface,
    surfaceContainerLow = Color(0xFFF8F7F3),
    surfaceContainer = Color(0xFFF6F5F1),
    surfaceContainerHigh = DxColors.Surface,
    surfaceContainerHighest = DxColors.Field,
    outline = DxColors.Outline,
    outlineVariant = DxColors.Divider,
    error = DxColors.Red,
    onError = Color.White,
    errorContainer = DxColors.RedTint,
    onErrorContainer = DxColors.RedDeep,
    scrim = Color(0x73141815),
)

private val DxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun DarmixRecTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DxScheme,
        typography = DxTypography,
        shapes = DxShapes,
    ) {
        CompositionLocalProvider(LocalOverscrollFactory provides null, content = content)
    }
}
