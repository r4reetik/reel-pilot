package com.r4reetik.reelpilot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = BrandPinkText, // text-safe shade of BrandPink on light surfaces
    onPrimary = SurfaceLight,
    background = BackgroundLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = BackgroundLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
)

private val DarkColors = darkColorScheme(
    primary = BrandPrimary,
    onPrimary = SurfaceLight,
    background = BackgroundDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
)

/**
 * App-wide Compose theme. Light-first (clean, Instagram-inspired) with a dark
 * variant that follows the system. Wires the brand palette, typography, and the
 * large-rounded shape set. The gradient is intentionally NOT part of the color
 * scheme — it lives only in [ReelPilotGradient].
 */
@Composable
fun ReelPilotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = ReelPilotTypography,
        shapes = ReelPilotShapes,
        content = content,
    )
}
