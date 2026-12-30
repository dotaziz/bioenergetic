package app.bioenergetic

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.bioenergetic.avatar.AvatarLook
import app.bioenergetic.avatar.Performance
import app.bioenergetic.avatar.floorLine
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.core.Feeling
import app.bioenergetic.core.Note
import app.bioenergetic.core.Planner
import app.bioenergetic.core.SessionLength
import app.bioenergetic.core.Space
import app.bioenergetic.core.Step
import app.bioenergetic.core.Tailor
import app.bioenergetic.core.Turn
import app.bioenergetic.core.motion.Actor
import app.bioenergetic.core.motion.Camera
import app.bioenergetic.core.motion.Clip
import app.bioenergetic.core.motion.Frame
import app.bioenergetic.core.motion.Pose
import app.bioenergetic.core.motion.Root
import app.bioenergetic.data.Library
import app.bioenergetic.data.Settings
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.data.Theme
import app.bioenergetic.session.Session
import app.bioenergetic.session.VoiceOnly
import app.bioenergetic.ui.BackHandler
import app.bioenergetic.ui.BioenergeticTheme
import app.bioenergetic.ui.Browsing
import app.bioenergetic.ui.ChapterScreen
import app.bioenergetic.ui.ComingScreen
import app.bioenergetic.ui.ExerciseScreen
import app.bioenergetic.ui.Ground
import app.bioenergetic.ui.GuideScreen
import app.bioenergetic.ui.HealthScreen
import app.bioenergetic.ui.LibraryScreen
import app.bioenergetic.ui.Lift
import app.bioenergetic.ui.LocalLift
import app.bioenergetic.ui.LocalWide
import app.bioenergetic.ui.NeedsScreen
import app.bioenergetic.ui.PathScreen
import app.bioenergetic.ui.PlanScreen
import app.bioenergetic.ui.PlayerScreen
import app.bioenergetic.ui.ReadScreen
import app.bioenergetic.ui.STAGE_TOP
import app.bioenergetic.ui.SetScreen
import app.bioenergetic.ui.SettingsScreen
import app.bioenergetic.ui.Share
import app.bioenergetic.ui.SystemBars
import app.bioenergetic.ui.Tab
import app.bioenergetic.ui.Tabs
import app.bioenergetic.ui.TodayScreen
import app.bioenergetic.ui.Toned
import app.bioenergetic.ui.WelcomePage
import app.bioenergetic.ui.WelcomeScreen
import app.bioenergetic.ui.YouScreen
import app.bioenergetic.ui.isWide
import app.bioenergetic.ui.label
import app.bioenergetic.ui.playerShare
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private sealed interface Place {
    data class Home(val tab: Tab) : Place
    data object Intro : Place
    data object FirstGuide : Place
    data class Exercise(val id: String) : Place
    data class Reading(val id: String) : Place
    data object MySet : Place
    data object Plan : Place
    data object Guide : Place
    data object Settings : Place
    data object Health : Place
    data object Needs : Place
    data class ForNeed(val id: String) : Place
    data object Path : Place
    data class Day(val index: Int) : Place
}

/** Standing at ease, with the small shifts of weight a living person makes. */
private val AtEase = Clip(
    end = 14f,
    actors = listOf(
        Actor(
            frames = listOf(
                Frame(0f, "stand"),
                Frame(5f, set = Pose(root = Root(listOf(0.014f, 0.856f, -0.06f), listOf(3f, 2f, -0.8f)), head = listOf(-2f, 5f, 0f))),
                Frame(10f, set = Pose(root = Root(listOf(-0.012f, 0.856f, -0.06f), listOf(3f, -2f, 0.8f)), head = listOf(-1f, -3f, 0f))),
                Frame(14f, "stand"),
            ),
        ),
    ),
    camera = Camera(listOf(0f, 0.92f, 0f), turn = 17f, lift = 3f, distance = 2.45f),
)

/** Draws the guide over a transparent background: their look, what they perform, a description, whether they are in view, and where. */
typealias Guide = @Composable (AvatarLook, Performance, String, Boolean, Modifier) -> Unit

