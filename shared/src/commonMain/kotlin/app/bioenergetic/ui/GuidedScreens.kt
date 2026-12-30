package app.bioenergetic.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.PathDay
import app.bioenergetic.core.ReadyMade

@Composable
fun NeedsScreen(needs: List<ReadyMade>, onOpen: (String) -> Unit, onBack: () -> Unit) = PageFrame("For a need", action = { Back(onBack) }) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
        needs.forEach { LinkRow(it.title, it.line) { onOpen(it.id) } }
    }
}

/** Fourteen small days. Any of them can be opened, and none of them is ever late. */
@Composable
fun PathScreen(path: List<PathDay>, done: Int, onOpen: (Int) -> Unit, onRestart: () -> Unit, onBack: () -> Unit) = PageFrame("First two weeks", action = { Back(onBack) }) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
        Body("Fourteen short sessions: grounding first, then breathing, then the bow. One a day is plenty. If you miss some days, carry on where you stopped.")
        path.forEachIndexed { i, day ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(i) }.padding(vertical = 14.dp).semantics { if (i < done) contentDescription = "Day ${i + 1}, ${day.title}, done" },
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Day ${i + 1}: ${day.title}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Quiet(day.line)
                }
                if (i < done) Icon(Tick, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Rule()
        }
        if (done > 0) TextAction("Start the path again", onClick = onRestart)
    }
}
