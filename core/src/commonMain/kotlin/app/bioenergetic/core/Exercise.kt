package app.bioenergetic.core

import app.bioenergetic.core.motion.Clip
import app.bioenergetic.core.motion.Pose
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A line the guide says [at] seconds after the movement starts. */
@Serializable
data class Cue(val at: Float, val say: String)

@Serializable
data class Exercise(
    val id: String,
    /** Number in the book, such as "4" or "19-A". */
    val number: String,
    val title: String,
    /** Page in the reader's own copy of the book. */
    val page: Int,
    val section: String,
    val position: String,
    val seconds: Int,
    val purpose: String,
    /** What the exercise does and the idea behind it. */
    val why: String,
    /** Sensations people may have. None of them is a goal. */
    val feels: List<String>,
    val steps: List<String>,
    val notice: List<String>,
    val cautions: List<String> = emptyList(),
    val equipment: List<String> = emptyList(),
    val partner: Boolean = false,
    /** Exercise that must come straight after this one. */
    val followUp: String? = null,
    /** The second of the clip that shows the exercise best, for its picture. */
    val still: Float = 0f,
    val cues: List<Cue>,
    val clip: Clip,
) {
    /** Said before the movement when nobody is looking at the screen. tools/voice builds the same sentence. */
    val intro get() = listOfNotNull(
        "$title.", "${position.replaceFirstChar(Char::uppercase)}.", equipment.takeIf { it.isNotEmpty() }?.let { "You need: ${it.joinToString()}." }, cautions.joinToString(" "),
    ).joinToString(" ")
    val needsStool get() = equipment.any { "stool" in it.lowercase() }
}

/** One line about every exercise in the book, whether or not it is animated yet. */
@Serializable
data class Entry(
    val id: String, val number: String, val title: String, val section: String,
    val page: Int, val need: String, val line: String, val idea: String,
)

@Serializable
data class Chapter(
    val id: String, val title: String, val line: String, val page: Int,
    val paragraphs: List<String>, val feel: String, val exercises: List<String>,
)

object Content {
    private val json = Json { ignoreUnknownKeys = false }
    fun exercise(text: String): Exercise = json.decodeFromString(text)
    fun lines(text: String): Map<String, String> = json.decodeFromString(text)
    fun catalogue(text: String): List<Entry> = json.decodeFromString(text)
    fun chapters(text: String): List<Chapter> = json.decodeFromString(text)
    fun guided(text: String): GuidedBook = json.decodeFromString(text)
    fun safety(text: String) = SafetyBook(json.decodeFromString<Map<Condition, Limits>>(text))
    fun notes(text: String): List<Note> = json.decodeFromString(text)
    fun writeNotes(notes: List<Note>): String = json.encodeToString(notes)
    fun sets(text: String): List<ExerciseSet> = json.decodeFromString(text)
    fun write(sets: List<ExerciseSet>): String = json.encodeToString(sets)
    fun plan(text: String): PlanBook = json.decodeFromString(text)
    fun poses(text: String): Map<String, Pose> = json.decodeFromString(text)
}
