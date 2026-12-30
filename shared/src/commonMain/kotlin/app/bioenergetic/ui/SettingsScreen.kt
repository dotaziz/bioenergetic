package app.bioenergetic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.bioenergetic.LocalPlatform
import app.bioenergetic.Reminders
import app.bioenergetic.data.Settings
import app.bioenergetic.data.TextSize
import app.bioenergetic.data.Theme
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun SettingsScreen(settings: Settings, sample: String, reminders: Reminders?, onChange: (Settings) -> Unit, onHealth: () -> Unit, onBack: () -> Unit) {
    val platform = LocalPlatform.current
    val voice = remember { platform.sound.voice() }
    voice.level = settings.sounds.voice
    DisposableEffect(Unit) { onDispose { voice.hush() } }
    var picking by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    val ask = reminders?.rememberAsk { granted ->
        picking = granted
        refused = !granted
    }

    PageFrame("Settings", action = { Back(onBack) }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SoundChoice(settings.sounds, { onChange(settings.copy(sounds = it)) }) {
                voice.speaker = it
                voice.pace = settings.sounds.pace
                if (settings.sounds.voice > 0f) voice.say(sample)
            }
            Rule()
            platform.pulse?.let { pulse ->
                Toggle("Vibrate when the guide moves on", "A soft pulse, for when your eyes are closed.", settings.pulse) {
                    onChange(settings.copy(pulse = it))
                    if (it) pulse()
                }
                Rule()
            }
            if (ask != null) {
                Toggle("Daily reminder", "One quiet note, and none on days you have practised.", settings.reminder != null) { on ->
                    if (on) ask() else onChange(settings.copy(reminder = null))
                }
                settings.reminder?.let {
                    TextButton({ picking = true }) {
                        Text("Around ${it.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))}. Change", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (refused) Quiet("Notifications are off for this app. You can allow them in your ${platform.device}'s settings.")
                Rule()
            }
            Text("Colours", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Theme.entries.forEach { Pill(if (it == Theme.Phone) "Same as ${platform.device}" else it.label, it == settings.theme, Role.RadioButton) { onChange(settings.copy(theme = it)) } }
            }
            Text("Text size", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextSize.entries.forEach { Pill(it.label, it == settings.text, Role.RadioButton) { onChange(settings.copy(text = it)) } }
            }
            Rule()
            LinkRow("Safety answers", settings.health?.takeIf { it.isNotEmpty() }?.joinToString { it.label } ?: "Nothing to take care of noted", onClick = onHealth)
            Quiet("There is no account, and nothing you choose or practise is sent to us.")
        }
    }
    if (picking) {
        TimeDialog(settings.reminder ?: LocalTime.of(7, 30), { picking = false }) {
            picking = false
            refused = false
            onChange(settings.copy(reminder = it))
        }
    }
}

@Composable
private fun Toggle(title: String, line: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on, role = Role.Switch, onValueChange = onChange),
    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Quiet(line)
    }
    val colours = MaterialTheme.colorScheme
    Switch(on, onCheckedChange = null, colors = SwitchDefaults.colors(uncheckedTrackColor = colours.surfaceVariant, uncheckedBorderColor = colours.outline))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(start: LocalTime, onClose: () -> Unit, onDone: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(start.hour, start.minute)
    AlertDialog(
        onClose,
        title = { Text("Remind me around", style = MaterialTheme.typography.headlineSmall) },
        text = { TimePicker(state) },
        confirmButton = { TextButton({ onDone(LocalTime.of(state.hour, state.minute)) }) { Text("Set reminder", style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onClose) { Text("Cancel", style = MaterialTheme.typography.labelLarge) } },
    )
}
