package app.bioenergetic.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Feeling

/** Tapping the chosen feeling again takes it back. */
@Composable
fun Feelings(chosen: Feeling?, onChoose: (Feeling?) -> Unit) =
    Feeling.entries.forEach { Pill(it.label, it == chosen, Role.RadioButton) { onChoose(it.takeIf { it != chosen }) } }

/** Choices on one line that runs past the edge of the screen when it must. */
@Composable
fun ChoiceRow(content: @Composable () -> Unit) = Row(
    Modifier.bleed(24.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp),
) { content() }
