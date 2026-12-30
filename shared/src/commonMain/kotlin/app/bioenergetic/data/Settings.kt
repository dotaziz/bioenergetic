package app.bioenergetic.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.bioenergetic.avatar.AvatarLook
import app.bioenergetic.core.Condition
import app.bioenergetic.core.Content
import app.bioenergetic.core.ExerciseSet
import app.bioenergetic.core.Note
import app.bioenergetic.core.SessionLength
import app.bioenergetic.core.Space
import app.bioenergetic.session.Sounds
import app.bioenergetic.warn
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException

data class Settings(
    val welcomed: Boolean = false,
    val sounds: Sounds = Sounds(),
    val length: SessionLength = SessionLength.Half,
    val look: AvatarLook = AvatarLook(),
    val sets: List<ExerciseSet> = listOf(ExerciseSet(FIRST_SET)),
    /** Which of the [sets] is open. */
    val current: Int = 0,
    val theme: Theme = Theme.Phone,
    /** Vibrate when the guide moves on. */
    val pulse: Boolean = false,
    val reminder: LocalTime? = null,
    /** Seconds of movement on each day. */
    val practice: Map<LocalDate, Int> = emptyMap(),
    val space: Space = Space(),
    val text: TextSize = TextSize.Usual,
    /** Exercises the person changed in planned sessions, and what stands in for them. */
    val swaps: Map<String, String> = emptyMap(),
    /** Days of the beginner's path already done. */
    val pathDone: Int = 0,
    /** Null until the safety questions have been answered. */
    val health: Set<Condition>? = null,
    /** Newest first. */
    val notes: List<Note> = emptyList(),
    /** Where the person stopped in the whole book. */
    val bookmark: String? = null,
) {
    val set get() = sets[current.coerceIn(sets.indices)]

    fun withSet(set: ExerciseSet) = copy(sets = sets.mapIndexed { i, it -> if (i == current) set else it })
    fun withNewSet(name: String) = copy(sets = sets + ExerciseSet(name), current = sets.size)

    /** There is always at least one set. */
    fun withoutSet() = sets.filterIndexed { i, _ -> i != current }.ifEmpty { listOf(ExerciseSet(FIRST_SET)) }.let { copy(sets = it, current = 0) }
    fun practised(on: LocalDate, seconds: Int) = copy(practice = practice + (on to (practice[on] ?: 0) + seconds))
}

enum class TextSize(val label: String, val scale: Float) { Usual("Usual", 1f), Larger("Larger", 1.15f), Largest("Largest", 1.3f) }

enum class Theme(val label: String) { Phone("Same as phone"), Light("Light"), Dark("Dark") }

const val FIRST_SET = "My set"

/** [personal] holds the health answers and notes, apart from the rest. */
class SettingsStore(private val store: DataStore<Preferences>, private val personal: DataStore<Preferences>) {
    suspend fun load(): Settings {
        val saved = store.data.catch { error ->
            if (error !is IOException) throw error
            warn(TAG, "Could not read settings, using defaults", error)
            emit(emptyPreferences())
        }.first()
        val own = personal.data.catch { error ->
            if (error !is IOException) throw error
            warn(TAG, "Could not read the private settings", error)
            emit(emptyPreferences())
        }.first()
        val base = AvatarLook()
        return Settings(
            welcomed = saved[WELCOMED] ?: false,
            sounds = Sounds().let { usual ->
                Sounds(
                    // Earlier versions could only turn the voice on or off.
                    saved[VOICE_LEVEL] ?: if (saved[VOICE] == false) 0f else usual.voice,
                    saved.choice("nature", usual.nature), saved[NATURE_LEVEL] ?: usual.level, saved.choice("speaker", usual.speaker), saved[SLOW] ?: usual.slow,
                )
            },
            length = saved.choice("length", SessionLength.Half),
            look = AvatarLook(
                saved.choice("body", base.body), saved.choice("skin", base.skin), saved.choice("face", base.face),
                saved.choice("hair", base.hair), saved.choice("outfit", base.outfit), saved.choice("top", base.top),
            ),
            // Earlier versions kept one set, without a name.
            sets = saved[SETS]?.let(::readSets) ?: listOf(ExerciseSet(FIRST_SET, saved[SET]?.split(",")?.filter(String::isNotBlank).orEmpty())),
            current = saved[CURRENT] ?: 0,
            theme = saved.choice("theme", Theme.Phone),
            pulse = saved[PULSE] ?: false,
            reminder = saved[REMINDER]?.takeIf(String::isNotEmpty)?.let(LocalTime::parse),
            practice = saved[PRACTICE].orEmpty().split(",").filter { "=" in it }.associate { day ->
                day.split("=").let { (date, seconds) -> LocalDate.parse(date) to seconds.toInt() }
            },
            space = Space(saved[STOOL] ?: false, saved[COMPANY] ?: false),
            bookmark = saved[BOOKMARK],
            text = saved.choice("text", TextSize.Usual),
            swaps = saved[SWAPS].orEmpty().split(",").filter { "=" in it }.associate { it.substringBefore("=") to it.substringAfter("=") },
            pathDone = saved[PATH] ?: 0,
            health = own[HEALTH]?.split(",")?.mapNotNull { name -> Condition.entries.firstOrNull { it.name == name } }?.toSet(),
            notes = own[NOTES]?.let(::readNotes).orEmpty(),
        )
    }

