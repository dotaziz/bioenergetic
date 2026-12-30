package app.bioenergetic.session

import androidx.compose.runtime.Stable
import java.security.MessageDigest

enum class Nature(val label: String, val file: String?) {
    Rain("Rain", "rain"), Waves("Waves", "waves"), Leaves("Leaves", "leaves"), Off("Off", null)
}

/** Who speaks, and the folder with their recordings. A voice with a [pack] is a separate download. */
enum class Speaker(val label: String, val folder: String, val pack: String? = null) {
    Warm("Warm woman", "voice"), Gentle("Gentle man", "voice-michael", "voice_gentle")
}

/** How loud things are, from 0 to 1. A voice of 0 leaves only the words on screen. */
data class Sounds(val voice: Float = 1f, val nature: Nature = Nature.Rain, val level: Float = 0.5f, val speaker: Speaker = Speaker.Warm, val slow: Boolean = false) {
    val pace get() = if (slow) SLOW else 1f
}

/** Slow enough to notice, without dragging the voice out. */
private const val SLOW = 0.85f

/** Everything a person hears. */
interface Sound {
    /** A voice of its own for each screen that speaks. The screen hushes it when it leaves. */
    fun voice(): Voice

    /** Plays a nature sound until cancelled. Each pass fades into the next, so the loop has no seam. */
    suspend fun playNature(nature: Nature, level: () -> Float)
}

/** Plays the cues recorded by tools/voice. Cues always stay on screen as well. Used from the main thread only. */
@Stable
interface Voice {
    /** False when the last line could not be played. Snapshot state, because the screen shows it. */
    val available: Boolean
    var speaker: Speaker
    var pace: Float

    /** True from the moment a line is asked for until it has been said. */
    val speaking: Boolean

    /** From 0 to 1. Takes effect at once. */
    var level: Float

    /** Replaces whatever is being said. */
    fun say(text: String)
    fun hush()
}

sealed interface PackState {
    data object Missing : PackState
    data class Loading(val part: Float) : PackState
    data object WaitingForWifi : PackState
    data object Ready : PackState
    data class Failed(val reason: String) : PackState
}

/** A voice that may have to be fetched first. */
@Stable
interface VoicePack {
    /** Snapshot state, because the screen follows it. */
    val state: PackState
    fun download()
    fun allowMobileData()
}

/** Leads a session by voice while the screen is off. */
interface VoiceOnly {
    fun start(session: Session, sounds: Sounds, ending: String)
    fun stop()
}

/** Recordings are named after their words, so an edited cue can never play the old sentence. */
fun recordingName(text: String) =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
