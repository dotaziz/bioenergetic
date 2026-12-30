package app.bioenergetic.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An exercise in the order it is best done, and the shortest session, in minutes, it belongs to. */
@Serializable
data class PlanStep(val id: String, @SerialName("from") val minutes: Int)

/** [arc] runs from warming up to rest. [company] lists exercises nobody should do alone, beyond those made for two, and [once] those never repeated. */
@Serializable
data class PlanBook(val arc: List<PlanStep>, val company: List<String> = emptyList(), val once: List<String> = emptyList())

/** What the person has today. Everything else needed is found in most homes. */
data class Space(val stool: Boolean = false, val company: Boolean = false)

/** An exercise in a plan. [origin] is the arc step it fills, or null when it cannot be swapped. */
data class Step(val exercise: Exercise, val origin: String?)

/** What makes a plan this person's own: exercises to [avoid], their [swaps], and the [day] that brings some variety. */
data class Tailor(val avoid: Set<String> = emptySet(), val swaps: Map<String, String> = emptyMap(), val day: Long? = null)

/** Builds sessions that keep to the time, the space and the order the book recommends. */
class Planner(private val book: PlanBook, private val ready: Map<String, Exercise>, private val needs: Map<String, String>) {
    private val everything = needs.keys.toList()

    /** The chosen exercises with every required follow-up put in place. */
    fun turns(set: ExerciseSet): List<Turn> = buildList {
        set.ids.forEachIndexed { i, id ->
            val exercise = ready[id] ?: error("Missing exercise $id")
            add(turn(exercise, set.rounds(id)))
            exercise.followUp?.takeIf { it != set.ids.getOrNull(i + 1) }?.let { add(turn(ready[it] ?: error("Missing exercise $it"))) }
        }
    }

    fun turn(exercise: Exercise, rounds: Int = 1) = most(exercise).let { Turn(exercise, rounds.coerceIn(1, it), it) }

    /** The stool has a limit of two minutes, and a backward arch asks a lot of the back. */
    private fun most(exercise: Exercise) = when {
        exercise.needsStool || exercise.id in book.once -> 1
        exercise.followUp != null -> 2
        else -> 5
    }

    fun sequence(ids: List<String>) = turns(ExerciseSet("", ids)).map { it.exercise }

    fun plan(length: SessionLength, space: Space, tailor: Tailor = Tailor()): List<Step> =
        if (length.minutes == null) spread(everything.filter { fits(it, space, tailor.avoid) }.map { it to null }) else build(book.arc, length.minutes, space, tailor)

    /** A ready-made session. It stays the same from day to day. */
    fun plan(need: ReadyMade, length: SessionLength, space: Space, tailor: Tailor = Tailor()): List<Step> =
        build(need.arc, length.minutes ?: SessionLength.Half.minutes!!, space, tailor.copy(day = null))

    /** One day of the path, without anything the person should avoid. */
    fun plan(day: PathDay, tailor: Tailor = Tailor()): List<Step> = spread(day.ids.filter { fits(it, Space(), tailor.avoid) }.map { it to null })

    private fun build(arc: List<PlanStep>, minutes: Int, space: Space, tailor: Tailor): List<Step> {
        var chosen = emptyList<String>()
        // Room is kept for the closing rest. Then come the shortest session's steps, then what this person's stool or company makes possible.
        val (steps, longer) = arc.filter { fits(it.id, space, tailor.avoid) }.partition { it.minutes <= minutes }
        fun add(step: PlanStep) {
            val more = arc.map { it.id }.filter { it in chosen || it == step.id }
            if (time(sequence(more)) <= minutes * 60) chosen = more
        }
        steps.sortedWith(compareBy({ it != steps.last() }, { it.minutes }, { fits(it.id, Space(), tailor.avoid) })).forEach(::add)
        // Safety answers can leave a gap, which steps from the longer sessions fill.
        longer.sortedBy { it.minutes }.forEach { if (time(sequence(chosen)) < minutes * 60 * 0.85) add(it) }
        val core = arc.filter { it.minutes == SessionLength.Quarter.minutes }.map { it.id }.toSet()
        val used = chosen.toMutableSet()
        val final = chosen.mapNotNull { id ->
            val swap = tailor.swaps[id]
            val other = when {
                swap == LEFT_OUT -> return@mapNotNull null
                swap != null -> swap.takeIf { it !in used && fits(it, space, tailor.avoid) }
                // Some of the steps beyond the core change from day to day.
                tailor.day != null && id !in core -> {
                    val roll = (id.hashCode() * 31L + tailor.day * 7919L).mod(9973)
                    alternatives(id, used, space, tailor.avoid).filter { ready.getValue(it).seconds <= ready.getValue(id).seconds }
                        .takeIf { roll % 3 == 0 && it.isNotEmpty() }?.let { it[roll / 3 % it.size] }
                }
                else -> null
            }
            other?.let(used::add)
            (other ?: id) to id
        }
        return spread(final)
    }

    private fun spread(ids: List<Pair<String, String?>>): List<Step> = buildList {
        ids.forEachIndexed { i, (id, origin) ->
            val exercise = ready.getValue(id)
            add(Step(exercise, origin))
            exercise.followUp?.takeIf { it != ids.getOrNull(i + 1)?.first }?.let { add(Step(ready.getValue(it), null)) }
        }
    }

    /** Exercises that can stand in for [id]: the same purpose and position, safe for this person, and not [used] already. */
    fun alternatives(id: String, used: Collection<String>, space: Space, avoid: Set<String>): List<String> {
        val exercise = ready.getValue(id)
        if (ready.values.any { it.followUp == id }) return emptyList()
        return book.arc.map { it.id }.filter { other ->
            val it = ready[other]
            it != null && other != id && other !in used && it.need() == exercise.need() && it.position == exercise.position &&
                (it.followUp == null) == (exercise.followUp == null) && it.seconds <= exercise.seconds + 20 && fits(other, space, avoid)
        }
    }

    private fun Exercise.need() = needs[id]

    private fun fits(id: String, space: Space, avoid: Set<String>): Boolean {
        val exercise = ready[id] ?: return false
        if (id in avoid || exercise.followUp != null && (exercise.followUp !in ready || exercise.followUp in avoid)) return false
        return (space.stool || !exercise.needsStool) && (space.company || !(exercise.partner || id in book.company))
    }

    companion object {
        /** A swap that takes the exercise away. */
        const val LEFT_OUT = ""

        /** Seconds spent around each movement: watching it, settling, and noticing how it felt. */
        const val AROUND = 35

        fun time(exercises: List<Exercise>) = exercises.sumOf { it.seconds + AROUND }
    }
}
