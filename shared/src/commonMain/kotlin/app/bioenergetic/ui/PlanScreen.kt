package app.bioenergetic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.Planner
import app.bioenergetic.core.SessionLength
import app.bioenergetic.core.Space
import app.bioenergetic.core.Step

/** What a session holds, and what it needs, before anyone starts it. The parts that a session does not have are null. */
@Composable
fun PlanScreen(
    title: String, line: String?, plan: List<Step>, resume: Exercise?,
    space: Space?, onSpace: (Space) -> Unit,
    length: SessionLength?, onLength: (SessionLength) -> Unit,
    needOf: (String) -> String, swapped: Boolean, alternatives: (String) -> List<Exercise>, onSwap: (origin: String, to: String?) -> Unit, onResetSwaps: () -> Unit,
    onOpen: (String) -> Unit, onStart: () -> Unit, onRestart: () -> Unit, onBack: () -> Unit,
) {
    var swapping by remember { mutableStateOf<Step?>(null) }
    val exercises = plan.map { it.exercise }
    PageFrame(title, action = { Back(onBack) }, footer = {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
            Button(onStart, Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp), enabled = plan.isNotEmpty()) {
                Text(if (resume == null) "Start" else "Continue: ${resume.title}", style = MaterialTheme.typography.labelLarge)
            }
            if (resume != null) {
                TextButton(onRestart, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Start from the beginning", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    line?.let { Body(it) }
                    if (length != null) {
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(SessionLength.Quarter, SessionLength.Half).forEach { Pill(it.label, it == length, Role.RadioButton) { onLength(it) } }
                        }
                    }
                    if (plan.isEmpty()) Body("Nothing here suits what you told us to take care of. Try another session, or ask your doctor what is right for you.")
                    else Quiet(exercises.summary() + ".")
                    if (space != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("I have a stool", space.stool, Role.Checkbox) { onSpace(space.copy(stool = !space.stool)) }
                            Pill("Someone is with me", space.company, Role.Checkbox) { onSpace(space.copy(company = !space.company)) }
                        }
                    }
                    val gear = exercises.flatMap { it.equipment }.distinct()
                    if (gear.isNotEmpty()) Quiet("You need: ${gear.joinToString().lowercase()}.")
                    if (swapped) TextAction("Undo all my swaps", onClick = onResetSwaps)
                }
            }
            itemsIndexed(plan) { _, step ->
                val exercise = step.exercise
                val swap: (@Composable () -> Unit)? = if (step.origin == null) null else {
                    {
                        TextButton({ swapping = step }, Modifier.semantics { contentDescription = "Swap: ${exercise.title}" }) {
                            Text("Swap", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                LinkRow(exercise.title, exercise.purpose, { Thumbnail(exercise.id, needOf(exercise.id)) }, swap) { onOpen(exercise.id) }
            }
        }
    }
    swapping?.let { step ->
        val origin = step.origin ?: return@let
        fun choose(to: String?) {
            swapping = null
            onSwap(origin, to)
        }
        AlertDialog(
            { swapping = null },
            title = { Text("Instead of ${step.exercise.title.lowercase()}", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val others = alternatives(origin).filter { it.id != step.exercise.id }.take(4)
                    if (others.isEmpty()) Quiet("Nothing else does the same job here, but you can leave it out.")
                    others.forEach { LinkRow(it.title, it.purpose, { Thumbnail(it.id, needOf(it.id)) }) { choose(it.id) } }
                    if (step.exercise.id != origin) TextButton({ choose(null) }) { Text("Put back the usual one", style = MaterialTheme.typography.labelLarge) }
                }
            },
            confirmButton = { TextButton({ choose(Planner.LEFT_OUT) }) { Text("Leave it out", style = MaterialTheme.typography.labelLarge) } },
            dismissButton = { TextButton({ swapping = null }) { Text("Keep it", style = MaterialTheme.typography.labelLarge) } },
        )
    }
}
