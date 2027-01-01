package com.r4reetik.reelpilot.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.ui.theme.PanelShape

/** A group of rows: a heavy line across the page, a title, and the rows. No box around it. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(MaterialTheme.colorScheme.onBackground))
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(4.dp))
        content()
    }
}

/** The thin line between two rows of a [Section]. */
@Composable
fun RowRule() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

/** A row's two texts: what it is, and what it does. */
@Composable
fun RowText(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(2.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A setting whose whole row toggles it, announced by TalkBack as one switch labelled by
 * [title] and [text].
 */
@Composable
fun SwitchRow(title: String, text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusRing(interactions)
            .toggleable(
                value = checked,
                interactionSource = interactions,
                indication = ripple(),
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, text, Modifier.weight(1f))
        Spacer(Modifier.width(20.dp))
        PanelSwitch(checked)
    }
}

/** A row that opens another screen: the arrow says so, and the whole row is the button. */
@Composable
fun LinkRow(title: String, text: String, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusRing(interactions)
            .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = TouchTarget)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, text, Modifier.weight(1f))
        Spacer(Modifier.width(20.dp))
        ArrowGlyph(MaterialTheme.colorScheme.onBackground)
    }
}

/**
 * The look of a switch. On: a filled track with the block to the right. Off: an empty outline
 * with the block to the left — so the state never depends on telling colours apart. The row
 * around it handles the touch and the semantics.
 */
@Composable
private fun PanelSwitch(checked: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 30.dp)
            .then(
                if (checked) {
                    Modifier.background(colors.primary, PanelShape)
                } else {
                    Modifier.border(2.dp, colors.outline, PanelShape)
                },
            )
            .padding(5.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .background(if (checked) colors.onPrimary else colors.outline, RoundedCornerShape(2.dp)),
        )
    }
}
