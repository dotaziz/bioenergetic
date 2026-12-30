package app.bioenergetic.core

import kotlinx.serialization.Serializable

/** Exercises a person put together. [rounds] holds only those done more than once. */
@Serializable
data class ExerciseSet(val name: String, val ids: List<String> = emptyList(), val rounds: Map<String, Int> = emptyMap()) {
    fun with(id: String) = if (id in ids) this else copy(ids = ids + id)
    fun without(id: String) = copy(ids = ids - id, rounds = rounds - id)
    fun rounds(id: String) = rounds[id] ?: 1
    fun withRounds(id: String, count: Int) = copy(rounds = if (count > 1) rounds + (id to count) else rounds - id)
}

/** An exercise in a session, done [rounds] times in a row and never more than [most]. */
data class Turn(val exercise: Exercise, val rounds: Int = 1, val most: Int = 1) {
    val seconds get() = exercise.seconds * rounds
}
