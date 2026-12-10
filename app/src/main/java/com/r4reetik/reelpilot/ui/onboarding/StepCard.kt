package com.r4reetik.reelpilot.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.data.OnboardingStep
import com.r4reetik.reelpilot.ui.theme.BrandPrimary

/** Visual state of an onboarding step. */
enum class StepState { LOCKED, CURRENT, DONE }

internal val SuccessGreen = Color(0xFF22C55E)

/**
 * Derives a step's [StepState] from whether it's completed and which step is
 * currently active (the first unmet one). Anything not done and not current is
 * shown locked/upcoming.
 */
internal fun stepStateOf(step: OnboardingStep, current: OnboardingStep, done: Boolean): StepState =
    when {
        done -> StepState.DONE
        step == current -> StepState.CURRENT
        else -> StepState.LOCKED
    }

/**
 * One Instagram-styled onboarding card: a status badge + title, then arbitrary
 * [body] content (explanation, walkthrough, action buttons supplied by caller).
 */
@Composable
fun StepCard(
    index: Int,
    title: String,
    state: StepState,
    modifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
) {
    val isCurrent = state == StepState.CURRENT
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (state == StepState.LOCKED) 0.55f else 1f),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = if (isCurrent) 2.dp else 0.dp,
        shadowElevation = if (isCurrent) 6.dp else 1.dp,
        border = BorderStroke(
            width = if (isCurrent) 2.dp else 1.dp,
            color = if (isCurrent) BrandPrimary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column(Modifier.padding(20.dp)) {
            // One TalkBack stop: "Step 2, Turn on Reel Pilot, heading, Current step".
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {
                    heading()
                    stateDescription = when (state) {
                        StepState.DONE -> "Done"
                        StepState.CURRENT -> "Current step"
                        StepState.LOCKED -> "Locked"
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepBadge(index = index, state = state)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(12.dp))
            body()
        }
    }
}

@Composable
private fun StepBadge(index: Int, state: StepState) {
    val background: Color
    val foreground: Color
    val label: String
    when (state) {
        StepState.DONE -> {
            background = SuccessGreen; foreground = Color.White; label = "✓"
        }
        StepState.CURRENT -> {
            background = MaterialTheme.colorScheme.primary; foreground = Color.White; label = index.toString()
        }
        StepState.LOCKED -> {
            background = MaterialTheme.colorScheme.outline
            foreground = MaterialTheme.colorScheme.onSurfaceVariant
            label = index.toString()
        }
    }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(background)
            // Spoken as "Step N" (not "check mark"); the state is on the title row.
            .clearAndSetSemantics { contentDescription = "Step $index" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = foreground,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
