package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Entry
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.core.Turn
import app.bioenergetic.data.Library

private enum class Need(val id: String, val title: String) {
    Ground("ground", "Feel steadier"), Breathe("breathe", "Breathe more freely"), Loosen("loosen", "Loosen up"),
    Express("express", "Let feelings move"), Partner("partner", "With someone you trust"),
}

enum class Order(val label: String) { Need("What I need"), Book("In book order") }

/** Browsing choices, kept while the reader visits an exercise and comes back. */
data class Browsing(val order: Order = Order.Need, val guidedOnly: Boolean = false, val search: String = "")

fun Int.exercises() = if (this == 1) "1 exercise" else "$this exercises"

fun Int.asMinutes() = when {
    this < 60 -> "$this sec"
    this < 150 * 60 -> "${(this + 30) / 60} min"
    else -> "${(this + 900) / 1800 / 2f} hours".replace(".0 ", " ")
}

@Composable
fun LibraryScreen(
    library: Library,
    set: ExerciseSet,
    browsing: Browsing,
    onBrowse: (Browsing) -> Unit,
    onOpen: (String) -> Unit,
    onChoose: (String, Boolean) -> Unit,
    onSet: () -> Unit,
    tabs: @Composable () -> Unit,
) {
    val found = library.catalogue.filter { entry ->
        (!browsing.guidedOnly || library.guided(entry.id) != null) && browsing.search.trim().let { word ->
            word.isEmpty() || entry.number.equals(word, true) || listOf(entry.title, entry.line, entry.section).any { word.lowercase() in it.lowercase() }
        }
    }
    val groups = when (browsing.order) {
        Order.Need -> Need.entries.map { need ->
            need.title to found.filter { it.need == need.id }.sortedBy { library.guided(it.id) == null }
        }
        Order.Book -> found.groupBy { it.section }.toList()
    }.filter { it.second.isNotEmpty() }
    val list = rememberLazyListState()
    var shownFor by rememberSaveable { mutableStateOf("") }
    val filters = "${browsing.order}${browsing.guidedOnly}${browsing.search}"
    LaunchedEffect(filters) {
        if (shownFor.isNotEmpty() && shownFor != filters) list.scrollToItem(0)
        shownFor = filters
    }

    PageFrame("Exercises", footer = {
        if (set.ids.isNotEmpty()) SetBar(set.name, library.turns(set), onSet)
        tabs()
    }) {
        WordField(browsing.search, "Search exercises", "Search shoulders, breath, 62") { onBrowse(browsing.copy(search = it)) }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Order.entries.forEach { order ->
                Pill(order.label, order == browsing.order, Role.RadioButton) { onBrowse(browsing.copy(order = order)) }
            }
            if (library.size < library.catalogue.size) Pill("Guided now", browsing.guidedOnly, Role.Checkbox) { onBrowse(browsing.copy(guidedOnly = !browsing.guidedOnly)) }
        }
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (groups.isEmpty()) item {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Body("Nothing matches those choices.")
                    TextButton({ onBrowse(Browsing(browsing.order)) }) { Text("Clear search and filters", style = MaterialTheme.typography.labelMedium) }
                }
            }
            groups.forEach { (title, entries) ->
                val need = entries.first().need.takeIf { browsing.order == Order.Need }
                item(key = "group:$title") {
                    Text(
                        title, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 10.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall, color = need?.let { toneOf(it).accent } ?: MaterialTheme.colorScheme.primary,
                    )
                }
                val (guided, others) = entries.partition { library.guided(it.id) != null }
                items(guided.chunked(2), key = { "cards:${it.first().id}" }) { pair ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max).padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { entry ->
                            ExerciseCard(
                                entry, library[entry.id], entry.id in set.ids, wide = pair.size == 1, { onOpen(entry.id) },
                                Modifier.weight(1f).fillMaxHeight(),
                            ) { onChoose(entry.id, it) }
                        }
                    }
                }
                items(others, key = { it.id }) { EntryRow(it) { onOpen(it.id) } }
            }
        }
    }
}

@Composable
private fun ExerciseCard(
    entry: Entry, exercise: Exercise, chosen: Boolean, wide: Boolean, onOpen: () -> Unit, modifier: Modifier, onChoose: (Boolean) -> Unit,
) {
    val tone = toneOf(entry.need)
    val card = modifier.clip(RoundedCornerShape(28.dp)).background(tone.card).clickable(onClickLabel = "Read about ${entry.title}", onClick = onOpen)
    val words = @Composable { room: Modifier ->
        Column(room) {
            Text(entry.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(entry.line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.weight(1f))
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(exercise.seconds.asMinutes(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = tone.accent)
                AddButton(entry.title, chosen, tone, onChoose)
            }
        }
    }
    if (wide) {
        Row(card.padding(16.dp)) {
            words(Modifier.weight(1f).fillMaxHeight())
            Picture(entry.id, tone, Modifier.padding(start = 12.dp).weight(1f).height(140.dp).align(Alignment.CenterVertically))
        }
    } else {
        Column(card.padding(16.dp)) {
            Picture(entry.id, tone, Modifier.fillMaxWidth().height(132.dp))
            words(Modifier.padding(top = 14.dp).weight(1f))
        }
    }
}

@Composable
private fun AddButton(title: String, chosen: Boolean, tone: Tone, onChoose: (Boolean) -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (chosen) tone.accent else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .toggleable(chosen, role = Role.Checkbox, onValueChange = onChoose).semantics { contentDescription = "$title in my set" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (chosen) Tick else Plus, contentDescription = null, tint = if (chosen) MaterialTheme.colorScheme.surface else tone.accent)
    }
}

/** An exercise whose guide is still to come: words only. */
@Composable
private fun EntryRow(entry: Entry, onOpen: () -> Unit) {
    Column(Modifier.clickable(onClickLabel = "Read about ${entry.title}", onClick = onOpen).padding(horizontal = 24.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Quiet(entry.line)
        }
        Rule()
    }
}

@Composable
private fun SetBar(name: String, turns: List<Turn>, onSet: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(start = 24.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                "${turns.size.exercises()}, ${turns.sumOf { it.seconds }.asMinutes()}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Button(onSet, Modifier.heightIn(min = 48.dp)) { Text("Review and start", style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
fun WordField(value: String, label: String, hint: String, modifier: Modifier = Modifier, lines: Int = 1, side: Dp = 24.dp, onChange: (String) -> Unit) {
    val colours = MaterialTheme.colorScheme
    BasicTextField(
        value, onChange, singleLine = lines == 1, minLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colours.onSurface), cursorBrush = SolidColor(colours.primary),
        modifier = modifier.fillMaxWidth().padding(horizontal = side).semantics { contentDescription = label },
    ) { field ->
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(colours.surfaceVariant).padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colours.onSurfaceVariant)
            field()
        }
    }
}

@Composable
fun Pill(label: String, on: Boolean, role: Role, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Text(
        label,
        Modifier.clip(RoundedCornerShape(24.dp)).background(if (on) colours.primary else colours.surfaceVariant)
            .then(if (role == Role.Checkbox) Modifier.toggleable(on, role = role) { onClick() } else Modifier.selectable(on, role = role, onClick = onClick))
            .padding(horizontal = 18.dp, vertical = 13.dp),
        style = MaterialTheme.typography.labelMedium, color = if (on) colours.onPrimary else colours.onSurfaceVariant,
    )
}
