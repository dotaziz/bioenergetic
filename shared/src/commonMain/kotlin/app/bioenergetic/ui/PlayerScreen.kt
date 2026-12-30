package app.bioenergetic.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.bioenergetic.LocalPlatform
import app.bioenergetic.core.Feeling
import app.bioenergetic.session.Nature
import app.bioenergetic.session.PackState
import app.bioenergetic.session.Phase
import app.bioenergetic.session.Session
import app.bioenergetic.session.Sounds
import app.bioenergetic.session.Speaker
import kotlin.math.ceil

@Composable
fun PlayerScreen(session: Session, sounds: Sounds, onSounds: (Sounds) -> Unit, pulses: Boolean = false, before: Feeling? = null, onListen: (() -> Unit)? = {}, onLook: () -> Unit = {}, onEnd: (Feeling?, String) -> Unit) {
    val platform = LocalPlatform.current
    val voice = remember { platform.sound.voice() }
    voice.level = sounds.voice
    voice.speaker = sounds.speaker
    voice.pace = sounds.pace
    SideEffect { session.pace = sounds.pace }
    val listening = session.listening
    var after by remember { mutableStateOf<Feeling?>(null) }
    var note by remember { mutableStateOf("") }

    // By voice alone, the screen may go dark.
    KeepScreenOn(!listening)
    DisposableEffect(listening) { onDispose { voice.hush() } }
    LaunchedEffect(session, listening) {
        if (listening) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos {
            session.tick(((it - last) / 1e9f).coerceAtMost(0.1f))
            last = it
        }
    }
    val line = session.line
    LaunchedEffect(line, session.paused, sounds.voice > 0, listening) {
        if (line != null && !listening && !session.paused && sounds.voice > 0) voice.say(line) else voice.hush()
    }
    LaunchedEffect(session.cue) { if (pulses && !listening && session.cue != null && !session.paused) platform.pulse?.invoke() }
    val level by rememberUpdatedState(sounds.level)
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(InFront)
    val surrounded = inFront && !listening && (session.tuning || (session.phase != Phase.Watch && session.phase != Phase.Finished))
    LaunchedEffect(sounds.nature, surrounded) { if (surrounded) platform.sound.playNature(sounds.nature) { level } }

    fun end() {
        session.leave()
        onEnd(after, note)
    }
    fun rest() {
        session.paused = true
        session.resting = true
    }
    BackHandler {
        when {
            listening -> onLook()
            session.tuning -> session.tuned()
            session.resting || session.phase == Phase.Finished -> end()
            else -> rest()
        }
    }

    val calm = session.calm && !rememberTouchExploration()
    val extras by animateFloatAsState(if (calm) 0f else 1f, tween(if (calm) 1_400 else 250), label = "extras")
    val exercise = session.exercise
    ScreenFrame(
        title = when {
            listening -> "Voice only"
            session.tuning -> "Sound"
            session.phase == Phase.Finished -> "Done"
            else -> exercise.title
        },
        share = playerShare(session),
        titleSeen = { extras },
        action = {
            when {
                listening || session.tuning || session.resting -> Unit
                session.phase == Phase.Do -> TextButton(::rest) { Text("Too much?", style = MaterialTheme.typography.labelMedium) }
                session.phase == Phase.Watch || session.phase == Phase.Settle ->
                    TextButton(session::tune) { Text("Sound", style = MaterialTheme.typography.labelMedium) }
            }
        },
    ) {
        when {
            listening -> Panel(
                exercise.title, main = (if (session.paused) "Resume" else "Pause") to { session.paused = !session.paused },
                other = "Back to the guide" to onLook, last = "End session" to { session.end() },
            ) {
                Body("You can switch the screen off. The voice names each exercise, leads it, and goes on to the next one by itself.")
                Body("Pause or end from the lock screen or your headphones. If anything hurts or you feel dizzy, just stop.")
                if (session.count > 1) Quiet("Exercise ${session.index + 1} of ${session.count}")
            }
            session.tuning -> Panel(null, "sound", main = "Done" to session::tuned) {
                SoundChoice(sounds, onSounds) { voice.speaker = it; voice.say(line ?: exercise.cues.first().say) }
            }
            session.resting -> Panel("Stop here for a moment", main = "Continue" to {
                session.resting = false
                session.paused = false
            }, other = "Skip this exercise" to {
                session.resting = false
                session.advance()
            }, last = "End session" to ::end) {
                Body("Let go of the position slowly. Breathe normally and feel your feet or the floor under you.")
                Body("If your hands or face tingle, an ordinary breath will settle it. If you feel sharp pain, chest pain or faint, stop for today and get help.")
            }
            session.phase == Phase.Watch -> Panel(null, session.index, main = "Begin" to session::begin, other = "Skip" to session::advance, last = onListen?.let { "Voice only" to it }) {
                Body(exercise.purpose)
                if (exercise.equipment.isNotEmpty()) Labelled("You need", exercise.equipment)
                Labelled("Take care", exercise.cautions)
                Labelled("How to do it", exercise.steps)
                Quiet("Exercise ${exercise.number}, page ${exercise.page} of the book")
            }
            session.phase == Phase.Settle -> {
                Column(Modifier.weight(1f).scrollWithGuide(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spoken(line.orEmpty())
                    val count = ceil(session.settling).toInt()
                    if (count <= 3) Text("$count", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                }
                FilledTonalButton(session::start, Modifier.fillMaxWidth().heightIn(min = 68.dp), shape = RoundedCornerShape(34.dp)) {
                    Text("Start now", style = MaterialTheme.typography.titleLarge)
                }
            }
            session.phase == Phase.Do -> {
                Column(Modifier.weight(1f).scrollWithGuide(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(
                        progress = { session.seconds / exercise.seconds },
                        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = 0.35f + 0.65f * extras },
                        trackColor = MaterialTheme.colorScheme.secondaryContainer, drawStopIndicator = {},
                    )
                    Spoken(line.orEmpty())
                    if (!voice.available) Quiet("The voice cannot play right now, so follow the words here.")
                }
                val left = session.remaining.toInt()
                Row(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = extras },
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Quiet(
                        listOfNotNull(
                            "Round ${session.round} of ${session.rounds}".takeIf { session.rounds > 1 },
                            "Exercise ${session.index + 1} of ${session.count}".takeIf { session.count > 1 },
                        ).joinToString(", "),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Pause stays in sight and works at the first tap, even when the rest has faded.
                    Button(
                        { session.paused = !session.paused },
                        Modifier.weight(1.6f).heightIn(min = 68.dp).graphicsLayer { alpha = 0.6f + 0.4f * extras }, shape = RoundedCornerShape(34.dp),
                    ) {
                        Text(if (session.paused) "Resume" else "Pause", style = MaterialTheme.typography.titleLarge)
                    }
                    FilledTonalButton(
                        // Out of sight, a tap only brings the button back.
                        { if (!calm) session.tune() },
                        Modifier.weight(1f).heightIn(min = 68.dp).graphicsLayer { alpha = extras }, enabled = !calm, shape = RoundedCornerShape(34.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            disabledContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            disabledContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    ) {
                        Text("Sound", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            session.phase == Phase.Notice -> Panel(
                "Notice", main = (session.next?.let { "Next: ${it.title}" } ?: "Finish") to session::advance,
                other = ("Do it again" to session::again).takeIf { session.canRepeat },
            ) { exercise.notice.forEach { Body(it) } }
            else -> Panel("How do you feel now?", main = "Finish" to { onEnd(after, note) }) {
                before?.let { Quiet("You came in feeling ${it.label.lowercase()}.") }
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Feelings(after) { after = it }
                }
                WordField(note, "Note", "A few words, only for you", lines = 2, side = 0.dp) { note = it.take(500) }
                Body("Stand or sit for a moment before you move on. Feel your feet on the floor and let your breath come by itself.")
                Body("If strong feelings came up, give them time. Talking with someone you trust, or a therapist, can help.")
            }
        }
    }
}

@Composable
fun ColumnScope.Panel(
    title: String?,
    id: Any? = null,
    main: Pair<String, () -> Unit>,
    other: Pair<String, () -> Unit>? = null,
    last: Pair<String, () -> Unit>? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Each panel starts at the top, even when it replaces another one that was scrolled.
    val scroll = remember(title, main.first, id) { ScrollState(0) }
    Column(Modifier.weight(1f).scrollWithGuide(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface) }
        content()
        Spacer(Modifier.height(4.dp))
    }
    Button(main.second, Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp)) {
        Text(main.first, style = MaterialTheme.typography.labelLarge)
    }
    if (other != null || last != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOfNotNull(other, last).forEach { (label, action) ->
                TextButton(action, Modifier.heightIn(min = 48.dp)) { Text(label, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

/** Large enough to read from the floor or a couple of steps away. */
@Composable
private fun Spoken(text: String) = Text(
    text, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface,
)

@Composable
fun SoundChoice(sounds: Sounds, onChange: (Sounds) -> Unit, onTryVoice: (Speaker) -> Unit) {
    Text("In the background", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Nature.entries.forEach { Pill(it.label, it == sounds.nature, Role.RadioButton) { onChange(sounds.copy(nature = it)) } }
    }
    if (sounds.nature != Nature.Off) Level("Background volume", sounds.level) { onChange(sounds.copy(level = it)) }
    Text("Voice", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val pack = LocalPlatform.current.rememberVoicePack(Speaker.Gentle)
        val ready = pack?.state == PackState.Ready
        fun choose(speaker: Speaker) {
            onChange(sounds.copy(speaker = speaker))
            onTryVoice(speaker)
        }
        // Chosen by itself once it arrives, but only for someone who has just asked for it.
        var wanted by remember { mutableStateOf(false) }
        LaunchedEffect(ready) {
            if (ready && wanted) choose(Speaker.Gentle)
            wanted = false
        }
        Pill(Speaker.Warm.label, !ready || sounds.speaker == Speaker.Warm, Role.RadioButton) { choose(Speaker.Warm) }
        if (pack != null) Pill(if (ready) Speaker.Gentle.label else "Download ${Speaker.Gentle.label.lowercase()}", ready && sounds.speaker == Speaker.Gentle, if (ready) Role.RadioButton else Role.Button) {
            if (ready) choose(Speaker.Gentle)
            else if (pack.state !is PackState.Loading) {
                wanted = true
                pack.download()
            }
        }
        when (val state = pack?.state) {
            null, PackState.Ready -> Unit
            PackState.Missing -> Quiet("A second voice, about 13 MB.")
            is PackState.Loading -> LinearProgressIndicator(
                { state.part }, Modifier.fillMaxWidth().semantics { contentDescription = "Downloading the voice" },
                trackColor = MaterialTheme.colorScheme.secondaryContainer, drawStopIndicator = {},
            )
            PackState.WaitingForWifi -> {
                Quiet("The download is waiting for Wi-Fi.")
                TextButton(pack::allowMobileData) { Text("Use mobile data", style = MaterialTheme.typography.labelMedium) }
            }
            is PackState.Failed -> Quiet(state.reason)
        }
    }
    Text("Pace", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Usual" to false, "Slower" to true).forEach { (label, slow) ->
            Pill(label, slow == sounds.slow, Role.RadioButton) { onChange(sounds.copy(slow = slow)) }
        }
    }
    if (sounds.slow) Quiet("Speech and movement both slow down, except on the stool, which keeps its time limit.")
    Level("Voice volume", sounds.voice, { onTryVoice(sounds.speaker) }) { onChange(sounds.copy(voice = it)) }
    if (sounds.voice == 0f) Quiet("The voice is off. Every instruction still shows on screen.")
}

@Composable
private fun Level(label: String, value: Float, onDone: () -> Unit = {}, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Slider(
            value, onChange, Modifier.semantics { contentDescription = label }, onValueChangeFinished = onDone,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
}

/** The guide has most of the screen while moving, and steps back when there is something to read. */
fun playerShare(session: Session) =
    if ((session.phase == Phase.Do || session.phase == Phase.Settle) && !session.resting && !session.tuning && !session.listening) Share.MOVING else Share.READING

@Composable
fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)

@Composable
fun Quiet(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Labelled(label: String, lines: List<String>) {
    if (lines.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            lines.forEach { Quiet(it) }
        }
    }
}
