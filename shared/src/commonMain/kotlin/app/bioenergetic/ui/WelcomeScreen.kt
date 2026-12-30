package app.bioenergetic.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/** Which movement the guide shows beside a page, and from which second. */
class Demo(val exercise: String, val start: Float)

enum class WelcomePage(val title: String, val button: String, val demo: Demo?) {
    What("Bioenergetics", "How it works", null),
    How("How it works", "What it can give you", Demo("e004", 12f)),
    Benefits("The benefits", "What to expect", Demo("e005", 6f)),
    Expect("What to expect", "Before you start", Demo("e001", 20f)),
    Safety("Before you start", "I understand", null),
}

@Composable
fun WelcomeScreen(page: WelcomePage, onPage: (WelcomePage) -> Unit, returning: Boolean, onDone: () -> Unit) {
    val previous = WelcomePage.entries.getOrNull(page.ordinal - 1)
    val next = WelcomePage.entries.getOrNull(page.ordinal + 1)
    BackHandler(previous != null || returning) { previous?.let(onPage) ?: onDone() }
    ScreenFrame(page.title, Share.READING, action = {
        when {
            returning -> TextButton(onDone) { Text("Close", style = MaterialTheme.typography.labelMedium) }
            page < WelcomePage.Safety -> TextButton({ onPage(WelcomePage.Safety) }) {
                Text("Skip intro", style = MaterialTheme.typography.labelMedium)
            }
        }
    }) {
        val step = page.ordinal + 1
        Row(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Step $step of ${WelcomePage.entries.size}" },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            WelcomePage.entries.forEach {
                val reached by animateColorAsState(
                    if (it <= page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer, tween(400), label = "step",
                )
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(reached))
            }
        }
        Panel(
            null, main = (if (next == null && returning) "Close" else page.button) to { next?.let(onPage) ?: onDone() },
            other = previous?.let { "Back" to { onPage(it) } },
        ) {
            when (page) {
                WelcomePage.What -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Logo(Modifier.size(72.dp))
                        Text(
                            "One energy, felt in the body and known in the mind.",
                            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Body("Bioenergetics works with your body and your feelings together. Dr Alexander Lowen developed it as a form of therapy, along with exercises people can do at home.")
                    Body("The idea is simple: stress and held-back feelings settle in the body as tight muscles and shallow breath. Moving, breathing and making sound help you let go.")
                }
                WelcomePage.How -> {
                    Labelled("Grounding", listOf("Feel your feet and legs, and let them carry you."))
                    Labelled("Breathing", listOf("Let your breath drop into your belly, without forcing it."))
                    Labelled("Vibration", listOf("Hold a gentle stretch until your muscles tremble and release."))
                    Labelled("Expression", listOf("Use your voice, face, arms and legs to let feelings move."))
                }
                WelcomePage.Benefits -> {
                    Body("People who practise often describe:")
                    Labelled("In the body", listOf("Looser shoulders, jaw, back and hips. Fuller breathing. More energy."))
                    Labelled("In yourself", listOf("Feeling calmer, steadier on your feet and closer to what you feel."))
                    Quiet("These come from Lowen's work and from people who practise. Scientific research is still limited, so treat this as self-care, not a cure.")
                }
                WelcomePage.Expect -> {
                    Labelled("Trembling is welcome", listOf("Your legs may shake during a stretch. Let them, and ease off if it is too much."))
                    Labelled("Tingling means slow down", listOf("Tingling in your hands or face comes from breathing more than you need. Breathe normally and it passes."))
                    Labelled("Feelings may come up", listOf("You might sigh, laugh or cry. You can pause at any time with \"Too much?\"."))
                    Labelled("Each exercise", listOf("Watch your guide, do it together, then notice how you feel. Wear loose clothes and go barefoot."))
                }
                WelcomePage.Safety -> {
                    Body("Talk to a doctor first if any of these apply to you:")
                    Quiet("Pregnancy. Heart trouble or high blood pressure. Epilepsy. Osteoporosis. Glaucoma or an eye problem. A recent injury or surgery. Back, neck or joint problems.")
                    Body("If you live with trauma, panic or a serious mental health condition, practise with a therapist's support.")
                    Body("Stop if you feel sharp pain, chest pain or faint. This app does not replace medical care or therapy.")
                }
            }
        }
    }
}
