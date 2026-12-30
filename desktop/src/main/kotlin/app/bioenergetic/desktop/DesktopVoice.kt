package app.bioenergetic.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bioenergetic.data.ContentFiles
import app.bioenergetic.session.Speaker
import app.bioenergetic.session.Voice
import app.bioenergetic.session.recordingName
import java.io.FileNotFoundException
import java.io.IOException
import java.lang.System.Logger.Level.WARNING
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Plays the cues recorded by tools/voice. Cues always stay on screen as well.
 * Nothing here waits: files and the sound device are handled on a thread that ends by itself when idle.
 */
class DesktopVoice(private val files: ContentFiles, private val output: Output = Speakers) : Voice {
    override var available by mutableStateOf(true)
        private set

    @Volatile override var speaker = Speaker.Warm
    @Volatile override var pace = 1f

    @Volatile override var speaking = false
        private set

    @Volatile override var level = 1f

    private class Cue(val text: String, val speaker: Speaker, val pace: Float)

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    @Volatile private var current: Cue? = null
    @Volatile private var paused = false

    /** One thread, so a new line starts only when the one before has gone quiet. */
    private val worker = ThreadPoolExecutor(1, 1, 2, TimeUnit.SECONDS, LinkedBlockingQueue()) {
        thread(start = false, isDaemon = true, name = "voice", block = it::run)
    }.apply { allowCoreThreadTimeOut(true) }

    override fun say(text: String) {
        val next = Cue(text, speaker, pace)
        become(next)
        worker.execute { perform(next) }
    }

    /** Stops the line and lets go of the sound device. */
    override fun hush() = become(null)

    /** Holds the line where it is. A new line, or [hush], ends the pause. */
    fun pause() = hold(true)

    fun resume() = hold(false)

    private fun become(next: Cue?) = lock.withLock {
        current = next
        speaking = next != null
        paused = false
        changed.signalAll()
    }

    private fun hold(on: Boolean) = lock.withLock {
        paused = on && current != null
        changed.signalAll()
    }

    private fun perform(cue: Cue) {
        if (current !== cue) return
        try {
            val speech = load(cue)
            var first = true
            while (awaitTurn(cue) && play(cue, speech, first)) first = false
            finish(cue, true)
        } catch (error: IOException) {
            log.log(WARNING, "Cannot play: ${cue.text}", error)
            finish(cue, false)
        }
    }

    private fun load(cue: Cue): Speech {
        val name = "${recordingName(cue.text)}.ogg"
        // A voice that is not on this computer gives way to the one that is always there.
        val file = try {
            files.open("${cue.speaker.folder}/$name")
        } catch (missing: FileNotFoundException) {
            if (cue.speaker == Speaker.Warm) throw missing
            files.open("${Speaker.Warm.folder}/$name")
        }
        val recording = OpusRecording(file.use { it.readBytes() })
        if (recording.channels != 1) throw IOException("A voice recording must be mono")
        return Speech(recording, cue.pace)
    }

    /** Plays until the end, a pause or another line. Returns true if there is more. The device is free again afterwards. */
    private fun play(cue: Cue, speech: Speech, first: Boolean): Boolean {
        val words = ShortArray(CHUNK)
        val both = ShortArray(CHUNK * 2)
        var gain = if (first) level else 0f
        // Decoded before the device opens, so that it never waits for the first words.
        var more = speech.read(words)
        output.open(BUFFER).use { line ->
            while (true) {
                val leaving = paused || current !== cue
                val goal = if (leaving) 0f else level
                for (i in 0 until CHUNK) {
                    val sample = (words[i] * (gain + (goal - gain) * (i + 1) / CHUNK)).toSample()
                    both[2 * i] = sample
                    both[2 * i + 1] = sample
                }
                line.write(both)
                gain = goal
                if (leaving || !more) break
                more = speech.read(words)
            }
            line.drain()
        }
        return more
    }

    /** Waits out a pause. Returns false once the line is no longer wanted. */
    private fun awaitTurn(cue: Cue): Boolean = lock.withLock {
        while (paused && current === cue) changed.await()
        current === cue
    }

    private fun finish(cue: Cue, played: Boolean) = lock.withLock {
        if (current !== cue) return@withLock
        available = played
        current = null
        paused = false
        speaking = false
    }

    private companion object {
        val log: System.Logger = System.getLogger("Voice")
        /** 20 ms, also the length of the fade that keeps a stop from clicking. */
        const val CHUNK = RATE / 50
        const val BUFFER = 80
    }
}
