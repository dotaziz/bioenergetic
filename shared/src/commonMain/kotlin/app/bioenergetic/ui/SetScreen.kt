package app.bioenergetic.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.data.Library

@Composable
fun SetScreen(
    library: Library, sets: List<ExerciseSet>, current: Int, warning: (String) -> String?, onChange: (ExerciseSet) -> Unit, onOpen: (Int) -> Unit,
    onNew: (String) -> Unit, onDelete: () -> Unit, onStart: () -> Unit, onAdd: () -> Unit, onBack: () -> Unit,
) {
    val set = sets[current]
    val turns = library.turns(set)
    var naming by remember { mutableStateOf<Naming?>(null) }
    var deleting by remember { mutableStateOf(false) }
    PageFrame(set.name, action = { Back(onBack) }, footer = {
        if (set.ids.isNotEmpty()) {
            Button(onStart, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp)) {
                Text("Start, ${turns.sumOf { it.seconds }.asMinutes()}", style = MaterialTheme.typography.labelLarge)
            }
        }
    }) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (sets.size > 1) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sets.forEachIndexed { i, it -> Pill(it.name, i == current, Role.RadioButton) { onOpen(i) } }
                }
            }
            TextButton({ naming = Naming.New }, (if (sets.size > 1) Modifier else Modifier.offset(x = (-12).dp)).heightIn(min = 48.dp)) {
                Text("New set", style = MaterialTheme.typography.labelMedium)
            }
        }
        naming?.let { kind ->
            NameSet(kind, if (kind == Naming.Rename) set.name else "", { naming = null }) {
                naming = null
                if (kind == Naming.New) onNew(it) else onChange(set.copy(name = it))
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            if (set.ids.isEmpty()) {
                Body("This set is empty. Add the exercises you want, in any order.")
            } else {
                val gear = turns.flatMap { it.exercise.equipment }.distinct()
                Quiet(if (gear.isEmpty()) "Nothing needed." else "You need: ${gear.joinToString().lowercase()}.")
            }
            set.ids.forEachIndexed { i, id ->
                val exercise = library[id]
                fun moved(to: Int) = set.copy(ids = set.ids.toMutableList().apply { add(to, removeAt(i)) })
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumbnail(id, library.entry(id).need)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(exercise.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                            Quiet(exercise.purpose)
                        }
                    }
                    warning(id)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                    exercise.followUp?.takeIf { it != set.ids.getOrNull(i + 1) }?.let {
                        Text(
                            "Then ${library[it].title.lowercase()}, added to undo the arch",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    FlowRow(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                        Rounds(library.turn(exercise, set.rounds(id))) { onChange(set.withRounds(id, it)) }
                        Row {
                            Move(Up, "Earlier: ${exercise.title}", i > 0) { onChange(moved(i - 1)) }
                            Move(Down, "Later: ${exercise.title}", i < set.ids.lastIndex) { onChange(moved(i + 1)) }
                            Move(Cross, "Remove: ${exercise.title}", true) { onChange(set.without(id)) }
                        }
                    }
                    Rule()
                }
            }
            FilledTonalButton(onAdd, Modifier.padding(top = 20.dp, bottom = 8.dp).heightIn(min = 52.dp)) {
                Text("Add exercises", style = MaterialTheme.typography.labelLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextAction("Rename") { naming = Naming.Rename }
                if (sets.size > 1) TextAction("Delete this set") { deleting = true }
            }
        }
    }
    if (deleting) {
        AlertDialog(
            { deleting = false },
            title = { Text("Delete ${set.name}?", style = MaterialTheme.typography.headlineSmall) },
            text = { Quiet("The exercises stay in the app. Only this list goes.") },
            confirmButton = { TextButton({ deleting = false; onDelete() }) { Text("Delete", style = MaterialTheme.typography.labelLarge) } },
            dismissButton = { TextButton({ deleting = false }) { Text("Keep it", style = MaterialTheme.typography.labelLarge) } },
        )
    }
}

private enum class Naming(val title: String, val action: String) { New("Name your new set", "Create"), Rename("Rename this set", "Save") }

@Composable
private fun NameSet(kind: Naming, start: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable(kind) { mutableStateOf(start) }
    val field = remember { FocusRequester() }
    LaunchedEffect(kind) { field.requestFocus() }
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(kind.title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        WordField(name, "Set name", "Morning", Modifier.focusRequester(field)) { name = it.take(24) }
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ onDone(name.trim()) }, Modifier.heightIn(min = 48.dp), enabled = name.isNotBlank()) {
                Text(kind.action, style = MaterialTheme.typography.labelMedium)
            }
            TextButton(onClose, Modifier.heightIn(min = 48.dp)) { Text("Cancel", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun Move(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colour = MaterialTheme.colorScheme.onSurfaceVariant
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled) {
        Icon(icon, contentDescription = label, tint = if (enabled) colour else colour.copy(alpha = 0.38f))
    }
}
