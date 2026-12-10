package com.r4reetik.reelpilot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.r4reetik.reelpilot.ui.theme.ReelPilotGradient

/**
 * The "Reel Pilot" wordmark — brand text painted with the gradient brush.
 * Original mark; uses no Instagram assets.
 */
@Composable
fun ReelPilotWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 34.sp,
) {
    Text(
        text = "Reel Pilot",
        modifier = modifier,
        style = MaterialTheme.typography.headlineLarge.copy(
            brush = ReelPilotGradient,
            fontWeight = FontWeight.ExtraBold,
            fontSize = fontSize,
        ),
    )
}
