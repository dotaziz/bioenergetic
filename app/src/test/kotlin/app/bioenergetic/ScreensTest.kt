package app.bioenergetic

import android.app.AlarmManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.bioenergetic.core.Condition
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.core.Feeling
import app.bioenergetic.core.Note
import app.bioenergetic.core.Planner
import app.bioenergetic.core.SessionLength
import app.bioenergetic.core.Space
import app.bioenergetic.core.Tailor
import app.bioenergetic.data.Library
import app.bioenergetic.data.Settings
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.data.TextSize
import app.bioenergetic.data.Theme
import app.bioenergetic.data.load
import app.bioenergetic.session.Narrator
import app.bioenergetic.session.Nature
import app.bioenergetic.session.Phase
import app.bioenergetic.session.Session
import app.bioenergetic.session.Sounds
import app.bioenergetic.session.Speaker
import app.bioenergetic.session.recordingName
import app.bioenergetic.ui.BioenergeticTheme
import app.bioenergetic.ui.Browsing
import app.bioenergetic.ui.ChapterScreen
import app.bioenergetic.ui.ComingScreen
import app.bioenergetic.ui.ExerciseScreen
import app.bioenergetic.ui.LibraryScreen
import app.bioenergetic.ui.PlayerScreen
import app.bioenergetic.ui.SetScreen
import app.bioenergetic.ui.WelcomePage
import app.bioenergetic.ui.WelcomeScreen
import app.bioenergetic.ui.YouScreen
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val library by lazy { runBlocking { Library.load(rule.activity) } }

    private fun play(): Session {
        val exercises = library.sequence(listOf("e004", "e062", "e005", "e083", "e095"))
        val session = Session(exercises.map(library::turn), library.poses, library.lines)
        // The player animates forever, so the test moves time by hand.
        rule.mainClock.autoAdvance = false
        rule.setContent { BioenergeticTheme { PlayerScreen(session, Sounds(voice = 0f, nature = Nature.Off), onSounds = {}, onEnd = { _, _ -> }) } }
        pass(100)
        return session
    }

    private fun pass(millis: Long) = rule.mainClock.advanceTimeBy(millis)

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        pass(300)
    }

    @Test
    fun everyExercisePlaysToTheEnd() {
        val session = play()
        repeat(session.count) { i ->
            assertEquals(i, session.index)
            tap("Begin")
            assertEquals(Phase.Settle, session.phase)
            pass(10_500)
            assertEquals(Phase.Do, session.phase)
            pass(session.exercise.seconds * 1000L + 500)
            assertEquals(Phase.Notice, session.phase)
            tap(session.next?.let { "Next: ${it.title}" } ?: "Finish")
        }
        rule.onNodeWithText("How do you feel now?").assertIsDisplayed()
    }

    @Test
    fun skippingAndStoppingAtAnyMoment() {
        val session = play()
        repeat(session.count) { i ->
            when (i % 3) {
                0 -> tap("Skip")
                1 -> {
                    tap("Begin")
                    tap("Start now")
                    pass(7_000L * i)
                    tap("Too much?")
                    tap("Continue")
                    tap("Too much?")
                    tap("Skip this exercise")
                }
                else -> {
                    tap("Begin")
                    tap("Start now")
                    tap("Pause")
                    val held = session.seconds
                    pass(3_000)
                    assertEquals(held, session.seconds, 0f)
                    tap("Resume")
                    pass(session.exercise.seconds * 1000L)
                    tap("Do it again")
                    tap("Start now")
                    tap("Too much?")
                    tap("Skip this exercise")
                }
            }
        }
        assertEquals(Phase.Finished, session.phase)
    }

    @Test
    fun controlsFadeUntilTheScreenIsTouched() {
        val session = play()
        tap("Begin")
        tap("Start now")
        assertFalse(session.calm)
        pass(8_000)
        assertTrue(session.calm)
        rule.onNodeWithText("Too much?").assertIsDisplayed()
        tap("Sound")
        assertFalse("a faded button must not act", session.tuning)
        session.touch()
        pass(500)
        assertFalse(session.calm)
        tap("Sound")
        assertTrue(session.tuning && session.paused)
        rule.onNodeWithText("Background volume").assertDoesNotExist()
        rule.onNodeWithContentDescription("Voice volume").assertIsDisplayed()
        tap("Done")
        assertFalse(session.tuning || session.paused)
        tap("Pause")
        pass(8_000)
        assertFalse("nothing fades while paused", session.calm)
    }

    @Test
    fun onboardingShowsEveryPageForwardsAndBack() {
        var page by mutableStateOf(WelcomePage.What)
        var done = false
        rule.setContent { BioenergeticTheme { WelcomeScreen(page, { page = it }, returning = false) { done = true } } }
        repeat(3) {
            WelcomePage.entries.dropLast(1).forEach { rule.onNodeWithText(it.button).performClick() }
            assertEquals(WelcomePage.Safety, page)
            repeat(WelcomePage.entries.size - 1) { rule.onNodeWithText("Back").performClick() }
            assertEquals(WelcomePage.What, page)
        }
        rule.onNodeWithText("Skip intro").performClick()
        rule.onNodeWithText("I understand").performClick()
        assertTrue(done)
    }

    @Test
    fun choosingExercisesBuildsASetWithItsFollowUps() {
        var chosen by mutableStateOf(ExerciseSet("Morning"))
        var browsing by mutableStateOf(Browsing(guidedOnly = true))
        rule.setContent {
            BioenergeticTheme {
                LibraryScreen(
                    library, chosen, browsing, { browsing = it }, {},
                    { id, on -> chosen = if (on) chosen.with(id) else chosen.without(id) }, {}, {},
                )
            }
        }
        rule.onNodeWithContentDescription("The bow in my set").performClick()
        assertEquals(listOf("e004"), chosen.ids)
        assertEquals(listOf("e004", "e001"), library.turns(chosen).map { it.exercise.id })
        rule.onNodeWithText("Morning").assertIsDisplayed()
        rule.onNodeWithText("2 exercises, 2 min").assertIsDisplayed()
        browsing = Browsing(search = "shoulder")
        rule.onNodeWithText("Shoulder roll").assertIsDisplayed()
        browsing = Browsing(search = "zzz")
        rule.onNodeWithText("Clear search and filters").performClick()
        assertEquals(Browsing(), browsing)
    }

    @Test
    fun aSetCanBeReorderedAndEmptied() {
        var settings by mutableStateOf(Settings(sets = listOf(ExerciseSet("My set", listOf("e004", "e001", "e062")))))
        rule.setContent {
            BioenergeticTheme {
                SetScreen(
                    library, settings.sets, settings.current, { null }, { settings = settings.withSet(it) }, { settings = settings.copy(current = it) },
                    { settings = settings.withNewSet(it) }, { settings = settings.withoutSet() }, {}, {}, {},
                )
            }
        }
        rule.onNodeWithContentDescription("Later: Forward bend").performClick()
        assertEquals(listOf("e004", "e062", "e001"), settings.set.ids)
        rule.onNodeWithText("Then forward bend, added to undo the arch").assertIsDisplayed()
        rule.onNodeWithContentDescription("More rounds: The bow").performClick()
        rule.onNodeWithContentDescription("More rounds: The bow").assertIsNotEnabled()
        assertEquals(mapOf("e004" to 2), settings.set.rounds)
        rule.onNodeWithText("New set").performClick()
        rule.onNodeWithContentDescription("Set name").performTextInput("Evening")
        rule.onNodeWithText("Create").performClick()
        assertEquals(listOf("My set", "Evening"), settings.sets.map { it.name })
        rule.onNodeWithText("This set is empty. Add the exercises you want, in any order.").assertIsDisplayed()
        rule.onNodeWithText("Delete this set").performClick()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("My set"), settings.sets.map { it.name })
        listOf("The bow", "Loosen your face", "Forward bend").forEach { rule.onNodeWithContentDescription("Remove: $it").performScrollTo().performClick() }
        assertEquals(ExerciseSet("My set"), settings.set)
        rule.onNodeWithText("This set is empty. Add the exercises you want, in any order.").assertIsDisplayed()
    }

    @Test
    fun everyEntryAndChapterOpens() {
        var id by mutableStateOf(library.catalogue.first().id)
        var chapter by mutableStateOf<String?>(null)
        rule.setContent {
            BioenergeticTheme {
                val entry = library.entry(id)
                val idea = library.chapter(chapter ?: entry.idea)
                val exercise = library.guided(id)
                when {
                    chapter != null -> ChapterScreen(library, idea, {}, {}, {})
                    exercise != null -> ExerciseScreen(library.turn(exercise), entry, idea, exercise.followUp?.let { library[it].title }, false, library.safety.warning(entry.id, Condition.entries.toSet()), {}, {}, {}, {}, {})
                    else -> ComingScreen(entry, idea, emptyList(), {}, {}, {})
                }
            }
        }
        library.catalogue.forEach {
            id = it.id
            rule.onAllNodesWithText(library.guided(it.id)?.title ?: it.title).onFirst().assertIsDisplayed()
        }
        library.chapters.forEach {
            chapter = it.id
            rule.onNodeWithText(it.title).assertIsDisplayed()
            it.exercises.forEach { exercise -> library.entry(exercise) }
        }
    }

    @Test
    fun realSessionsKeepToTheirTimeAndRules() {
        val spaces = listOf(Space(), Space(stool = true, company = true))
        SessionLength.entries.forEach { length ->
            spaces.forEach { space ->
                val plan = library.plan(length, space).map { it.exercise }
                println("PLAN $length $space ${Planner.time(plan) / 60} min: ${plan.joinToString { it.title }}")
                length.minutes?.let {
                    assertTrue("$length is too long", Planner.time(plan) <= it * 60)
                    assertTrue("$length is too short", Planner.time(plan) >= it * 60 * 0.85)
                    assertEquals("Belly breathing", plan.last().title)
                    assertFalse(plan.any { e -> e.id in listOf("e076", "e098", "e102") })
                }
                plan.forEachIndexed { i, e -> e.followUp?.let { assertEquals(it, plan[i + 1].id) } }
                if (space.company && length.minutes in listOf(60, 120)) assertTrue(plan.any { it.partner } && plan.any { it.id == "e083" })
                if (!space.company) assertFalse(plan.any { it.partner })
            }
        }
    }

    /** Every way of planning, with every answer to the safety questions, over two weeks of variety. */
    @Test
    fun plannedSessionsRespectTheSafetyAnswers() {
        val never = setOf("e076", "e098", "e102")
        val answers = Condition.entries.map { setOf(it) } + setOf(emptySet(), Condition.entries.toSet(), setOf(Condition.Back, Condition.Knees))
        answers.forEach { told ->
            val avoid = library.safety.leaveOut(told)
            val stool = Space(stool = true, company = true)
            val timed = (1L..14L).flatMap { day -> SessionLength.entries.filter { it.minutes != null }.map { library.plan(it, stool, Tailor(avoid, day = day)) to it } } +
                library.needs.flatMap { need -> listOf(SessionLength.Quarter, SessionLength.Half).map { library.plan(need, it, stool, Tailor(avoid)) to it } }
            println("SAFE $told " + SessionLength.entries.filter { it.minutes != null }.map { Planner.time(library.plan(it, Space(), Tailor(avoid)).map { step -> step.exercise }) / 60 })
            timed.forEach { (steps, length) ->
                val plan = steps.map { it.exercise }
                assertTrue("$told $length", Planner.time(plan) <= length.minutes!! * 60)
                assertTrue(plan.none { it.id in avoid || it.id in never })
                plan.forEachIndexed { i, e -> e.followUp?.let { assertEquals(it, plan[i + 1].id) } }
            }
            (library.path.map { library.plan(it, Tailor(avoid)) } + listOf(library.plan(SessionLength.FullBook, stool, Tailor(avoid)))).forEach { steps ->
                assertTrue(steps.none { it.exercise.id in avoid })
            }
        }
        // Bending, arching and stool work go for all of these.
        listOf(Condition.Back, Condition.Pregnancy, Condition.Heart, Condition.Eyes, Condition.Surgery, Condition.Neck).forEach { told ->
            val out = library.safety.leaveOut(setOf(told))
            library.catalogue.map { library[it.id] }.filter { it.needsStool || it.followUp != null }.forEach { assertTrue("$told ${it.title}", it.id in out) }
        }
        assertEquals(null, library.safety.warning("e004", emptySet()))
        assertTrue(library.safety.warning("e004", setOf(Condition.Back))!!.startsWith("You told us about your back. Planned sessions leave this one out."))
    }

    @Test
    fun readyMadeSessionsAndThePathMakeSense() {
        library.needs.forEach { need ->
            val sizes = listOf(SessionLength.Quarter, SessionLength.Half).map { length ->
                val plan = library.plan(need, length, Space()).map { it.exercise }
                println("NEED ${need.title} ${Planner.time(plan) / 60} min: ${plan.joinToString { it.title }}")
                assertTrue("${need.title} is short", Planner.time(plan) >= length.minutes!! * 60 * 0.8)
                assertEquals("Belly breathing", plan.last().title)
                plan.size
            }
            assertTrue(sizes[1] > sizes[0])
        }
        assertEquals(14, library.path.size)
        library.path.forEachIndexed { i, day ->
            val plan = library.plan(day).map { it.exercise }
            println("DAY ${i + 1} ${day.title} ${Planner.time(plan) / 60} min: ${plan.joinToString { it.title }}")
            assertTrue(plan.none { it.needsStool || it.partner } && Planner.time(plan) <= 16 * 60)
        }
        Feeling.entries.mapNotNull { it.need }.forEach { library.need(it) }
    }

    @Test
    fun theVoiceLeadsAWholeSessionByItself() {
        val said = mutableListOf<String>()
        var saying = 0f
        val session = Session(library.turns(ExerciseSet("", listOf("e062", "e004"), mapOf("e062" to 2))), library.poses, library.lines)
        val narrator = Narrator(session, "The end.", { said += it; saying = 2f }) { saying > 0f }
        var ticks = 0
        while (narrator.tick(0.1f)) {
            saying -= 0.1f
            if (ticks == 500) {
                session.paused = true
                val before = said.size
                repeat(50) { narrator.tick(0.1f) }
                assertEquals(before, said.size)
                session.paused = false
            }
            check(ticks++ < 20_000) { "The session never ends" }
        }
        val order = listOf("e062", "e004", "e001").map { library[it] }
        order.forEach { e ->
            assertTrue(e.intro in said && e.notice.first() in said)
            e.cues.forEach { assertTrue("Never said: ${it.say}", it.say in said) }
        }
        assertEquals(2, said.count { it == order[0].cues.last().say })
        assertEquals("The end.", said.last())
        assertEquals(Phase.Finished, session.phase)
    }

    @Test
    fun slowerPaceSparesTheStool() {
        fun length(id: String): Pair<Float, Int> {
            var moved = 0
            val session = Session(listOf(library.turn(library[id])), library.poses, onPractised = { moved += it })
            session.pace = 0.85f
            session.begin()
            session.start()
            var time = 0f
            while (session.phase == Phase.Do) { session.tick(0.05f); time += 0.05f }
            return time to moved
        }
        val (stool, counted) = length("e083")
        assertEquals(library["e083"].seconds.toFloat(), stool, 0.3f)
        assertEquals(library["e083"].seconds, counted)
        assertEquals(library["e062"].seconds / 0.85f, length("e062").first, 0.3f)
    }

    @Test
    fun theWholeBookRemembersItsPlace() {
        val reached = mutableListOf<String?>()
        val session = Session(library.sequence(listOf("e004", "e062")).map(library::turn), library.poses, from = 1, onReach = { reached += it?.id })
        assertEquals("e001", session.exercise.id)
        repeat(2) { session.advance() }
        assertEquals(listOf("e062", null), reached)
        assertEquals(Phase.Finished, session.phase)
    }

    @Test
    fun roundsRepeatWithinSafeLimitsAndAreCounted() {
        val set = ExerciseSet("", listOf("e062", "e004", "e083"), mapOf("e062" to 3, "e004" to 9, "e083" to 4))
        val turns = library.turns(set)
        assertEquals(listOf("e062" to 3, "e004" to 2, "e001" to 1, "e083" to 1, "e001" to 1), turns.map { it.exercise.id to it.rounds })
        library.catalogue.map { library.turn(library[it.id], 99) }.forEach {
            if (it.exercise.needsStool || it.exercise.id in listOf("e076", "e102")) assertEquals(1, it.rounds)
            if (it.exercise.followUp != null) assertTrue(it.rounds <= 2)
        }
        val moved = mutableListOf<Int>()
        val session = Session(turns, library.poses, onPractised = { moved += it })
        session.begin()
        session.start()
        repeat(3) { round ->
            assertEquals(round + 1, session.round)
            assertEquals(Phase.Do, session.phase)
            repeat(session.exercise.seconds + 1) { if (session.round == round + 1) session.tick(1f) }
        }
        assertEquals(Phase.Notice, session.phase)
        session.again()
        session.start()
        repeat(20) { session.tick(1f) }
        session.advance()
        assertEquals(listOf(60, 60, 60, 20), moved)
        assertEquals(1, session.round)
    }

    @Test
    fun settingsAreKeptAndOldSetsCarriedOver() = runBlocking {
        val store = SettingsStore(rule.activity.applicationContext)
        val day = LocalDate.of(2026, 12, 29)
        val saved = Settings(
            welcomed = true, sounds = Sounds(0.5f, Nature.Waves, 0.25f, Speaker.Gentle, slow = true), theme = Theme.Dark, pulse = true, reminder = LocalTime.of(7, 5),
            sets = listOf(ExerciseSet("My set", listOf("e004"), mapOf("e004" to 2)), ExerciseSet("Morning, \"slow\"")), current = 1,
            text = TextSize.Largest, swaps = mapOf("e013" to "e002", "e050" to Planner.LEFT_OUT), pathDone = 3, health = emptySet(),
            notes = listOf(Note("2026-12-29", "15 min", Feeling.Tense, Feeling.Calm, "Warm hands, \"soft\" jaw\nand = signs")),
        ).practised(day, 60).practised(day, 30).practised(day.plusDays(1), 10)
        store.save(saved)
        assertEquals(saved, store.load())
        assertEquals(mapOf(day to 90, day.plusDays(1) to 10), store.load().practice)
        store.save(Settings())
        assertEquals(Settings(), store.load())
    }

    @Test
    fun practiceShowsItsDaysAndCanBeCleared() {
        val today = LocalDate.of(2027, 1, 3)
        var practice by mutableStateOf(mapOf(today to 600, today.minusDays(5) to 300, today.minusDays(6) to 300))
        rule.setContent { BioenergeticTheme { YouScreen(practice, today, emptyList(), {}, { practice = emptyMap() }, {}, {}, {}) } }
        rule.onNodeWithText("1 day, 10 min of movement").assertIsDisplayed()
        rule.onNodeWithText("Earlier month").performClick()
        rule.onNodeWithText("2 days, 10 min of movement").assertIsDisplayed()
        rule.onNodeWithText("Earlier month").assertDoesNotExist()
        rule.onNodeWithText("Clear practice record").performScrollTo().performClick()
        rule.onNodeWithText("Clear").performClick()
        assertTrue(practice.isEmpty())
    }

    @Test
    fun theReminderIsAlwaysAhead() {
        val now = LocalDateTime.of(2026, 12, 31, 7, 30)
        assertEquals(LocalDateTime.of(2026, 12, 31, 8, 0), Reminder.next(now, LocalTime.of(8, 0)))
        assertEquals(LocalDateTime.of(2027, 1, 1, 7, 30), Reminder.next(now, LocalTime.of(7, 30)))
        val alarms = shadowOf(rule.activity.getSystemService(AlarmManager::class.java))
        Reminder.plan(rule.activity, LocalTime.of(8, 0))
        Reminder.plan(rule.activity, LocalTime.of(9, 0))
        assertEquals(1, alarms.scheduledAlarms.size)
        Reminder.plan(rule.activity, null)
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test
    fun everyCueHasARecording() = Speaker.entries.forEach { speaker ->
        val recorded = (if (speaker.pack == null) rule.activity.assets.list(speaker.folder) else File("../voice-gentle/src/main/assets/${speaker.folder}").list()).orEmpty().toSet()
        val missing = (library.catalogue.mapNotNull { library.guided(it.id) }.flatMap { it.cues.map { cue -> cue.say } + it.intro + it.notice.first() } + library.lines.values).filter { "${recordingName(it)}.ogg" !in recorded }
        assertEquals("${speaker.label} is missing lines", emptyList<String>(), missing)
    }
}
