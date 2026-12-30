package app.bioenergetic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.Condition

/** What to be careful with. Asked once, and open to change in Settings. */
@Composable
fun HealthScreen(answers: Set<Condition>?, onSave: (Set<Condition>) -> Unit, onBack: (() -> Unit)?) {
    var chosen by remember { mutableStateOf(answers.orEmpty()) }
    PageFrame("Your health", action = { if (onBack != null) Back(onBack) }, footer = {
        Button(
            { onSave(chosen) }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp),
        ) { Text(if (chosen.isEmpty()) "None of these" else "Save", style = MaterialTheme.typography.labelLarge) }
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Does any of this apply to you now?", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Condition.entries.forEach {
                    Pill(it.label, it in chosen, Role.Checkbox) { chosen = if (it in chosen) chosen - it else chosen + it }
                }
            }
            if (chosen.isNotEmpty()) Body("Talk to your doctor before you begin. Planned sessions will leave out what may not suit you, and other exercises will carry a reminder.")
            Quiet("These are cautious rules of thumb, not medical advice, and a health professional has not checked them yet. Your answers stay out of cloud backups. You can change them in Settings.")
        }
    }
}
