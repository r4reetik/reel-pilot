package com.r4reetik.reelpilot.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.r4reetik.reelpilot.ui.theme.ReelPilotGradient

/**
 * In-app previews of the floating button and media pill at a chosen opacity. These
 * are illustrative Compose mirrors — the real overlay (package `overlay`) is plain Views.
 */

private val PillBackground = Color(0xFF1A1A1C)
private val CloseGrey = Color(0xFFB9B9C0) // the overlay's ✕ colour

/** Small mirror of the floating play button at [alpha]. */
@Composable
fun FloatingButtonPreview(alpha: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(52.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(ReelPilotGradient),
        contentAlignment = Alignment.Center,
    ) {
        PlayGlyph(Modifier.size(20.dp))
    }
}

/** Small mirror of the media-control pill (‹ reaction › ✕) at [alpha]. */
@Composable
fun PillPreview(alpha: Float, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .alpha(alpha)
            .clip(RoundedCornerShape(percent = 50))
            .background(PillBackground)
            .size(width = 148.dp, height = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Chevron(pointsLeft = true)
        EmojiSlot()
        Chevron(pointsLeft = false)
        CloseGlyph()
    }
}

@Composable
private fun PlayGlyph(modifier: Modifier, color: Color = Color.White) {
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.24f)
            lineTo(size.width * 0.30f, size.height * 0.76f)
            lineTo(size.width * 0.80f, size.height * 0.50f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
private fun Chevron(pointsLeft: Boolean, color: Color = Color.White) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = h * 0.16f
        val tipX = if (pointsLeft) w * 0.30f else w * 0.70f
        val baseX = if (pointsLeft) w * 0.62f else w * 0.38f
        drawLine(color, Offset(baseX, h * 0.18f), Offset(tipX, h * 0.50f), stroke, StrokeCap.Round)
        drawLine(color, Offset(tipX, h * 0.50f), Offset(baseX, h * 0.82f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun CloseGlyph(color: Color = CloseGrey) {
    Canvas(Modifier.size(12.dp)) {
        val w = size.width
        val h = size.height
        val stroke = h * 0.16f
        drawLine(color, Offset(w * 0.15f, h * 0.15f), Offset(w * 0.85f, h * 0.85f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.85f, h * 0.15f), Offset(w * 0.15f, h * 0.85f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun EmojiSlot() {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color(0x33FFFFFF)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "🙂", fontSize = 13.sp)
    }
}
