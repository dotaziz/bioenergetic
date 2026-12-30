package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Chapter
import app.bioenergetic.core.Entry
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.Turn

private enum class Side(val label: String) { About("About"), Method("How to do it"), Feeling("How it feels") }

@Composable
fun ExerciseScreen(
    turn: Turn, entry: Entry, idea: Chapter, followUp: String?, chosen: Boolean, warning: String?,
    onRounds: (Int) -> Unit, onChoose: (Boolean) -> Unit, onIdea: () -> Unit, onStart: () -> Unit, onBack: () -> Unit,
) {
    val exercise = turn.exercise
    ScreenFrame(exercise.title, Share.READING, action = { Back(onBack) }) {
        var side by rememberSaveable { mutableStateOf(Side.About) }
        Column(Modifier.weight(1f).scrollWithGuide(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(exercise.purpose, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Quiet("${exercise.position.replaceFirstChar(Char::uppercase)}, ${turn.seconds.asMinutes()}. " +
                    if (exercise.equipment.isEmpty()) "Nothing needed." else "You need: ${exercise.equipment.joinToString().lowercase()}.")
            }
            Rounds(turn, onRounds)
            // Outside the tabs, so nobody can miss it.
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Take care", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    warning?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
                    exercise.cautions.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(4.dp).selectableGroup(),
            ) {
                Side.entries.forEach {
                    val on = it == side
                    Text(
                        it.label,
                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .selectable(on, role = Role.Tab) { side = it }.padding(vertical = 13.dp),
                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            when (side) {
                Side.About -> {
                    Body(exercise.why)
                    followUp?.let { Part("What comes after") { Body("$it always follows, to undo the backward arch.") } }
                    LinkRow("The idea behind it", idea.title, onClick = onIdea)
                    Quiet("Exercise ${entry.number}, page ${entry.page} of The Way to Vibrant Health, in our own words.")
                }
                Side.Method -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Numbered(exercise.steps) }
                }
                Side.Feeling -> {
                    Part("You may feel") { exercise.feels.forEach { Body(it) } }
                    Part("Notice") { exercise.notice.forEach { Body(it) } }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton({ onChoose(!chosen) }, Modifier.weight(1f).heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp)) {
                Text(if (chosen) "In your set" else "Add to set", style = MaterialTheme.typography.labelLarge)
            }
            Button(onStart, Modifier.weight(1f).heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp)) {
                Text("Start", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** An exercise that has no guided movement yet. It says so plainly and offers something to do or read. */
@Composable
fun ComingScreen(entry: Entry, idea: Chapter, near: List<Entry>, onIdea: () -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) {
    PageFrame(entry.title, action = { Back(onBack) }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Text(entry.line, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Body("Your guide is still learning this one. Until then you will find it as exercise ${entry.number} on page ${entry.page} of The Way to Vibrant Health.")
            LinkRow("The idea behind it", idea.title, onClick = onIdea)
            if (near.isNotEmpty()) Part("Ready to do now") {
                near.forEach { LinkRow(it.title, it.line) { onOpen(it.id) } }
            }
        }
    }
}

@Composable
fun Back(onBack: () -> Unit) = TextButton(onBack) { Text("Back", style = MaterialTheme.typography.labelMedium) }

@Composable
fun Part(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
fun Numbered(steps: List<String>) = steps.forEachIndexed { i, step ->
    Row {
        Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Body(step)
    }
}
