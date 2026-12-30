package app.bioenergetic.desktop

import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusException
import io.github.jaredmdobson.concentus.OpusPacketInfo
import java.io.ByteArrayOutputStream
import java.io.IOException

/** 48 kHz whatever the source was. Concentus 1.0.2 also loses sound in some files when asked for less. */
internal const val RATE = 48_000

/** Reads an Ogg Opus file with one or two channels, a little at a time. */
internal class OpusRecording(private val file: ByteArray) {
    val channels: Int
    /** Length in frames, without the padding that Opus adds at both ends. */
    val frames: Long

    private val packets: List<ByteArray>
    private val decoder: OpusDecoder
    private val decoded: ShortArray
    private var packet = 0
    private var at = 0
    private var ready = 0
    private var skip: Int
    private var given = 0L

    init {
        val (all, end) = unpack()
        val head = all.firstOrNull()
        if (head == null || head.size < 19 || String(head, 0, 8, Charsets.ISO_8859_1) != "OpusHead") throw IOException("Not an Opus file")
        channels = head[9].toInt()
        if (channels !in 1..2 || head[18].toInt() != 0) throw IOException("Only mono and stereo Opus files can be played")
        skip = head.number(10, 2).toInt()
        packets = all.drop(2)
        // Many of our recordings claim to go on for up to 60 ms after their last packet.
        val packed = packets.sumOf { if (it.isEmpty()) 0L else OpusPacketInfo.getNumSamples(it, 0, it.size, RATE).toLong().coerceAtLeast(0) }
        frames = minOf(end, packed) - skip
        if (frames <= 0) throw IOException("The Opus file is empty")
        decoder = try {
            OpusDecoder(RATE, channels).apply { gain = head.number(16, 2).toShort().toInt() }
        } catch (error: OpusException) {
            throw IOException("Cannot start the Opus decoder", error)
        }
        decoded = ShortArray(LONGEST_PACKET * channels)
    }

    /** Fills [into] with whole frames and returns how many. Fewer than asked for means the end. */
    fun read(into: ShortArray, count: Int = into.size / channels): Int {
        var done = 0
        while (done < count && given < frames) {
            if (at == ready) {
                decodeNext()
                continue
            }
            val some = minOf((count - done).toLong(), (ready - at).toLong(), frames - given).toInt()
            decoded.copyInto(into, done * channels, at * channels, (at + some) * channels)
            at += some
            done += some
            given += some
        }
        return done
    }

    fun readAll(): ShortArray = ShortArray((frames * channels).toInt()).also { read(it) }

    private fun decodeNext() {
        val next = packets.getOrNull(packet++) ?: throw IOException("The Opus file ends too early")
        ready = try {
            decoder.decode(next, 0, next.size, decoded, 0, LONGEST_PACKET, false)
        } catch (error: OpusException) {
            throw IOException("Damaged Opus file", error)
        } catch (error: RuntimeException) {
            // Concentus reads past its arrays on some damaged packets.
            throw IOException("Damaged Opus file", error)
        }
        at = minOf(skip, ready)
        skip -= at
    }

    /** Takes the packets out of their Ogg pages. Also returns the position at the end of the last page. */
    private fun unpack(): Pair<List<ByteArray>, Long> {
        val found = mutableListOf<ByteArray>()
        val open = ByteArrayOutputStream()
        var end = 0L
        var page = 0
        while (page < file.size) {
            if (page + 27 > file.size || String(file, page, 4, Charsets.ISO_8859_1) != "OggS") throw IOException("Damaged Ogg file")
            val segments = file[page + 26].toInt() and 0xff
            var body = page + 27 + segments
            if (body > file.size) throw IOException("Damaged Ogg file")
            file.number(page + 6, 8).let { if (it >= 0) end = it }
            for (segment in 0 until segments) {
                val size = file[page + 27 + segment].toInt() and 0xff
                if (body + size > file.size) throw IOException("The Ogg file ends too early")
                open.write(file, body, size)
                body += size
                // A full segment means that the packet goes on in the next one, perhaps on another page.
                if (size < 255) {
                    found += open.toByteArray()
                    open.reset()
                }
            }
            page = body
        }
        return found to end
    }

    private fun ByteArray.number(from: Int, bytes: Int) =
        (bytes - 1 downTo 0).fold(0L) { sum, i -> (sum shl 8) or (this[from + i].toLong() and 0xff) }

    private companion object {
        /** 120 ms, the most that Opus allows. */
        const val LONGEST_PACKET = 5_760
    }
}