/** The whole app. Systems without [reminders] or [voiceOnly] pass null, and those controls are left out. */
@Composable
fun App(store: SettingsStore, reminders: Reminders?, voiceOnly: VoiceOnly?, avatar: Guide) {
    val content = LocalPlatform.current.files
    var loaded by remember { mutableStateOf<Pair<Library, Settings>?>(null) }
    LaunchedEffect(Unit) { loaded = Library.load(content) to store.load() }
    val (library, saved) = loaded ?: return

    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(saved.copy(sets = saved.sets.map { set -> set.copy(ids = set.ids.filter { library.guided(it) != null }) })) }
    val trail = remember { mutableStateListOf<Place>(if (saved.welcomed) Place.Home(Tab.Today) else Place.Intro) }
    var page by rememberSaveable { mutableStateOf(WelcomePage.What) }
    var browsing by remember { mutableStateOf(Browsing()) }
    var session by remember { mutableStateOf<Session?>(null) }
    val dark = when (settings.theme) {
        Theme.Phone -> isSystemInDarkTheme()
        Theme.Light -> false
        Theme.Dark -> true
    }
    fun update(next: Settings) {
        if (next.reminder != settings.reminder) reminders?.plan(next.reminder)
        settings = next
        scope.launch { store.save(next) }
    }
    fun open(place: Place) { trail += place }
    fun back() { if (trail.size > 1) trail.removeAt(trail.lastIndex) }
    fun home(tab: Tab) {
        trail.clear()
        trail += Place.Home(tab)
    }
    fun practised(seconds: Int) = update(settings.practised(LocalDate.now(), seconds))
    var feeling by remember { mutableStateOf<Feeling?>(null) }
    var name by remember { mutableStateOf("") }
    fun start(title: String, turns: List<Turn>, from: Int = 0, onReach: (Exercise?) -> Unit = {}) {
        if (turns.isEmpty()) return
        name = title
        session = Session(turns, library.poses, library.lines, from, onPractised = ::practised, onReach = onReach)
    }
    fun finish(after: Feeling?, text: String) {
        session = null
        if (after != null || text.isNotBlank()) {
            update(settings.copy(notes = listOf(Note(LocalDate.now().toString(), name, feeling, after, text.trim())) + settings.notes))
        }
        feeling = null
    }
    val avoid = remember(settings.health) { library.safety.leaveOut(settings.health.orEmpty()) }
    fun warning(id: String) = library.safety.warning(id, settings.health.orEmpty())
    val needOf = { id: String -> library.entry(id).need }
    val today = LocalDate.now().toEpochDay()
    val steps = remember(settings.length, settings.space, avoid, settings.swaps, today) {
        library.plan(settings.length, settings.space, Tailor(avoid, settings.swaps, today))
    }
    val plan = steps.map { it.exercise }
    fun swap(origin: String, to: String?) = update(settings.copy(swaps = if (to == null) settings.swaps - origin else settings.swaps + (origin to to)))
    val wholeBook = settings.length == SessionLength.FullBook
    val reached = if (wholeBook) plan.indexOfFirst { it.id == settings.bookmark }.coerceAtLeast(0) else 0
    fun startPlan(from: Int) {
        val follows = plan.mapNotNull { it.followUp }.toSet()
        start(settings.length.label, plan.map(::Turn), from) { exercise ->
            // Follow-ups appear many times, so they cannot mark a place in the book.
            if (wholeBook && exercise?.id !in follows) update(settings.copy(bookmark = exercise?.id))
        }
    }
    fun choose(id: String, on: Boolean) = update(settings.withSet(if (on) settings.set.with(id) else settings.set.without(id)))
    val rounds = remember { mutableStateMapOf<String, Int>() }

    val lift = remember { Lift() }
    val atEase = remember { Performance(AtEase, library.poses) }
    val demos = remember { mutableMapOf<String, Performance>() }
    fun demo(id: String, from: Float) = demos.getOrPut("$id@$from") { Performance(library[id].clip, library.poses, from) }

    val playing = session
    val place = trail.last()
    val performance = playing?.performance ?: when (place) {
        Place.Intro -> page.demo?.let { demo(it.exercise, it.start) } ?: atEase
        is Place.Exercise -> library.guided(place.id)?.let { demo(place.id, 0f) } ?: atEase
        else -> atEase
    }
    val share = when {
        playing != null -> playerShare(playing)
        place is Place.Home -> when (place.tab) {
            Tab.Today -> Share.HOME
            else -> Share.NONE
        }
        place is Place.Exercise && library.guided(place.id) != null -> Share.READING
        place == Place.Intro || place == Place.FirstGuide || place == Place.Guide -> Share.READING
        else -> Share.NONE
    }

    BackHandler(playing == null && (trail.size > 1 || (place is Place.Home && place.tab != Tab.Today))) {
        if (trail.size > 1) back() else home(Tab.Today)
    }
    val need = (playing?.exercise?.id ?: (place as? Place.Exercise)?.id)?.let { library.entry(it).need }
    val tabs = @Composable { Tabs((place as? Place.Home)?.tab ?: Tab.Today, ::home) }
    SystemBars(dark)
    // Ended from the lock screen or headphones.
    LaunchedEffect(playing?.ended) { if (playing?.ended == true) finish(null, "") }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * settings.text.scale), LocalLift provides lift) { BioenergeticTheme(dark) { Toned(need) {
        // Any touch, on the guide or the words, brings faded controls back.
        BoxWithConstraints(
            Modifier.fillMaxSize().pointerInput(playing) {
                if (playing != null) awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); playing.touch() } }
            },
        ) {
            val wide = isWide(maxWidth, maxHeight)
            val words = (maxWidth * 0.48f).coerceAtMost(640.dp)
            Stage(
                settings, performance, playing?.exercise?.title, if (wide) 1f else share, if (wide) 24.dp else STAGE_TOP, lift, avatar,
                if (wide) Modifier.padding(end = words) else Modifier,
            )
            CompositionLocalProvider(LocalWide provides wide) { Box(
                if (wide) Modifier.align(Alignment.CenterEnd).width(words).fillMaxHeight().background(MaterialTheme.colorScheme.surface) else Modifier.fillMaxSize(),
            ) {
            if (playing != null) {
                PlayerScreen(playing, settings.sounds, { update(settings.copy(sounds = it)) }, settings.pulse, feeling, voiceOnly?.let { { it.start(playing, settings.sounds, library.lines.getValue("end")) } }, {
                    voiceOnly?.stop()
                    playing.look()
                }, ::finish)
            } else {
                // Each place is its own composition, so nothing is carried over from the one before.
                key(place) {
                    when (place) {
                        Place.Intro -> WelcomeScreen(page, { page = it }, returning = settings.welcomed) {
                            if (settings.welcomed) {
                                back()
                            } else {
                                update(settings.copy(welcomed = true))
                                trail.clear()
                                open(Place.FirstGuide)
                            }
                        }
                        Place.FirstGuide -> GuideScreen(settings.look, { update(settings.copy(look = it)) }, { open(Place.Health) }, null)
                        Place.Health -> HealthScreen(settings.health, {
                            update(settings.copy(health = it))
                            if (trail.first() is Place.Home) back() else home(Tab.Today)
                        }, ::back)
                        Place.Needs -> NeedsScreen(library.needs, { open(Place.ForNeed(it)) }, ::back)
                        is Place.ForNeed -> {
                            val wanted = library.need(place.id)
                            var length by remember { mutableStateOf(SessionLength.Quarter) }
                            val own = library.plan(wanted, length, settings.space, Tailor(avoid, settings.swaps))
                            PlanScreen(
                                wanted.title, wanted.line, own, null, null, {}, length, { length = it },
                                needOf, wanted.arc.any { it.id in settings.swaps }, { id -> others(library, id, own, settings.space, avoid) }, ::swap,
                                { update(settings.copy(swaps = settings.swaps - wanted.arc.map { it.id }.toSet())) },
                                { open(Place.Exercise(it)) }, { start(wanted.title, own.map { Turn(it.exercise) }) }, {}, ::back,
                            )
                        }
                        Place.Path -> PathScreen(library.path, settings.pathDone, { open(Place.Day(it)) }, { update(settings.copy(pathDone = 0)) }, ::back)
                        is Place.Day -> {
                            val day = library.path[place.index]
                            val own = library.plan(day, Tailor(avoid))
                            PlanScreen(
                                day.title, "Day ${place.index + 1}. ${day.line}", own, null, null, {}, null, {}, needOf, false, { emptyList() }, { _, _ -> }, {},
                                { open(Place.Exercise(it)) },
                                {
                                    start("Day ${place.index + 1}: ${day.title}", own.map { Turn(it.exercise) }) {
                                        if (it == null && place.index == settings.pathDone) update(settings.copy(pathDone = place.index + 1))
                                    }
                                }, {}, ::back,
                            )
                        }
                        is Place.Exercise -> {
                            val entry = library.entry(place.id)
                            val idea = library.chapter(entry.idea)
                            val exercise = library.guided(place.id)
                            if (exercise == null) {
                                val near = library.catalogue.filter { it.need == entry.need && library.guided(it.id) != null }
                                ComingScreen(entry, idea, near, { open(Place.Reading(idea.id)) }, { open(Place.Exercise(it)) }, ::back)
                            } else {
                                val chosen = place.id in settings.set.ids
                                val turn = library.turn(exercise, if (chosen) settings.set.rounds(place.id) else rounds[place.id] ?: 1)
                                ExerciseScreen(
                                    turn, entry, idea, exercise.followUp?.let { library[it].title }, chosen, warning(place.id),
                                    { if (chosen) update(settings.withSet(settings.set.withRounds(place.id, it))) else rounds[place.id] = it },
                                    { on ->
                                        val set = if (on) settings.set.with(place.id).withRounds(place.id, turn.rounds) else settings.set.without(place.id)
                                        update(settings.withSet(set))
                                    },
                                    { open(Place.Reading(idea.id)) },
                                    { start(exercise.title, library.turns(ExerciseSet("", listOf(place.id), mapOf(place.id to turn.rounds)))) }, ::back,
                                )
                            }
                        }
                        is Place.Reading -> ChapterScreen(library, library.chapter(place.id), { open(Place.Exercise(it)) }, { open(Place.Reading(it)) }, ::back)
                        Place.MySet -> SetScreen(
                            library, settings.sets, settings.current, ::warning, { update(settings.withSet(it)) }, { update(settings.copy(current = it)) },
                            { update(settings.withNewSet(it)) }, { update(settings.withoutSet()) }, { start(settings.set.name, library.turns(settings.set)) },
                            onAdd = { home(Tab.Exercises) }, onBack = ::back,
                        )
                        Place.Guide -> GuideScreen(settings.look, { update(settings.copy(look = it)) }, ::back, null)
                        Place.Settings -> SettingsScreen(settings, library.lines.getValue("settle"), reminders, ::update, { open(Place.Health) }, ::back)
                        Place.Plan -> PlanScreen(
                            settings.length.label, when {
                                wholeBook -> "Take as many sittings as you like. Your place is kept."
                                avoid.isNotEmpty() -> "Made around what you told us to take care of."
                                else -> null
                            }, steps, plan.getOrNull(reached)?.takeIf { reached > 0 },
                            settings.space, { update(settings.copy(space = it)) }, null, {},
                            needOf, steps.any { it.origin in settings.swaps } || (!wholeBook && settings.swaps.containsValue(Planner.LEFT_OUT)),
                            { id -> others(library, id, steps, settings.space, avoid) }, ::swap, { update(settings.copy(swaps = emptyMap())) }, { open(Place.Exercise(it)) }, { startPlan(reached) }, { startPlan(0) }, ::back,
                        )
                        is Place.Home -> when (place.tab) {
                            Tab.Today -> TodayScreen(
                                library.path.getOrNull(settings.pathDone)?.let { "First two weeks, day ${settings.pathDone + 1}" to it.title }, { open(Place.Path) },
                                settings.health == null, { open(Place.Health) }, feeling, { feeling = it },
                                feeling?.need?.let(library::need), { open(Place.ForNeed(it)) }, { open(Place.Needs) },
                                settings.length, plan, plan.getOrNull(reached)?.takeIf { reached > 0 }, settings.set, library.turns(settings.set),
                                { update(settings.copy(length = it)) }, { startPlan(reached) }, { open(Place.Plan) },
                                { open(Place.MySet) }, { home(Tab.Exercises) }, tabs,
                            )
                            Tab.Exercises -> LibraryScreen(
                                library, settings.set, browsing, { browsing = it }, { open(Place.Exercise(it)) }, ::choose, { open(Place.MySet) }, tabs,
                            )
                            Tab.Read -> ReadScreen(library.chapters, { open(Place.Reading(it)) }, {
                                page = WelcomePage.What
                                open(Place.Intro)
                            }, tabs)
                            Tab.You -> YouScreen(settings.practice, LocalDate.now(), settings.notes, { update(settings.copy(notes = settings.notes - it)) }, { update(settings.copy(practice = emptyMap())) }, { open(Place.Guide) }, { open(Place.Settings) }, tabs)
                        }
                    }
                }
            }
            } }
        }
    } } }
}

