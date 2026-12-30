package app.bioenergetic.core

import app.bioenergetic.core.motion.Camera
import app.bioenergetic.core.motion.Clip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlannerTest {
    private fun exercise(id: String, seconds: Int = 65, gear: String? = null, partner: Boolean = false, then: String? = null) = Exercise(
        id, id, id, 1, "", "", seconds, "", "", emptyList(), emptyList(), emptyList(), equipment = listOfNotNull(gear),
        partner = partner, followUp = then, cues = emptyList(),
        clip = Clip(end = 1f, actors = emptyList(), camera = Camera(listOf(0f, 0f, 0f), 0f, 0f, 1f)),
    )

    private val exercises = listOf(
        exercise("bend"), exercise("warm"), exercise("arch", then = "bend"), exercise("stool", gear = "Firm stool", then = "bend"),
        exercise("rub", partner = true), exercise("tantrum"), exercise("rest"),
    ) + (1..60).map { exercise("more$it") }
    private val book = PlanBook(
        listOf(PlanStep("warm", 15), PlanStep("arch", 15)) + (1..60).map { PlanStep("more$it", if (it < 10) 30 else 60) } +
            listOf(PlanStep("stool", 30), PlanStep("rub", 30), PlanStep("missing", 15), PlanStep("rest", 15)),
        company = listOf("tantrum"),
    )
    private val planner = Planner(book, exercises.associateBy { it.id }, (exercises.map { it.id } + "missing").associateWith { "need" })
    private fun ids(length: SessionLength, space: Space = Space()) = planner.plan(length, space).map { it.exercise.id }

    @Test fun sessionsKeepToTheirTimeAndGrow() {
        val times = SessionLength.entries.filter { it.minutes != null }.map { it to Planner.time(planner.plan(it, Space(true, true)).map { step -> step.exercise }) }
        times.forEach { (length, time) -> assertTrue(time <= length.minutes!! * 60, "$length takes $time s") }
        assertTrue(ids(SessionLength.Half).containsAll(ids(SessionLength.Quarter)))
        assertTrue(Planner.time(planner.plan(SessionLength.Hour, Space()).map { it.exercise }) > 55 * 60)
    }

    @Test fun startsWarmAndEndsAtRest() = SessionLength.entries.filter { it.minutes != null }.forEach {
        assertEquals("warm", ids(it).first())
        assertEquals("rest", ids(it).last())
    }

    @Test fun everyArchIsFollowedByTheBend() = SessionLength.entries.forEach { length ->
        val plan = ids(length, Space(stool = true, company = true))
        plan.forEachIndexed { i, id -> if (id == "arch" || id == "stool") assertEquals("bend", plan[i + 1]) }
    }

    @Test fun leavesOutWhatThePersonDoesNotHave() {
        val alone = ids(SessionLength.FullBook)
        assertTrue(listOf("stool", "rub", "tantrum", "missing").none { it in alone })
        val together = ids(SessionLength.FullBook, Space(stool = true, company = true))
        assertTrue(together.containsAll(listOf("stool", "rub", "tantrum")))
    }

    @Test fun swapsAreKeptAndCanBeUndone() {
        fun plan(vararg swaps: Pair<String, String>) = planner.plan(SessionLength.Half, Space(), Tailor(swaps = mapOf(*swaps)))
        val usual = plan().map { it.exercise.id }
        assertTrue("more1" in usual && "more40" !in usual)
        val swapped = plan("more1" to "more40", "more2" to Planner.LEFT_OUT)
        assertEquals("more1", swapped.single { it.exercise.id == "more40" }.origin)
        assertTrue(swapped.none { it.exercise.id == "more1" || it.exercise.id == "more2" })
        assertEquals(usual.size - 1, swapped.size)
        // A stand-in that has since become unsafe gives way to the usual one.
        val safe = planner.plan(SessionLength.Half, Space(), Tailor(avoid = setOf("more40"), swaps = mapOf("more1" to "more40")))
        assertTrue(safe.any { it.exercise.id == "more1" } && safe.none { it.exercise.id == "more40" })
    }

    @Test fun daysDifferButTheCoreStays() {
        val days = (1L..14L).map { day -> planner.plan(SessionLength.Half, Space(), Tailor(day = day)).map { it.exercise.id } }
        assertTrue(days.toSet().size > 7)
        days.forEach {
            assertEquals("warm", it.first())
            assertEquals("rest", it.last())
            assertTrue("arch" in it && it.size == it.toSet().size)
        }
    }

    @Test fun avoidingTheBendAvoidsEveryArch() {
        val plan = planner.plan(SessionLength.FullBook, Space(true, true), Tailor(avoid = setOf("bend"))).map { it.exercise.id }
        assertTrue(listOf("bend", "arch", "stool").none { it in plan })
    }
}
