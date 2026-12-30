package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Chapter
import app.bioenergetic.data.Library

@Composable
fun ReadScreen(chapters: List<Chapter>, onOpen: (String) -> Unit, onIntro: () -> Unit, tabs: @Composable () -> Unit) {
    PageFrame("Read", action = {
        TextButton(onIntro) { Text("Intro and safety", style = MaterialTheme.typography.labelMedium) }
    }, footer = tabs) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            Body("The ideas behind the exercises, in short chapters. Each one ends with something to feel for yourself.")
            chapters.forEach { chapter ->
                Column(Modifier.fillMaxWidth().clickable { onOpen(chapter.id) }.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(chapter.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                    Quiet(chapter.line)
                    Box(Modifier.padding(top = 18.dp)) { Rule() }
                }
            }
            Box(Modifier.padding(vertical = 20.dp)) {
                Quiet("Written for this app, after The Way to Vibrant Health by Alexander and Leslie Lowen. The book goes much deeper.")
            }
        }
    }
}

@Composable
fun ChapterScreen(library: Library, chapter: Chapter, onExercise: (String) -> Unit, onChapter: (String) -> Unit, onBack: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val next = library.chapters.getOrNull(library.chapters.indexOf(chapter) + 1)
    PageFrame(chapter.title, action = { Back(onBack) }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(chapter.line, style = MaterialTheme.typography.titleLarge, color = colours.primary)
            chapter.paragraphs.forEach { Body(it) }
            Row(Modifier.height(IntrinsicSize.Min).padding(vertical = 8.dp)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(colours.tertiary))
                Text(chapter.feel, Modifier.padding(start = 20.dp), style = MaterialTheme.typography.headlineSmall, color = colours.onSurface)
            }
            if (chapter.exercises.isNotEmpty()) Part("Feel it") {
                chapter.exercises.forEach { id -> library.entry(id).let { LinkRow(it.title, it.line, { Thumbnail(id, it.need) }) { onExercise(id) } } }
            }
            next?.let { Part("Read on") { LinkRow(it.title, it.line) { onChapter(it.id) } } }
            Box(Modifier.padding(bottom = 24.dp)) { Quiet("Lowen writes about this from page ${chapter.page} of The Way to Vibrant Health.") }
        }
    }
}
