package com.r4reetik.reelpilot.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.theme.PanelShape
import kotlin.math.roundToInt

/** An opacity as shown and spoken, e.g. "90%". */
internal fun percent(value: Float): String = "${(value * 100).roundToInt()}%"

/** A slider for the opacity of a floating control, from the lowest that stays visible to solid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpacitySlider(
    value: Float,
    label: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    // The caller owns the value (the drag value, else the stored one); the state only mirrors it
    // so the thumb also follows a change made elsewhere. During a drag the two already agree.
    val state = remember { SliderState(value, /* steps: continuous */ 0, PrefsRepository.MIN_ALPHA..1f) }
    LaunchedEffect(value) { state.value = value }
    val interactions = remember { MutableInteractionSource() }
    Slider(
        state = state,
        onValueChange = {
            state.value = it
            onValueChange(it)
        },
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactions,
        thumb = {
            // The slider is as tall as its thumb, so this makes all of it a full touch target.
            Box(Modifier.height(TouchTarget), contentAlignment = Alignment.Center) {
                Thumb(Modifier.focusRing(interactions))
            }
        },
        track = { Track(it) },
        // Spoken as e.g. "Floating button opacity, 90%" — the same number as shown above it
        // (TalkBack would otherwise give a percentage of the 25–100% range).
        modifier = Modifier.semantics {
            contentDescription = label
            stateDescription = percent(value)
        },
    )
}

/** A fader cap: a block with a line across it. */
@Composable
private fun Thumb(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.size(width = 22.dp, height = 34.dp).background(colors.primary, PanelShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 4.dp, height = 20.dp).background(colors.onPrimary, RoundedCornerShape(1.dp)))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Track(state: SliderState) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val split = size.width * ((state.value - PrefsRepository.MIN_ALPHA) / (1f - PrefsRepository.MIN_ALPHA))
        drawRect(colors.primary, size = Size(split, size.height))
        // Thinner past the thumb, so the two halves differ by more than colour.
        val rest = size.height / 3
        drawRect(colors.outline, Offset(split, (size.height - rest) / 2), Size(size.width - split, rest))
    }
}
