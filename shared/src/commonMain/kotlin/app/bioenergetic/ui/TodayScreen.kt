package app.bioenergetic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.core.Feeling
import app.bioenergetic.core.Planner
import app.bioenergetic.core.ReadyMade
import app.bioenergetic.core.SessionLength
import app.bioenergetic.core.Turn

val SessionLength.label get() = when (this) {
    SessionLength.Quarter -> "15 min"
    SessionLength.Half -> "30 min"
    SessionLength.Hour -> "1 hour"
    SessionLength.TwoHours -> "2 hours"
    SessionLength.FullBook -> "Whole book"
}

@Composable
fun TodayScreen(
    path: Pair<String, String>?, onPath: () -> Unit, askHealth: Boolean, onHealth: () -> Unit,
    feeling: Feeling?, onFeeling: (Feeling?) -> Unit, suggestion: ReadyMade?, onNeed: (String) -> Unit, onNeeds: () -> Unit,
    length: SessionLength, plan: List<Exercise>, resume: Exercise?, set: ExerciseSet, mine: List<Turn>,
    onLength: (SessionLength) -> Unit, onStart: () -> Unit, onPlan: () -> Unit, onMine: () -> Unit, onChoose: () -> Unit, tabs: @Composable () -> Unit,
) {
    ScreenFrame("Today", Share.HOME, tabs = tabs) {
        Column(Modifier.weight(1f).scrollWithGuide(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (askHealth) LinkRow("Anything to take care of?", "One quick question, so sessions can suit your body", onClick = onHealth)
            // A suggestion moves the path further down, so the choice of time stays in view.
            val daily = @Composable { path?.let { (day, line) -> LinkRow(day, line, onClick = onPath) } }
            if (suggestion == null) daily()
            Text("How do you feel?", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            ChoiceRow { Feelings(feeling, onFeeling) }
            if (suggestion != null) LinkRow("Try: ${suggestion.title}", suggestion.line) { onNeed(suggestion.id) }
            else if (feeling != null) Quiet("Good. Any session will do, so take the time you have.")
            Text("How long do you have?", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            ChoiceRow {
                SessionLength.entries.forEach { Pill(it.label, it == length, Role.RadioButton) { onLength(it) } }
            }
            LinkRow("See the plan", plan.summary(), onClick = onPlan)
            if (suggestion != null) daily()
            LinkRow("Sessions for a need", "Tight shoulders, sleep, anger and more", onClick = onNeeds)
            if (mine.isEmpty()) LinkRow("Choose my own", "Pick the exercises you want today", onClick = onChoose)
            else LinkRow(set.name, "${mine.size.exercises()}, ${mine.sumOf { it.seconds }.asMinutes()}", onClick = onMine)
        }
        Button(onStart, Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp), enabled = plan.isNotEmpty()) {
            Text(if (resume == null) "Start" else "Continue: ${resume.title}", style = MaterialTheme.typography.labelLarge)
        }
    }
}

fun List<Exercise>.summary() = "${size.exercises()}, about ${Planner.time(this).asMinutes()} with time to watch and rest"
