package com.r4reetik.reelpilot.ui.theme

import androidx.compose.ui.graphics.Brush

/**
 * The one brand gradient: purple -> pink -> orange, horizontal.
 *
 * Use SPARINGLY — primary CTAs only (see [GradientButton]) and the wordmark.
 * Do not paint large surfaces or secondary controls with it.
 */
val ReelPilotGradient: Brush = Brush.horizontalGradient(
    listOf(BrandPurple, BrandPink, BrandOrange)
)
