package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A row that opens something. A [picture] goes in front, and an [action] of its own replaces the arrow. */
@Composable
fun LinkRow(title: String, line: String, picture: @Composable (() -> Unit)? = null, action: @Composable (() -> Unit)? = null, onClick: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                picture?.invoke()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Quiet(line)
                }
                if (action == null) Icon(Forward, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            action?.invoke()
        }
        Rule()
    }
}

/** The exercise's picture, small enough to sit beside its name. */
@Composable
fun Thumbnail(id: String, need: String) {
    val tone = toneOf(need)
    Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(tone.card).padding(6.dp), contentAlignment = Alignment.Center) {
        Picture(id, tone, Modifier.size(48.dp))
    }
}

/** A quiet button whose words line up with the text above it. */
@Composable
fun TextAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    TextButton(onClick, modifier.offset(x = (-12).dp).heightIn(min = 48.dp)) { Text(label, style = MaterialTheme.typography.labelMedium) }

/** Lets a sliding row run to the edges of the screen, past the [side] its page keeps free. */
fun Modifier.bleed(side: Dp) = layout { measurable, limits ->
    val extra = side.roundToPx() * 2
    val placed = measurable.measure(limits.copy(minWidth = limits.maxWidth + extra, maxWidth = limits.maxWidth + extra))
    layout(limits.maxWidth, placed.height) { placed.place(-extra / 2, 0) }
}
