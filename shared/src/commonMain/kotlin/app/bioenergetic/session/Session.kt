package app.bioenergetic.session

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bioenergetic.avatar.Performance
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.Turn
import app.bioenergetic.core.motion.Pose

enum class Phase { Watch, Settle, Do, Notice, Finished }

/** Walks through a list of exercises: watch, settle, do, notice, next. */
class Session(
    private val turns: List<Turn>,
    private val poses: Map<String, Pose>,
    private val lines: Map<String, String> = emptyMap(),
    from: Int = 0,
    /** Called with each exercise reached, and with null at the end. */
    private val onReach: (Exercise?) -> Unit = {},
    /** Called with the seconds spent moving, each time some have been. */
    private val onPractised: (Int) -> Unit = {},
) {
    var index by mutableIntStateOf(from)
        private set
    var phase by mutableStateOf(Phase.Watch)
        private set
    var paused by mutableStateOf(false)

    /** How fast the movement runs. The stool keeps its own time, because its limit is a real one. */
    var pace by mutableFloatStateOf(1f)
    private val tempo get() = if (exercise.needsStool) 1f else pace

    /** True while the voice leads alone and the screen may be off. */
    var listening by mutableStateOf(false)

    /** True once it was ended away from the screen. */
    var ended by mutableStateOf(false)
        private set

    /** True while the "Too much?" page is open. */
    var resting by mutableStateOf(false)

    /** True while the sound page is open. */
    var tuning by mutableStateOf(false)
        private set
    private var resumeAfterTuning = false

    /** Seconds left of the quiet moment before the movement starts. */
    var settling by mutableFloatStateOf(0f)
        private set
    private var settledOnce = false

    /** Seconds since the screen was last touched. */
    private var untouched by mutableFloatStateOf(0f)

    /** True once nobody has touched the screen for a while, so all but the essentials can fade. */
    val calm by derivedStateOf { phase == Phase.Do && !paused && !resting && untouched > CALM_AFTER }
    var seconds by mutableFloatStateOf(0f)
        private set

    /** Which time through the movement this is, from 1. */
    var round by mutableIntStateOf(1)
        private set
    var performance by mutableStateOf(perform())
        private set

    val count get() = turns.size
    val rounds get() = turns[index].rounds
    val canRepeat get() = turns[index].most > 1
    val exercise get() = turns[index].exercise
    val next get() = turns.getOrNull(index + 1)?.exercise
    val cue get() = exercise.cues.lastOrNull { it.at <= seconds }?.takeIf { phase == Phase.Do }
    /** What the voice is saying now. */
    val line get() = if (phase == Phase.Settle) lines[if (settledOnce) "between" else "settle"] else cue?.say
    val remaining get() = (exercise.seconds - seconds).coerceAtLeast(0f) / tempo

    private fun perform() = Performance(exercise.clip, poses) { seconds }

    fun tick(step: Float) {
        if (paused || phase == Phase.Notice || phase == Phase.Finished) return
        if (phase == Phase.Settle) {
            settling -= step
            if (settling <= 0f) start()
            return
        }
        seconds += if (phase == Phase.Do) step * tempo else step
        untouched += step
        if (phase == Phase.Do && seconds >= exercise.seconds) {
            onPractised((exercise.seconds / tempo).toInt())
            if (round < rounds) {
                round++
                seconds = 0f
            } else {
                seconds = exercise.seconds.toFloat()
                phase = Phase.Notice
            }
        }
    }

    fun touch() {
        untouched = 0f
    }

    /** Leaves time to settle, longer the first time. */
    fun begin() = settle(from = 1)

    /** One more time through the movement. */
    fun again() = settle(from = rounds)

    private fun settle(from: Int) {
        round = from
        seconds = 0f
        paused = false
        settling = if (settledOnce) 6f else 10f
        phase = Phase.Settle
    }

    fun start() {
        settledOnce = true
        seconds = 0f
        touch()
        phase = Phase.Do
    }

    fun tune() {
        resumeAfterTuning = !paused
        paused = true
        tuning = true
    }

    fun tuned() {
        tuning = false
        paused = !resumeAfterTuning
        touch()
    }

    /** Counts a movement stopped partway, unless it had hardly begun. */
    fun leave() {
        if (phase == Phase.Do && seconds >= 15f) onPractised((seconds / tempo).toInt())
    }

    fun end() {
        leave()
        ended = true
    }

    /** The voice's own page ends, and the screen takes over again. */
    fun look() {
        listening = false
        touch()
    }

    fun advance() {
        leave()
        paused = false
        if (next == null) {
            phase = Phase.Finished
            onReach(null)
        } else {
            index++
            round = 1
            seconds = 0f
            phase = Phase.Watch
            performance = perform()
            onReach(exercise)
        }
    }

    private companion object {
        const val CALM_AFTER = 5f
    }
}
