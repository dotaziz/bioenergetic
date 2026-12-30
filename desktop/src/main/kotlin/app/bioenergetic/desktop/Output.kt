package app.bioenergetic.desktop

import java.io.IOException
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.SourceDataLine

/** Somewhere to play 16-bit stereo sound at [RATE]. */
fun interface Output {
    /** Throws [NoOutput] when the computer has nothing to play on. */
    fun open(bufferMillis: Int): Line

    interface Line : AutoCloseable {
        /** Waits until there is room. Throws [NoOutput] if the device has gone. */
        fun write(samples: ShortArray)

        /** Waits until everything written has been heard. */
        fun drain()

        /** Lets go of the device at once, dropping what has not been heard. */
        override fun close()
    }
}

class NoOutput(cause: Exception? = null) : IOException("No sound output", cause)

/** The computer's default speakers or headphones. */
object Speakers : Output {
    private val format = AudioFormat(RATE.toFloat(), 16, 2, true, false)

    override fun open(bufferMillis: Int): Output.Line {
        val line = try {
            AudioSystem.getSourceDataLine(format).also {
                it.open(format, RATE * bufferMillis / 1_000 * format.frameSize)
                it.start()
            }
        } catch (error: LineUnavailableException) {
            throw NoOutput(error)
        } catch (error: IllegalArgumentException) {
            // Java's way of saying that there is no device at all.
            throw NoOutput(error)
        }
        return Device(line)
    }

    private class Device(private val line: SourceDataLine) : Output.Line {
        private var bytes = ByteArray(0)

        override fun write(samples: ShortArray) {
            if (bytes.size != samples.size * 2) bytes = ByteArray(samples.size * 2)
            samples.forEachIndexed { i, sample ->
                bytes[2 * i] = sample.toByte()
                bytes[2 * i + 1] = (sample.toInt() shr 8).toByte()
            }
            if (line.write(bytes, 0, bytes.size) < bytes.size) throw NoOutput()
        }

        override fun drain() = line.drain()

        override fun close() {
            line.stop()
            line.flush()
            line.close()
        }
    }
}

internal fun Float.toSample() = toInt().coerceIn(-32_768, 32_767).toShort()
