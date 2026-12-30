package app.bioenergetic.data

import app.bioenergetic.core.Chapter
import app.bioenergetic.core.Content
import app.bioenergetic.core.Entry
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.core.GuidedBook
import app.bioenergetic.core.PathDay
import app.bioenergetic.core.PlanBook
import app.bioenergetic.core.Planner
import app.bioenergetic.core.ReadyMade
import app.bioenergetic.core.SafetyBook
import app.bioenergetic.core.SessionLength
import app.bioenergetic.core.Space
import app.bioenergetic.core.Tailor
import app.bioenergetic.core.motion.Pose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The exercises that are ready, and the poses they share. */
class Library(
    val poses: Map<String, Pose>,
    private val exercises: Map<String, Exercise>,
    val catalogue: List<Entry>,
    val chapters: List<Chapter>,
    /** What the guide says between exercises. */
    val lines: Map<String, String>,
    plan: PlanBook,
    private val guidedBook: GuidedBook,
    val safety: SafetyBook,
) {
    private val planner = Planner(plan, exercises, catalogue.associate { it.id to it.need })
    val size get() = exercises.size
    operator fun get(id: String) = exercises[id] ?: error("Missing exercise $id")
    fun guided(id: String) = exercises[id]
    fun entry(id: String) = catalogue.firstOrNull { it.id == id } ?: error("Missing entry $id")
    fun chapter(id: String) = chapters.firstOrNull { it.id == id } ?: error("Missing chapter $id")

    fun sequence(ids: List<String>) = planner.sequence(ids)
    fun turns(set: ExerciseSet) = planner.turns(set)
    fun turn(exercise: Exercise, rounds: Int = 1) = planner.turn(exercise, rounds)
    val needs get() = guidedBook.needs
    val path get() = guidedBook.path
    fun need(id: String) = needs.firstOrNull { it.id == id } ?: error("Missing need $id")
    fun plan(length: SessionLength, space: Space, tailor: Tailor = Tailor()) = planner.plan(length, space, tailor)
    fun plan(need: ReadyMade, length: SessionLength, space: Space, tailor: Tailor = Tailor()) = planner.plan(need, length, space, tailor)
    fun plan(day: PathDay, tailor: Tailor = Tailor()) = planner.plan(day, tailor)
    fun alternatives(id: String, used: Collection<String>, space: Space, avoid: Set<String>) = planner.alternatives(id, used, space, avoid)

    companion object {
        suspend fun load(content: ContentFiles) = withContext(Dispatchers.IO) {
            fun read(path: String) = content.open(path).bufferedReader().use { it.readText() }
            val files = content.list("exercises").filter { it.endsWith(".json") }
            Library(
                Content.poses(read("poses.json")),
                files.map { Content.exercise(read("exercises/$it")) }.associateBy { it.id },
                Content.catalogue(read("catalogue.json")),
                Content.chapters(read("reading.json")),
                Content.lines(read("lines.json")),
                Content.plan(read("plan.json")),
                Content.guided(read("guided.json")),
                Content.safety(read("safety.json")),
            )
        }
    }
}
