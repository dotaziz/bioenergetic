package app.bioenergetic.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecordingsTest {
    @Test fun `every recording decodes to its full length`() {
        val files = File(content, "voice").listFiles()!!.toList() + File(content, "sound").listFiles()!!
        val seconds = files.parallelStream().mapToDouble { file ->
            val recording = OpusRecording(file.readBytes())
            val sound = recording.readAll()
            assertEquals(recording.frames * recording.channels, sound.size.toLong(), file.name)
            assertEquals(0, recording.read(ShortArray(2)), file.name)
            assertTrue(sound.any { it > 1_000 || it < -1_000 }, "${file.name} is silent")
            sound.size.toDouble() / recording.channels / RATE
        }.sum()
        println("${files.size} files, ${seconds.toInt()} seconds of sound")
    }
}
