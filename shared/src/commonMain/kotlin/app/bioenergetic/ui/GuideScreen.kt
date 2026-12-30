package app.bioenergetic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.bioenergetic.avatar.AvatarLook
import app.bioenergetic.avatar.Body
import app.bioenergetic.avatar.Face
import app.bioenergetic.avatar.Hair
import app.bioenergetic.avatar.Outfit
import app.bioenergetic.avatar.SkinTone
import app.bioenergetic.avatar.TopColour

@Composable
fun GuideScreen(look: AvatarLook, onChange: (AvatarLook) -> Unit, onDone: (() -> Unit)?, tabs: @Composable (() -> Unit)?) {
    ScreenFrame("Your guide", Share.READING, side = 0.dp, tabs = tabs, action = {
        if (onDone != null) TextButton(onDone) { Text("Done", style = MaterialTheme.typography.labelLarge) }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Choice("Body", Body.entries, look.body, { it.label }) { onChange(look.copy(body = it)) }
            Swatches("Skin", SkinTone.entries, look.skin, { it.label }, { it.swatch }) { onChange(look.copy(skin = it)) }
            Choice("Face", Face.entries, look.face, { it.label }) { onChange(look.copy(face = it)) }
            Choice("Hair", Hair.entries, look.hair, { it.label }) { onChange(look.copy(hair = it)) }
            if (look.body == Body.Woman) {
                Choice("Outfit", Outfit.entries, look.outfit, { it.label }) { onChange(look.copy(outfit = it)) }
            }
            if (look.wornOutfit == Outfit.Fitted) {
                Swatches("Top", TopColour.entries, look.top, { it.label }, { it.colour }) { onChange(look.copy(top = it)) }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            Modifier.selectableGroup().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Group(title) {
        options.forEach { option ->
            val on = option == selected
            Pill(label(option), on, Role.RadioButton) { onSelect(option) }
        }
    }
}

@Composable
private fun <T> Swatches(
    title: String, options: List<T>, selected: T,
    label: (T) -> String, colour: (T) -> Color, onSelect: (T) -> Unit,
) {
    val ring = MaterialTheme.colorScheme.primary
    Group(title) {
        options.forEach { option ->
            val on = option == selected
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .border(2.dp, if (on) ring else Color.Transparent, CircleShape)
                    .selectable(on, role = Role.RadioButton) { onSelect(option) }
                    .semantics { contentDescription = label(option) }
                    .padding(6.dp).clip(CircleShape).background(colour(option)),
            )
        }
    }
}
