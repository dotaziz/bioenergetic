package app.bioenergetic.desktop

import app.bioenergetic.data.ContentFiles
import app.bioenergetic.session.Speaker
import app.bioenergetic.session.recordingName
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopVoiceTest {
    private val voices = File(content, "voice").listFiles()!!.sortedBy { it.length() }
    private val first = voices[20].readBytes()
    private val second = voices[30].readBytes()
    private val files = Files {
        when (it) {
            "voice/${recordingName("one")}.ogg" -> first
            "voice/${recordingName("two")}.ogg" -> second
            "voice-michael/${recordingName("two")}.ogg" -> first
            "voice/${recordingName("damaged")}.ogg" -> first.copyOf(first.size / 2)
            else -> null
        }
    }
    private val whole = OpusRecording(first).readAll()
    private val other = OpusRecording(second).readAll()

    private fun FakeOutput.Line.starts(with: ShortArray, frames: Int) =
        assertContentEquals(with.copyOf(frames), left.copyOf(frames))

    @Test fun `names a recording after its words`() {
        assertEquals("ba7816bf8f01cfea", recordingName("abc"))
        assertEquals(16, recordingName("Atme ruhig, später").length)
    }

    @Test fun `the recordings are named as this app names them`() {
        fun read(file: File) = Json.parseToJsonElement(file.readText()).jsonObject
        val exercises = File(content, "exercises").listFiles { file -> file.extension == "json" }!!.map(::read)
        val said = exercises.flatMap { it.getValue("cues").jsonArray }.map { it.jsonObject.getValue("say") } +
            exercises.map { it.getValue("notice").jsonArray.first() } + read(File(content, "lines.json")).values
        val names = voices.map { it.nameWithoutExtension }.toSet()
        val missing = said.map { it.jsonPrimitive.content }.toSet().filter { recordingName(it) !in names }
        assertTrue(missing.isEmpty(), "No recording for $missing")
    }

    @Test fun `plays a whole line and lets go of the device`() {
        val output = FakeOutput()
        val voice = DesktopVoice(files, output)
        voice.say("one")
        eventually("the line ends") { !voice.speaking }
        val line = output.lines.single()
        line.starts(whole, whole.size)
        assertTrue(line.drained)
        eventually("closed") { line.closed }
        assertTrue(voice.available)
    }

    @Test fun `say returns before anything is loaded`() {
        val gate = java.util.concurrent.CountDownLatch(1)
        val voice = DesktopVoice(Files { gate.await(); null }, FakeOutput())
        voice.say("one")
        assertTrue(voice.speaking)
        gate.countDown()
        eventually("it ends") { !voice.speaking }
    }

    @Test fun `pause holds the line and resume goes on from there`() {
        val output = FakeOutput(free = false)
        val voice = DesktopVoice(files, output)
        voice.say("one")
        output.allow(10)
        eventually("ten writes") { output.lines.firstOrNull()?.writes == 10 }
        voice.pause()
        output.allow(2)
        eventually("the device is free") { output.lines[0].closed }
        assertTrue(voice.speaking)
        Thread.sleep(50)
        assertEquals(1, output.lines.size)
        val stopped = output.lines[0].writes * CHUNK
        assertEquals(0, output.lines[0].left.last())

        output.allow(10_000)
        voice.resume()
        eventually("the line ends") { !voice.speaking }
        // After its first 20 ms, which fade in, the rest is exactly what was left.
        val rest = output.lines[1].left.drop(CHUNK).toShortArray()
        assertContentEquals(whole.copyOfRange(stopped + CHUNK, whole.size), rest.copyOf(whole.size - stopped - CHUNK))
    }

    @Test fun `hush ends a paused line`() {
        val output = FakeOutput(free = false)
        val voice = DesktopVoice(files, output)
        voice.say("one")
        output.allow(100)
        eventually("it plays") { output.lines.isNotEmpty() }
        voice.pause()
        eventually("the device is free") { output.lines[0].closed }
        voice.hush()
        assertFalse(voice.speaking)
        voice.resume()
        Thread.sleep(50)
        assertEquals(1, output.lines.size)
    }

    @Test fun `a new line replaces the one that is playing`() {
        val output = FakeOutput(free = false)
        val voice = DesktopVoice(files, output)
        voice.say("one")
        output.allow(5)
        eventually("five writes") { output.lines.firstOrNull()?.writes == 5 }
        voice.say("missing")
        voice.say("two")
        assertTrue(voice.speaking)
        output.allow(10_000)
        eventually("the line ends") { !voice.speaking }
        assertEquals(2, output.lines.size)
        assertTrue(output.lines[0].writes <= 7)
        output.lines[1].starts(other, other.size)
        assertFalse(output.overlapped)
        assertTrue(voice.available)
    }

    @Test fun `a missing or damaged recording is reported and the next line still plays`() {
        val output = FakeOutput()
        val voice = DesktopVoice(files, output)
        for (text in listOf("nothing here", "damaged")) {
            voice.say(text)
            eventually("it gives up") { !voice.speaking }
            assertFalse(voice.available)
            voice.say("one")
            eventually("the line ends") { !voice.speaking }
            assertTrue(voice.available)
        }
        assertEquals(2, output.lines.size)
    }

    @Test fun `without a sound device nothing breaks`() {
        val output = FakeOutput().apply { missing = true }
        val voice = DesktopVoice(files, output)
        voice.say("one")
        eventually("it gives up") { !voice.speaking }
        assertFalse(voice.available)
        output.missing = false
        voice.say("one")
        eventually("the line ends") { !voice.speaking }
        assertTrue(voice.available)
    }

    @Test fun `a device that goes away ends the line`() {
        val output = FakeOutput(free = false)
        val voice = DesktopVoice(files, output)
        voice.say("one")
        output.allow(3)
        eventually("three writes") { output.lines.firstOrNull()?.writes == 3 }
        output.missing = true
        output.allow(1)
        eventually("it gives up") { !voice.speaking }
        eventually("closed") { output.lines[0].closed }
        assertFalse(voice.available)
    }

    @Test fun `volume changes while playing, without a jump`() {
        val output = FakeOutput(free = false)
        val voice = DesktopVoice(files, output)
        voice.say("one")
        output.allow(20)
        eventually("twenty writes") { output.lines.firstOrNull()?.writes == 20 }
        voice.level = 0.5f
        output.allow(10_000)
        eventually("the line ends") { !voice.speaking }
        val heard = output.lines[0].left
        // The write that was waiting still had the old volume, and the one after it fades.
        for (i in 22 * CHUNK until whole.size) assertTrue(abs(heard[i] - whole[i] / 2) <= 1)
    }

    @Test fun `uses the chosen speaker, or the first one when it lacks the line`() {
        val output = FakeOutput()
        val voice = DesktopVoice(files, output)
        voice.speaker = Speaker.Gentle
        voice.say("two")
        eventually("the line ends") { !voice.speaking }
        output.lines[0].starts(whole, whole.size)
        voice.say("one")
        eventually("the line ends") { !voice.speaking }
        output.lines[1].starts(whole, whole.size)
    }

    @Test fun `slow speech keeps its pitch`() {
        val tone = ShortArray(RATE) { (10_000 * kotlin.math.sin(2 * Math.PI * 200 * it / RATE)).toInt().toShort() }
        var told = 0
        val speech = Speech(tone.size, 0.85f) { into ->
            minOf(into.size, tone.size - told).also { tone.copyInto(into, 0, told, told + it); told += it }
        }
        val slow = ShortArray(speech.size).also(speech::read)
        assertEquals(RATE / 0.85, slow.size.toDouble(), 1.0)
        fun rises(sound: ShortArray) = (1 until sound.size).count { sound[it - 1] < 0 && sound[it] >= 0 }
        assertEquals(200 / 0.85, rises(slow).toDouble(), 4.0)
        val steepest = (1 until slow.size - 2_000).maxOf { abs(slow[it] - slow[it - 1]) }
        assertTrue(steepest < 400, "jump of $steepest")
    }

    private companion object {
        const val CHUNK = RATE / 50
    }
}

private class Files(private val find: (String) -> ByteArray?) : ContentFiles {
    override fun open(path: String): InputStream = find(path)?.inputStream() ?: throw FileNotFoundException(path)
    override fun list(folder: String) = emptyList<String>()
}
