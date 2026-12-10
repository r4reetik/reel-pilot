package com.r4reetik.reelpilot.ui.theme

import androidx.compose.ui.graphics.Color

// ---- Brand gradient stops ----------------------------------------------------
// Original, Instagram-inspired (NOT Instagram's own assets). These appear ONLY
// via [ReelPilotGradient] — i.e. on primary CTAs ([GradientButton]) and the
// wordmark. Mirrored in res/values/colors.xml for the launcher mark.
val BrandPurple = Color(0xFF6D2EF5)
val BrandPink = Color(0xFFE3318E)
val BrandOrange = Color(0xFFFF9A3E)

// A single solid brand pick for non-gradient accents (Material `primary`).
val BrandPrimary = BrandPink

// BrandPink is only ~4.1:1 on white — short of the 4.5:1 that small text needs — and
// Material uses `primary` for text (text/outlined buttons, step numbers, white text on the
// current-step badge). So the LIGHT scheme's `primary` is this deeper shade of the same
// pink (~5.2:1 on white, ~5:1 on #FAFAFA). The gradient keeps BrandPink, and so do the
// non-text accents (switch tracks, sliders, the current-step border), via BrandPrimary.
val BrandPinkText = Color(0xFFC9237E)

// ---- Neutral light palette (clean, generous whitespace) ----------------------
val SurfaceLight = Color(0xFFFFFFFF)
val BackgroundLight = Color(0xFFFAFAFA)
val OnSurfaceLight = Color(0xFF121212)
val OnSurfaceVariantLight = Color(0xFF6B7280)
val OutlineLight = Color(0xFFE5E7EB)

// ---- Neutral dark palette ----------------------------------------------------
val SurfaceDark = Color(0xFF1A1A1C)
val BackgroundDark = Color(0xFF101012)
val OnSurfaceDark = Color(0xFFF2F2F3)
val OnSurfaceVariantDark = Color(0xFFA1A1AA)
val OutlineDark = Color(0xFF2E2E32)
