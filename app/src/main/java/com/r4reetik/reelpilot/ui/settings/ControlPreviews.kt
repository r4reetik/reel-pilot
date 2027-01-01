package com.r4reetik.reelpilot.ui.settings

import android.content.Context
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.instagram.Reaction
import com.r4reetik.reelpilot.overlay.ControlBarView
import com.r4reetik.reelpilot.overlay.FloatingButtonView

/**
 * Shows a control over white and black at once, because that's what decides how solid it has
 * to be: chats are light or dark, and reels are both.
 */
@Composable
fun LightAndDark(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .clearAndSetSemantics {}, // a picture of the control, not the control
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.matchParentSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().background(Color.White))
            Box(Modifier.weight(1f).fillMaxHeight().background(Color.Black))
        }
        content()
    }
}

/** The floating play button at [alpha]. */
@Composable
fun FloatingButtonPreview(alpha: Float) = ViewPicture(alpha) { FloatingButtonView(it) }

/** The control bar at [alpha], on a reel you reacted to. */
@Composable
fun ControlBarPreview(alpha: Float) = ViewPicture(alpha) { context ->
    ControlBarView(context).apply { setReactionState(Reaction.Emoji("\uD83D\uDE42")) }
}

/**
 * A picture of a floating control, drawn by the very view that floats over Instagram, so the
 * two can't drift apart. The view is never attached: it takes no touches and isn't read out.
 */
@Composable
private fun ViewPicture(alpha: Float, create: (Context) -> View) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = remember(context, density) {
        create(context).apply {
            val anySize = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            measure(anySize, anySize)
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }
    val size = with(density) { Modifier.size(view.width.toDp(), view.height.toDp()) }
    Canvas(size.alpha(alpha)) { drawIntoCanvas { view.draw(it.nativeCanvas) } }
}
