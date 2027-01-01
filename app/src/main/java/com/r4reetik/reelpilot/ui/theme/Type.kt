package com.r4reetik.reelpilot.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Sign lettering: the condensed cut of Android's own font, in bold. It's on the phone
 * already, so it adds nothing to the APK. A phone without it falls back to the normal cut.
 */
private val SignLettering = FontFamily(
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Bold),
)

private fun sign(size: Int, line: Int) = TextStyle(
    fontFamily = SignLettering,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = line.sp,
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

/** Signs for titles and actions, plain text for everything you read. Nothing in capitals. */
val ReelPilotTypography = Typography(
    headlineLarge = sign(36, 40), // the screen's title
    headlineMedium = sign(26, 32), // a title on a sign
    headlineSmall = sign(24, 28), // a section, an onboarding step
    titleMedium = text(17, 24, FontWeight.SemiBold), // a row's title
    bodyLarge = text(16, 24),
    bodyMedium = text(15, 22),
    labelLarge = sign(20, 24), // a button
)
