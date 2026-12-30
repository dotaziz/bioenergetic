package app.bioenergetic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import app.bioenergetic.data.ContentFiles
import app.bioenergetic.session.Sound
import app.bioenergetic.session.Speaker
import app.bioenergetic.session.VoicePack
import java.time.LocalTime

/** What the screens need from the system they run on. What a system cannot do is null, and its controls are left out. */
interface Platform {
    /** What to call the machine in a sentence: "phone" or "computer". */
    val device: String
    val files: ContentFiles
    val sound: Sound

    /** One soft pulse, for people who close their eyes. */
    val pulse: (() -> Unit)?

    /** The second voice, or null when this copy of the app does not offer it. */
    @Composable
    fun rememberVoicePack(speaker: Speaker): VoicePack?
}

/** Android works it out from the context. Desktop has to provide it. */
expect val LocalPlatform: ProvidableCompositionLocal<Platform>

/** The daily reminder. */
interface Reminders {
    /** Sets the next reminder, or cancels it when [time] is null. */
    fun plan(time: LocalTime?)

    /** Returns a function that asks to send reminders, if need be. [onAnswer] gets whether they are allowed. */
    @Composable
    fun rememberAsk(onAnswer: (Boolean) -> Unit): () -> Unit
}

internal expect fun warn(tag: String, message: String, error: Throwable? = null)
