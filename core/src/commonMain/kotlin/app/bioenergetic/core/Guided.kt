package app.bioenergetic.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A ready-made session for one need. */
@Serializable
data class ReadyMade(val id: String, val title: String, val line: String, val arc: List<PlanStep>)

/** One day of the beginner's path. */
@Serializable
data class PathDay(val title: String, val line: String, val ids: List<String>)

@Serializable
data class GuidedBook(val needs: List<ReadyMade>, val path: List<PathDay>)

/** How someone feels, and the [need] that suits it. Calm asks for nothing special. */
@Serializable
enum class Feeling(val label: String, val need: String?) {
    Tense("Tense", "shoulders"), Tired("Tired", "wake"), Restless("Restless", "ground"), Low("Low", "open"), Angry("Angry", "anger"), Calm("Calm", null)
}

/** What someone noticed after a session. [day] is an ISO date. */
@Serializable
data class Note(val day: String, val session: String, val before: Feeling? = null, val after: Feeling? = null, val text: String = "")

/** Something in the body that calls for care. [your] completes "You told us about ...". */
@Serializable
enum class Condition(val label: String, val your: String) {
    @SerialName("back") Back("Back trouble", "your back"),
    @SerialName("neck") Neck("Neck trouble", "your neck"),
    @SerialName("knees") Knees("Knee, hip or ankle trouble", "your knees, hips or ankles"),
    @SerialName("pregnancy") Pregnancy("Pregnancy", "your pregnancy"),
    @SerialName("heart") Heart("Heart trouble or high blood pressure", "your heart or blood pressure"),
    @SerialName("eyes") Eyes("Glaucoma or an eye problem", "your eyes"),
    @SerialName("surgery") Surgery("Recent surgery or injury", "your recent surgery or injury"),
}

@Serializable
data class Limits(val leaveOut: List<String> = emptyList(), val care: List<String> = emptyList())

/** Cautious rules, drawn from the warnings on each exercise. */
class SafetyBook(private val rules: Map<Condition, Limits>) {
    fun leaveOut(conditions: Set<Condition>) = conditions.flatMap { rules[it]?.leaveOut.orEmpty() }.toSet()

    /** What to say about [id], or null when nothing the person told us concerns it. */
    fun warning(id: String, conditions: Set<Condition>): String? {
        fun told(by: List<Condition>) = "You told us about ${by.joinToString(" and ") { it.your }}."
        val out = conditions.filter { id in rules[it]?.leaveOut.orEmpty() }
        if (out.isNotEmpty()) return "${told(out)} Planned sessions leave this one out. Ask your doctor before you try it."
        val care = conditions.filter { id in rules[it]?.care.orEmpty() }
        return if (care.isEmpty()) null else "${told(care)} Keep this one small, and stop if it hurts."
    }
}
