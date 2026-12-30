package app.bioenergetic.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Turn

/** How many times to go through a movement, within what is safe for it. */
@Composable
fun Rounds(turn: Turn, onChange: (Int) -> Unit) {
    if (turn.most == 1) return Quiet("Once at a time, to keep this one safe.")
    val title = turn.exercise.title
    Row(verticalAlignment = Alignment.CenterVertically) {
        Step(Minus, "Fewer rounds: $title", turn.rounds > 1) { onChange(turn.rounds - 1) }
        Text(
            if (turn.rounds == 1) "1 round" else "${turn.rounds} rounds", Modifier.widthIn(min = 92.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface,
        )
        Step(Plus, "More rounds: $title", turn.rounds < turn.most) { onChange(turn.rounds + 1) }
    }
}

@Composable
private fun Step(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) =
    FilledTonalIconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = label }, enabled = enabled) {
        Icon(icon, contentDescription = null)
    }
