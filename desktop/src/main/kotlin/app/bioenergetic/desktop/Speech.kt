package app.bioenergetic.desktop

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Mono speech at another pace but the same pitch, worked out as it is played, so that long lines start as
 * quickly as short ones. Overlaps short pieces, each taken from where it best continues the one before (WSOLA).
 */
internal class Speech(private val length: Int, private val pace: Float, private val source: (ShortArray) -> Int) {
    constructor(recording: OpusRecording, pace: Float) : this(recording.frames.toInt(), pace, recording::read)

    val size = (length / pace).roundToInt()
    private val original = ShortArray(length)
    private var known = 0
    private val some = ShortArray(RATE / 10)
    private val piece = ShortArray(HOP)
    private var from = 0
    private var made = 0
    private var given = 0

    init {
        require(pace > 0f) { "Pace must be above 0" }
    }

    /** Fills [into], with silence after the end. Returns false once there is no more. */
    fun read(into: ShortArray): Boolean {
        for (i in into.indices) {
            if (given == made && made < size) next()
            into[i] = if (given < made) piece[HOP - (made - given++)] else 0
        }
        return given < size
    }

    private fun next() {
        val natural = from + HOP
        val wanted = (made * pace).roundToInt()
        learn(maxOf(natural, wanted + SEARCH) + HOP)
        if (pace == 1f || made == 0) {
            for (i in 0 until HOP) piece[i] = at(made + i)
            from = made
        } else {
            from = (wanted - SEARCH..wanted + SEARCH step 4).maxBy { likeness(natural, it) }
            for (i in 0 until HOP) piece[i] = (at(natural + i) * (1 - RISE[i]) + at(from + i) * RISE[i]).toSample()
        }
        made += HOP
    }

    private fun learn(until: Int) {
        while (known < minOf(until, length)) {
            val count = source(some)
            some.copyInto(original, known, 0, count)
            known += count
            if (count < some.size) break
        }
    }

    private fun at(i: Int): Short = if (i in 0 until length) original[i] else 0

    /** How well the sound at [b] could stand in for the sound at [a]. */
    private fun likeness(a: Int, b: Int): Float {
        if (b < 0 || maxOf(a, b) + HOP > length) return -Float.MAX_VALUE
        var product = 0f
        var power = 1f
        for (i in 0 until HOP step 4) {
            product += original[a + i].toFloat() * original[b + i]
            power += original[b + i].toFloat() * original[b + i]
        }
        return product / sqrt(power)
    }

    private companion object {
        /** 15 ms: each piece is twice this long. */
        const val HOP = RATE * 15 / 1_000
        const val SEARCH = RATE * 8 / 1_000
        val RISE = FloatArray(HOP) { (0.5 - 0.5 * cos(PI * it / HOP)).toFloat() }
    }
}