private fun others(library: Library, id: String, plan: List<Step>, space: Space, avoid: Set<String>) =
    library.alternatives(id, plan.map { it.exercise.id }, space, avoid).map { library[it] }

@Composable
private fun Stage(settings: Settings, performance: Performance, exercise: String?, share: Float, top: Dp, lift: Lift, avatar: Guide, modifier: Modifier) {
    val colours = MaterialTheme.colorScheme
    val room by animateColorAsState(colours.background, tween(900), label = "room")
    BoxWithConstraints(modifier.fillMaxSize().background(room)) {
        // Lists cover the guide completely, so it keeps its last size instead of being rebuilt.
        val away by remember(lift) { derivedStateOf { lift.gone } }
        val visible = share > 0f && !away
        var size by remember { mutableFloatStateOf(Share.HOME) }
        if (share > 0f) size = share
        val height = maxHeight * size - top
        val feet = (top + height * floorLine(performance.clip.camera)) / maxHeight
        val line by animateFloatAsState((feet - 0.02f).coerceAtMost(size - 0.015f), tween(900), label = "floor")
        val shade by animateFloatAsState(if (performance.clip.props.isEmpty()) 0.26f else 0f, tween(500), label = "shadow")
        Ground(line, colours.surface, colours.tertiary.copy(alpha = 0.42f), colours.scrim.copy(alpha = shade), Modifier.offset { IntOffset(0, -lift.px.roundToInt()) }.fillMaxSize())
        avatar(
            settings.look, performance,
            if (exercise == null) "Your guide. Drag to turn." else "Your guide showing $exercise. Drag to turn.",
            visible, Modifier.offset { IntOffset(0, top.roundToPx() - lift.px.roundToInt()) }.fillMaxWidth().height(height),
        )
    }
}
