package com.r4reetik.reelpilot.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.data.OnboardingStep
import com.r4reetik.reelpilot.ui.components.signLine
import com.r4reetik.reelpilot.ui.theme.PanelShape
import com.r4reetik.reelpilot.ui.theme.SignBlack
import com.r4reetik.reelpilot.ui.theme.SignYellow

/** Visual/interaction state of a single onboarding step. */
enum class StepState { DONE, CURRENT, LOCKED }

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
 * One step of the setup list. Only the current step is open and shows its [body]; its number is
 * a location sign, "you are here". Finished steps are the quietest, so the eye lands on what's
 * left to do, and steps still to come stay fully readable.
 */
@Composable
fun StepCard(
    index: Int,
    title: String,
    state: StepState,
    modifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isCurrent = state == StepState.CURRENT
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (isCurrent) 3.dp else 1.dp)
                .background(if (isCurrent) colors.onBackground else colors.outlineVariant),
        )
        // One TalkBack stop: "Step 2, Turn on Reel Pilot, heading, Current step".
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    heading()
                    stateDescription = when (state) {
                        StepState.DONE -> "Done"
                        StepState.CURRENT -> "Current step"
                        StepState.LOCKED -> "Locked"
                    }
                }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepNumber(index, state)
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                style = if (isCurrent) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                color = if (isCurrent) colors.onBackground else colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (state == StepState.DONE) {
                Spacer(Modifier.width(12.dp))
                Text(
                    "Done",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics {}, // already in the row's state
                )
            }
        }
        if (isCurrent) {
            body()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StepNumber(index: Int, state: StepState) {
    val colors = MaterialTheme.colorScheme
    val panel = when (state) {
        StepState.CURRENT -> Modifier.background(SignBlack, PanelShape).signLine(3.dp)
        StepState.LOCKED -> Modifier.border(1.5.dp, colors.outline, PanelShape)
        StepState.DONE -> Modifier
    }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 40.dp, minHeight = 40.dp)
            .then(panel)
            // Spoken as "Step N" (not "check mark"); the state is on the title row.
            .clearAndSetSemantics { contentDescription = "Step $index" },
        contentAlignment = Alignment.Center,
    ) {
        if (state == StepState.DONE) {
            CheckGlyph(colors.onSurfaceVariant)
        } else {
            Text(
                text = index.toString(),
                color = if (state == StepState.CURRENT) SignYellow else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun CheckGlyph(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 3.dp.toPx()
        val corner = Offset(size.width * 0.38f, size.height * 0.80f)
        drawLine(color, Offset(size.width * 0.10f, size.height * 0.52f), corner, stroke, StrokeCap.Square)
        drawLine(color, corner, Offset(size.width * 0.92f, size.height * 0.20f), stroke, StrokeCap.Square)
    }
}
