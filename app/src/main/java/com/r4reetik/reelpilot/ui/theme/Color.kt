package com.r4reetik.reelpilot.ui.theme

import androidx.compose.ui.graphics.Color

// ---- Sign colours --------------------------------------------------------------
// The design language is borrowed from airport taxiway signs (FAA AIM 2-3-9 and 2-3-10),
// where a colour always means the same thing:
//   black with yellow lettering   you are here       screen titles, the current step
//   yellow with black lettering   this way           the action to take, back, previous, next
//   red with white lettering      stop               something is wrong and needs you
// Flat colour only: no gradients, no shadows. See docs/DESIGN.md.
//
// Mirrored in res/values/colors.xml for the icon and the floating controls, and checked
// against WCAG 2.2 by PaletteContrastTest.
val SignYellow = Color(0xFFFFC61A)
val SignBlack = Color(0xFF17191B)
val SignRed = Color(0xFFC4281C)
val SignWhite = Color(0xFFFFFFFF)

// ---- Light page ----------------------------------------------------------------
val PageLight = Color(0xFFFFFFFF)
val TextLight = SignBlack
val TextSecondaryLight = Color(0xFF4C5155)
/** Edges and thumbs of controls: 3:1 or better, because you need them to see the control. */
val ControlLight = Color(0xFF6A7075)
/** Lines between rows. Decoration only, so they can be faint. */
val RuleLight = Color(0xFFCFD3D6)
val BlockLight = Color(0xFFF1F2F3)

// ---- Dark page -----------------------------------------------------------------
val PageDark = SignBlack
val TextDark = Color(0xFFF4F5F5)
val TextSecondaryDark = Color(0xFFB4BABE)
val ControlDark = Color(0xFF8A9196)
val RuleDark = Color(0xFF3A3F43)
val BlockDark = Color(0xFF24282B)
