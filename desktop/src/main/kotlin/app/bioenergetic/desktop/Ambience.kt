package app.bioenergetic.desktop

import app.bioenergetic.data.ContentFiles
import app.bioenergetic.session.Nature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.lang.System.Logger.Level.WARNING
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Plays a nature sound until cancelled, then fades it out. Each pass fades into the next, so the loop has no seam. */
internal suspend fun playNature(files: ContentFiles, nature: Nature, output: Output, level: () -> Float) {
    val file = nature.file ?: return
    withContext(Dispatchers.IO) {
        try {
            val loop = Loop(files.open("sound/$file.ogg").use { it.readBytes() })
            var told = false
            while (isActive) {
                try {
                    output.open(BUFFER).use { play(loop, it, level) }
                } catch (error: NoOutput) {
                    if (!told) log.log(WARNING, "Cannot play $file yet", error)
                    told = true
                    // Headphones may be plugged in later.
                    delay(RETRY)
                }
            }
        } catch (error: IOException) {
            log.log(WARNING, "Cannot play $file", error)
        }
    }
}

private fun CoroutineScope.play(loop: Loop, line: Output.Line, level: () -> Float) {
    val chunk = ShortArray(CHUNK * 2)
    var gain = 0f
    var leaving = 1f
    while (leaving > 0.02f) {
        if (!isActive) leaving *= FADE_OUT
        val goal = level().let { it * it } * leaving
        loop.read(chunk)
        for (i in chunk.indices) chunk[i] = (chunk[i] * (gain + (goal - gain) * (i / 2 + 1) / CHUNK)).toSample()
        line.write(chunk)
        gain = goal
    }
    line.drain()
}

/** An endless stereo sound made from one recording. It also fades in at the very start. */
internal class Loop(private val file: ByteArray) {
    private var now = OpusRecording(file)
    private var next: OpusRecording? = null
    private var at = 0L
    private val fade = minOf(FADE, now.frames / 2)

    /** The number of frames after which the sound repeats. */
    val period = now.frames - fade
    private var one = ShortArray(0)
    private var two = ShortArray(0)

    init {
        if (now.channels != 2) throw IOException("A nature sound must be in stereo")
    }

    fun read(into: ShortArray) {
        if (one.size != into.size) {
            one = ShortArray(into.size)
            two = ShortArray(into.size)
        }
        var done = 0
        while (done < into.size / 2) {
            if (at == period) {
                // The next pass has faded in by the time this one has gone, so it takes over from there.
                next = OpusRecording(file)
            }
            val following = next
            val stop = if (following == null) period else now.frames
            val some = minOf((into.size / 2 - done).toLong(), stop - at).toInt()
            now.read(one, some)
            following?.read(two, some)
            for (i in 0 until some) {
                val a = power(at + i)
                val b = if (following == null) 0f else power(at + i - period)
                for (side in 0..1) into[2 * (done + i) + side] = (one[2 * i + side] * a + (if (following == null) 0f else two[2 * i + side] * b)).toSample()
            }
            done += some
            at += some
            if (following != null && at == now.frames) {
                now = following
                next = null
                at = fade
            }
        }
    }

    /** Equal power, so two overlapping passes stay as loud as one. */
    private fun power(frame: Long) = sin(minOf(frame, now.frames - frame, fade).toFloat() / fade * PI.toFloat() / 2)
}

private val log: System.Logger = System.getLogger("Ambience")
private const val FADE = 4L * RATE
private const val CHUNK = RATE / 50
private const val BUFFER = 250
private const val RETRY = 5_000L
/** Falls to 0.8 every 60 ms, as on Android: about a second in all. */
private val FADE_OUT = 0.8f.pow(CHUNK / (0.06f * RATE))
