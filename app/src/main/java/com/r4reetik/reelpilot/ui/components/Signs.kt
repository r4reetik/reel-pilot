package com.r4reetik.reelpilot.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.ui.theme.PanelShape
import com.r4reetik.reelpilot.ui.theme.SignArrow
import com.r4reetik.reelpilot.ui.theme.SignBlack
import com.r4reetik.reelpilot.ui.theme.SignYellow

/** The smallest height of anything you can press (Android's minimum touch target). */
internal val TouchTarget = 48.dp

/** The arrow from a direction sign. Purely visual: the control around it carries the label. */
@Composable
fun ArrowGlyph(color: Color, modifier: Modifier = Modifier, height: Dp = 15.dp, pointsLeft: Boolean = false) {
    Canvas(modifier.size(width = height * SignArrow.ASPECT, height = height)) {
        val path = Path()
        SignArrow.trace(0f, 0f, size.width, size.height, pointsLeft, path::moveTo, path::lineTo)
        path.close()
        drawPath(path, color)
    }
}

/**
 * The outer edge of a yellow sign. Black where the page is light, which is what gives yellow an
 * outline there. On the black page that edge would only look like a gap, so it's yellow too.
 */
private val signEdge: Color
    @Composable get() = if (onBlackPage) SignYellow else SignBlack

private val onBlackPage: Boolean
    @Composable get() = MaterialTheme.colorScheme.background == SignBlack

/**
 * A location sign, "you are here": black, yellow lettering, and a yellow line set in from the
 * edge. Names the app or the screen you're on.
 */
@Composable
fun LocationSign(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(PanelShape)
            .background(SignBlack)
            .signLine(4.dp)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.headlineMedium, color = SignYellow)
    }
}

/**
 * The yellow line of a location sign, set in from its edge by [inset]. On the black page the
 * sign has no visible edge, so there the line itself sits on the page's margin.
 */
@Composable
internal fun Modifier.signLine(inset: Dp): Modifier =
    padding(if (onBlackPage) 0.dp else inset).border(2.dp, SignYellow, RoundedCornerShape(2.dp))

/** The top of a main screen: whose app this is, then the screen's title. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        LocationSign("Reel Pilot")
        Spacer(Modifier.height(20.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** The top of a sub-screen, set out like a sign array: the way back, then where you are. */
@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .focusRing(interactions)
                .clip(PanelShape)
                .background(SignYellow)
                .border(2.dp, signEdge, PanelShape)
                .clickable(interactions, ripple(color = SignBlack), role = Role.Button, onClick = onBack)
                .semantics { contentDescription = "Back" }
                .width(64.dp)
                .heightIn(min = TouchTarget)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) { ArrowGlyph(SignBlack, pointsLeft = true) }
        if (onBlackPage) Spacer(Modifier.width(6.dp))
        LocationSign(title, Modifier.fillMaxHeight().semantics(mergeDescendants = true) { heading() })
    }
}

/**
 * The action to take, as a direction sign. One per screen. [leads] adds the arrow: only when
 * the button takes you somewhere else, never for an action that happens right here.
 */
@Composable
fun SignButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, leads: Boolean = false) {
    PanelButton(text, onClick, modifier, fill = SignYellow, edge = signEdge, content = SignBlack, leads = leads)
}

/** A second choice: the same panel, without the yellow. */
@Composable
fun PlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, leads: Boolean = false) {
    val color = MaterialTheme.colorScheme.onBackground
    PanelButton(text, onClick, modifier, fill = Color.Transparent, edge = color, content = color, leads = leads)
}

@Composable
private fun PanelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    fill: Color,
    edge: Color,
    content: Color,
    leads: Boolean,
) {
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusRing(interactions)
            .clip(PanelShape)
            .background(fill)
            .border(2.dp, edge, PanelShape)
            .clickable(interactions, ripple(color = content), role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = content)
        if (leads) {
            Spacer(Modifier.width(16.dp))
            ArrowGlyph(content)
        }
    }
}

/** The quietest action: underlined text, so it reads as a link without relying on colour. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .focusRing(interactions)
            .clip(PanelShape)
            .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = TouchTarget)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            textDecoration = TextDecoration.Underline,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** A red sign: something is wrong and the app can't help until it's put right. */
@Composable
fun StopSign(title: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(MaterialTheme.colorScheme.error)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onError)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onError)
    }
}

/**
 * A thick outline, a little outside the control, while it has keyboard or switch-access focus.
 * Material only tints a focused control, which is easy to miss.
 */
@Composable
internal fun Modifier.focusRing(interactions: InteractionSource): Modifier {
    val focused by interactions.collectIsFocusedAsState()
    val color = MaterialTheme.colorScheme.primary
    if (!focused) return this
    return drawWithContent {
        drawContent()
        val width = 3.dp.toPx()
        val out = 2.dp.toPx() + width / 2
        drawRoundRect(
            color = color,
            topLeft = Offset(-out, -out),
            size = Size(size.width + out * 2, size.height + out * 2),
            cornerRadius = CornerRadius(7.dp.toPx()),
            style = Stroke(width),
        )
    }
}
