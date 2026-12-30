package app.bioenergetic.desktop

import app.bioenergetic.data.FolderFiles
import app.bioenergetic.session.Nature
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AmbienceTest {
    private val files = FolderFiles(content)

    @Test fun `the loop has no jump and no dip`() {
        for (nature in Nature.entries) {
            val file = File(content, "sound/${nature.file ?: continue}.ogg").readBytes()
            val original = OpusRecording(file).readAll()
            val usual = (2 until original.size).maxOf { abs(original[it] - original[it - 2]) }
            val loop = Loop(file)
            val frames = (loop.period * 2 + 10 * RATE).toInt()
            val sound = ShortArray(frames * 2)
            val chunk = ShortArray(RATE / 50 * 2)
            for (at in sound.indices step chunk.size) {
                loop.read(chunk)
                chunk.copyInto(sound, at, 0, minOf(chunk.size, sound.size - at))
            }
            fun step(frame: Int) = maxOf(abs(sound[2 * frame] - sound[2 * frame - 2]), abs(sound[2 * frame + 1] - sound[2 * frame - 1]))
            fun loudness(from: Int, to: Int) = sqrt((2 * from until 2 * to).sumOf { sound[it].toDouble() * sound[it] } / (2 * (to - from)))
            val all = loudness(4 * RATE, frames)
            for (pass in 1..2) {
                val from = (loop.period * pass).toInt()
                val to = from + 4 * RATE
                val largest = (from - RATE..to + RATE).maxOf(::step)
                val half = (from until to step RATE / 2).map { loudness(it, it + RATE / 2) / all }
                println("$nature pass $pass: largest step $largest (recording itself $usual), at the seam ${step(from)} and ${step(to)}, half-second loudness ${"%.2f".format(half.min())}..${"%.2f".format(half.max())} of average")
                assertTrue(largest <= usual * 1.1)
                assertTrue(loudness(from, to) / all in 0.7..1.4)
            }
            // The same moment of the next pass is the same sound.
            for (i in 0 until RATE) assertEquals(sound[2 * (5 * RATE + i)], sound[2 * (5 * RATE + i + loop.period.toInt())])
        }
    }

    @Test fun `fades in, follows the volume, and fades out when cancelled`() = runBlocking {
        val output = FakeOutput(free = false)
        var level = 1f
        val job = launch(Dispatchers.Default) { playNature(files, Nature.Rain, output) { level } }
        output.allow(300)
        eventually("six seconds") { output.lines.firstOrNull()?.writes == 300 }
        fun loudness(from: Int, to: Int) = output.lines[0].left.let { s -> sqrt((from * 960 until to * 960).sumOf { s[it].toDouble() * s[it] } / ((to - from) * 960)) }
        assertTrue(loudness(0, 10) < loudness(240, 300) / 5)
        level = 0.5f
        output.allow(100)
        eventually("two more") { output.lines[0].writes == 400 }
        val quiet = loudness(310, 400)
        assertEquals(0.25, quiet / loudness(240, 300), 0.12)
        output.allow(10_000)
        job.cancelAndJoin()
        val line = output.lines.single()
        assertTrue(line.closed && line.drained)
        val end = line.writes
        assertTrue(loudness(end - 2, end) < quiet * 0.1)
    }

    @Test fun `waits quietly without a sound device`() = runBlocking {
        val output = FakeOutput().apply { missing = true }
        val job = launch(Dispatchers.Default) { playNature(files, Nature.Rain, output) { 1f } }
        Thread.sleep(100)
        assertTrue(job.isActive)
        job.cancelAndJoin()
        assertTrue(output.lines.isEmpty())
    }

    @Test fun `a missing sound and Off end at once`() = runBlocking {
        val output = FakeOutput()
        playNature(FolderFiles(File(content, "none")), Nature.Rain, output) { 1f }
        playNature(files, Nature.Off, output) { 1f }
        assertTrue(output.lines.isEmpty())
    }
}
