package app.bioenergetic.desktop

import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Semaphore
import kotlin.test.fail

/** Keeps what is played. With [free] false, each write waits for [allow]. */
class FakeOutput(private val free: Boolean = true) : Output {
    val lines = CopyOnWriteArrayList<Line>()
    @Volatile var missing = false
    private val turns = Semaphore(0)

    fun allow(writes: Int) = turns.release(writes)

    override fun open(bufferMillis: Int): Output.Line {
        if (missing) throw NoOutput()
        if (lines.any { !it.closed }) overlapped = true
        return Line().also(lines::add)
    }

    @Volatile var overlapped = false

    inner class Line : Output.Line {
        private val chunks = CopyOnWriteArrayList<ShortArray>()
        @Volatile var closed = false
        @Volatile var drained = false
        val writes get() = chunks.size
        /** The left side; both are the same for a voice. */
        val left get() = chunks.flatMap { chunk -> (chunk.indices step 2).map { chunk[it] } }.toShortArray()

        override fun write(samples: ShortArray) {
            if (!free) turns.acquire()
            if (missing) throw NoOutput()
            chunks += samples.clone()
        }

        override fun drain() {
            drained = true
        }

        override fun close() {
            closed = true
        }
    }
}

fun eventually(what: String, test: () -> Boolean) {
    val end = System.nanoTime() + 10_000_000_000
    while (!test()) if (System.nanoTime() > end) fail("Never happened: $what") else Thread.sleep(2)
}

val content = File(System.getProperty("content") ?: "content")
