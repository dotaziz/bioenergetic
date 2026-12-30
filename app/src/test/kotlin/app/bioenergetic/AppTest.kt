package app.bioenergetic

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.bioenergetic.data.Settings
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.session.Nature
import app.bioenergetic.session.Sounds
import app.bioenergetic.ui.BioenergeticTheme
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks through the whole app the way a new person would. Set SHOTS to a folder to keep a picture of each screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun walkThrough() = walk("light")

    @Test @Config(qualifiers = "+night") fun walkThroughInTheDark() = walk("dark")

    private fun walk(theme: String) {
        var shot = 0
        fun settle() = rule.mainClock.advanceTimeBy(1_200)
        fun see(name: String) {
            Thread.sleep(150) // pictures load outside the test clock
            settle()
            val folder = System.getenv("SHOTS") ?: return
            File(folder, "$theme-%02d-$name.png".format(shot++)).outputStream().use {
                rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        fun tap(text: String) {
            rule.onAllNodesWithText(text).onFirst().performClick()
            settle()
        }
        fun swipeUp(times: Int) = repeat(times) {
            rule.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.8f), Offset(centerX, height * 0.5f), 200) }
            settle()
        }
        /** The guide and its heading leave as the page scrolls, and come back at the top. */
        fun leavesAndReturns(title: String) {
            fun top() = rule.onNode(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNode().positionInRoot.y
            val rest = top()
            swipeUp(3)
            assertTrue("The heading should leave with the page", rest - top() > 300f)
            see("scrolled")
            repeat(5) {
                rule.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.4f), Offset(centerX, height * 0.75f), 200) }
                settle()
            }
            assertEquals(rest, top(), 1f)
        }
        /** Taps something further down the page. */
        fun reach(text: String) {
            repeat(12) { if (!rule.onAllNodesWithText(text).onFirst().isDisplayed()) swipeUp(1) }
            tap(text)
        }
        fun back() {
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            settle()
        }

        runBlocking { SettingsStore(rule.activity.applicationContext).save(Settings(sounds = Sounds(voice = 0f, nature = Nature.Off), practice = (0L..20L step 3).associate { LocalDate.now().minusDays(it) to 900 })) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            BioenergeticTheme { App { _, _, _, visible, modifier -> if (visible) Box(modifier.background(Color(0x22285360))) } }
        }
        repeat(100) {
            if (rule.onAllNodesWithText("Bioenergetics").fetchSemanticsNodes().isEmpty()) {
                Thread.sleep(50)
                rule.mainClock.advanceTimeByFrame()
            }
        }
        see("intro")
        listOf("How it works" to "how", "What it can give you" to "benefits", "What to expect" to "expect").forEach { (button, name) ->
            tap(button)
            see(name)
        }
        tap("Before you start")
        see("safety")
        tap("I understand")
        see("first-guide")
        tap("Done")
        see("health")
        tap("Back trouble")
        see("health-back")
        tap("Save")
        see("today")
        leavesAndReturns("Today")
        tap("Tense")
        see("today-tense")
        reach("Try: Tight shoulders and neck")
        see("need")
        rule.onNodeWithContentDescription("Swap: Rocking on your feet").performClick()
        settle()
        tap("Leave it out")
        rule.onNodeWithContentDescription("Swap: Rocking on your feet").assertDoesNotExist()
        see("need-swapped")
        tap("Undo all my swaps")
        rule.onNodeWithContentDescription("Swap: Rocking on your feet").assertExists()
        back()
        reach("First two weeks, day 1")
        see("path")
        tap("Day 1: Feel your feet")
        see("path-day")
        back()
        back()
        tap("1 hour")
        reach("See the plan")
        see("plan")
        tap("I have a stool")
        see("plan-stool")
        back()
        reach("Choose my own")
        see("library")
        val search = rule.onNodeWithContentDescription("Search exercises")
        search.performTextInput("belly breathing")
        settle()
        rule.onNodeWithContentDescription("Belly breathing in my set").performClick()
        search.performTextClearance()
        settle()
        tap("In book order")
        swipeUp(1)
        rule.onNodeWithContentDescription("The bow in my set").performClick()
        see("library-chosen")
        tap("The bow")
        see("exercise")
        leavesAndReturns("The bow")
        listOf("How to do it", "How it feels").forEach { tap(it); see(it.substringAfterLast(" ")) }
        tap("About")
        swipeUp(6)
        see("exercise-end")
        tap("Grounding")
        see("chapter")
        swipeUp(6)
        see("chapter-end")
        back()
        rule.onNodeWithText("Add to set").assertDoesNotExist()
        back()
        rule.onNodeWithContentDescription("Search exercises").performTextInput("instead of lock")
        settle()
        tap("Soft knees")
        see("soft-knees")
        back()
        tap("Review and start")
        see("set")
        rule.onNodeWithContentDescription("More rounds: Belly breathing").performClick()
        settle()
        tap("New set")
        rule.onNodeWithContentDescription("Set name").performTextInput("Morning")
        see("new-set")
        tap("Create")
        see("two-sets")
        tap("My set")
        tap("Start, 4 min")
        see("watch")
        tap("Voice only")
        see("voice-only")
        tap("Back to the guide")
        tap("Sound")
        see("sound")
        tap("Done")
        tap("Begin")
        rule.mainClock.advanceTimeBy(7_000)
        see("settle")
        rule.mainClock.advanceTimeBy(20_000)
        see("doing")
        rule.onRoot().performTouchInput { click(Offset(centerX, height * 0.3f)) }
        see("touched")
        tap("Too much?")
        see("too-much")
        tap("Continue")
        repeat(4) { rule.mainClock.advanceTimeBy(30_000) }
        listOf("Next: The bow", "Skip", "Skip").forEach(::tap)
        see("done")
        tap("Calm")
        rule.onNodeWithContentDescription("Note").performTextInput("Warm hands")
        see("done-note")
        tap("Finish")
        rule.onAllNodesWithText("My set").onFirst().assertIsDisplayed()
        back()
        tap("Read")
        see("read")
        tap("Vibration")
        back()
        tap("You")
        see("you")
        reach("Your guide")
        see("guide")
        back()
        reach("Settings")
        see("settings")
        reach("Dark")
        see("settings-dark")
        reach("Same as phone")
        reach("Largest")
        see("settings-largest")
        back()
        see("you-largest")
        tap("Today")
        see("today-largest")
        tap("You")
        reach("Settings")
        swipeUp(8)
        rule.onAllNodesWithText("Usual").onLast().performClick()
        settle()
        back()
        back()
        rule.onNodeWithText("How long do you have?").assertIsDisplayed()
    }
}