    suspend fun save(settings: Settings) {
        try {
            store.edit {
                it[WELCOMED] = settings.welcomed
                it[VOICE_LEVEL] = settings.sounds.voice
                it[NATURE_LEVEL] = settings.sounds.level
                it[SETS] = Content.write(settings.sets)
                it[CURRENT] = settings.current
                it[SLOW] = settings.sounds.slow
                it[SWAPS] = settings.swaps.entries.joinToString(",") { (from, to) -> "$from=$to" }
                it[PATH] = settings.pathDone
                it[PULSE] = settings.pulse
                it[REMINDER] = settings.reminder?.toString().orEmpty()
                it[PRACTICE] = settings.practice.entries.joinToString(",") { (day, seconds) -> "$day=$seconds" }
                it[STOOL] = settings.space.stool
                it[COMPANY] = settings.space.company
                settings.bookmark?.let { id -> it[BOOKMARK] = id } ?: it.remove(BOOKMARK)
                val look = settings.look
                listOf(
                    "nature" to settings.sounds.nature, "speaker" to settings.sounds.speaker, "theme" to settings.theme, "text" to settings.text,
                    "length" to settings.length, "body" to look.body, "skin" to look.skin, "face" to look.face,
                    "hair" to look.hair, "outfit" to look.outfit, "top" to look.top,
                ).forEach { (key, value) -> it[stringPreferencesKey(key)] = value.name }
            }
            personal.edit {
                settings.health?.let { health -> it[HEALTH] = health.joinToString(",") { one -> one.name } } ?: it.remove(HEALTH)
                it[NOTES] = Content.writeNotes(settings.notes)
            }
        } catch (error: IOException) {
            warn(TAG, "Could not save settings", error)
        }
    }

    private fun readSets(text: String) = try {
        Content.sets(text).ifEmpty { null }
    } catch (error: SerializationException) {
        warn(TAG, "Could not read the saved sets", error)
        null
    }

    private fun readNotes(text: String) = try {
        Content.notes(text)
    } catch (error: SerializationException) {
        warn(TAG, "Could not read the notes", error)
        emptyList()
    }

    private inline fun <reified T : Enum<T>> Preferences.choice(key: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == this[stringPreferencesKey(key)] } ?: default

    private companion object {
        const val TAG = "Settings"
        val WELCOMED = booleanPreferencesKey("welcomed")
        val VOICE = booleanPreferencesKey("voice")
        val VOICE_LEVEL = floatPreferencesKey("voiceLevel")
        val NATURE_LEVEL = floatPreferencesKey("natureLevel")
        val SET = stringPreferencesKey("set")
        val SETS = stringPreferencesKey("sets")
        val CURRENT = intPreferencesKey("current")
        val PULSE = booleanPreferencesKey("pulse")
        val REMINDER = stringPreferencesKey("reminder")
        val PRACTICE = stringPreferencesKey("practice")
        val STOOL = booleanPreferencesKey("stool")
        val COMPANY = booleanPreferencesKey("company")
        val SLOW = booleanPreferencesKey("slow")
        val SWAPS = stringPreferencesKey("swaps")
        val PATH = intPreferencesKey("path")
        val HEALTH = stringPreferencesKey("health")
        val NOTES = stringPreferencesKey("notes")
        val BOOKMARK = stringPreferencesKey("bookmark")
    }
}
