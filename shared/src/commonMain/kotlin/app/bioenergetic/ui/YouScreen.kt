package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Note
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@Composable
fun YouScreen(practice: Map<LocalDate, Int>, today: LocalDate, notes: List<Note>, onForget: (Note) -> Unit, onClear: () -> Unit, onGuide: () -> Unit, onSettings: () -> Unit, tabs: @Composable () -> Unit) {
    var clearing by remember { mutableStateOf(false) }
    PageFrame("You", footer = tabs) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            Practice(practice, today)
            if (notes.isNotEmpty()) Noticed(notes, today, onForget)
            LinkRow("Your guide", "Choose their body, face, hair and clothes", onClick = onGuide)
            LinkRow("Settings", "Voice, sounds, colours and more", onClick = onSettings)
            if (practice.isNotEmpty()) {
                TextAction("Clear practice record") { clearing = true }
            }
        }
    }
    if (clearing) {
        AlertDialog(
            { clearing = false },
            title = { Text("Clear your practice record?", style = MaterialTheme.typography.headlineSmall) },
            text = { Quiet("Every noted day goes, and cannot be brought back. Your notes, sets and settings stay.") },
            confirmButton = { TextButton({ clearing = false; onClear() }) { Text("Clear", style = MaterialTheme.typography.labelLarge) } },
            dismissButton = { TextButton({ clearing = false }) { Text("Keep it", style = MaterialTheme.typography.labelLarge) } },
        )
    }
}

/** How sessions left someone feeling, in their own words. */
@Composable
private fun Noticed(notes: List<Note>, today: LocalDate, onForget: (Note) -> Unit) {
    var all by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("What you noticed", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        notes.take(if (all) notes.size else 3).forEach { note ->
            Column {
                val day = LocalDate.parse(note.day)
                val date = if (day == today) "Today" else day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy"))
                Quiet("$date, ${note.session}")
                val change = listOfNotNull(note.before?.let { "${it.label} before" }, note.after?.let { "${it.label} after" }).joinToString(", ").lowercase()
                if (change.isNotEmpty()) Text(change.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                if (note.text.isNotEmpty()) Body(note.text)
                TextAction("Delete", Modifier.semantics { contentDescription = "Delete note from $date" }) { onForget(note) }
                Rule()
            }
        }
        if (notes.size > 3) TextAction(if (all) "Show fewer" else "Show all ${notes.size}") { all = !all }
    }
}

/** The days someone practised. Nothing is counted in a row, and empty days say nothing. */
@Composable
private fun Practice(practice: Map<LocalDate, Int>, today: LocalDate) {
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    val days = practice.filterKeys { YearMonth.from(it) == month }
    val name = month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "LLLL" else "LLLL yyyy"))
    val summary = when (days.size) {
        0 -> if (practice.isEmpty()) "The days you practise will show here." else "No practice noted this month."
        1 -> "1 day, ${days.values.sum().asMinutes()} of movement"
        else -> "${days.size} days, ${days.values.sum().asMinutes()} of movement"
    }
    val colours = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(28.dp)).background(colours.secondaryContainer.copy(alpha = 0.55f)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text(name, style = MaterialTheme.typography.headlineSmall, color = colours.onSurface)
            Quiet(summary)
        }
        Column(
            Modifier.clearAndSetSemantics { contentDescription = "Practised on: " + days.keys.sorted().joinToString { "${it.dayOfMonth}" }.ifEmpty { "no days" } },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val locale = currentLocale()
            val first = WeekFields.of(locale).firstDayOfWeek
            Week { i -> Text(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW, locale), style = MaterialTheme.typography.labelMedium, color = colours.onSurfaceVariant) }
            val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
            repeat((lead + month.lengthOfMonth() + 6) / 7) { week ->
                Week { i ->
                    val day = week * 7 + i - lead + 1
                    if (day in 1..month.lengthOfMonth()) Day(day, month.atDay(day) in days, month.atDay(day) == today)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (practice.keys.any { YearMonth.from(it) < month }) {
                TextButton({ month = month.minusMonths(1) }) { Text("Earlier month", style = MaterialTheme.typography.labelMedium) }
            }
            if (month < YearMonth.from(today)) {
                TextButton({ month = month.plusMonths(1) }) { Text("Later month", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
private fun Week(day: @Composable (Int) -> Unit) = Row(Modifier.fillMaxWidth()) {
    repeat(7) { Box(Modifier.weight(1f).size(36.dp), contentAlignment = Alignment.Center) { day(it) } }
}

@Composable
private fun Day(number: Int, practised: Boolean, today: Boolean) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.size(34.dp).clip(CircleShape).background(if (practised) colours.primary else colours.surface.copy(alpha = 0f)), contentAlignment = Alignment.Center) {
        Text(
            "$number", style = if (today) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
            color = if (practised) colours.onPrimary else if (today) colours.primary else colours.onSurfaceVariant,
        )
    }
}
