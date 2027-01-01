package com.r4reetik.reelpilot.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Sign panels have barely softened corners, and everything you can press is a sign panel. */
val PanelShape = RoundedCornerShape(4.dp)

val ReelPilotShapes = Shapes(
    extraSmall = PanelShape,
    small = PanelShape,
    medium = PanelShape,
    large = PanelShape,
    extraLarge = PanelShape,
)
