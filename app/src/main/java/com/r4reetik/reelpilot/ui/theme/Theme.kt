package com.r4reetik.reelpilot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

// How the sign colours map to Material's roles:
//   primary / onPrimary                    a control that is on (switch, slider)
//   primaryContainer / onPrimaryContainer  a yellow "this way" panel, the same in both themes
//   error / onError                        a red "stop" panel
//   outline                                the edge of a control; outlineVariant: a row line
// Every container role is set, so none of Material's default purple tints can show through.
internal val LightColors: ColorScheme = lightColorScheme(
    primary = SignBlack,
    onPrimary = SignYellow,
    primaryContainer = SignYellow,
    onPrimaryContainer = SignBlack,
    secondary = TextSecondaryLight,
    onSecondary = SignWhite,
    secondaryContainer = BlockLight,
    onSecondaryContainer = TextLight,
    tertiary = TextSecondaryLight,
    onTertiary = SignWhite,
    tertiaryContainer = BlockLight,
    onTertiaryContainer = TextLight,
    background = PageLight,
    onBackground = TextLight,
    surface = PageLight,
    onSurface = TextLight,
    surfaceVariant = BlockLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = PageLight,
    surfaceContainerLow = PageLight,
    surfaceContainer = BlockLight,
    surfaceContainerHigh = BlockLight,
    surfaceContainerHighest = BlockLight,
    outline = ControlLight,
    outlineVariant = RuleLight,
    error = SignRed,
    onError = SignWhite,
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = SignYellow,
    onPrimary = SignBlack,
    primaryContainer = SignYellow,
    onPrimaryContainer = SignBlack,
    secondary = TextSecondaryDark,
    onSecondary = SignBlack,
    secondaryContainer = BlockDark,
    onSecondaryContainer = TextDark,
    tertiary = TextSecondaryDark,
    onTertiary = SignBlack,
    tertiaryContainer = BlockDark,
    onTertiaryContainer = TextDark,
    background = PageDark,
    onBackground = TextDark,
    surface = PageDark,
    onSurface = TextDark,
    surfaceVariant = BlockDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = PageDark,
    surfaceContainerLow = PageDark,
    surfaceContainer = BlockDark,
    surfaceContainerHigh = BlockDark,
    surfaceContainerHighest = BlockDark,
    outline = ControlDark,
    outlineVariant = RuleDark,
    error = SignRed,
    onError = SignWhite,
)

/** App-wide Compose theme: follows the system's light or dark setting. */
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
