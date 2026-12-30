package app.bioenergetic.desktop

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.bioenergetic.data.Settings
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.data.Theme
import app.bioenergetic.ui.BackKey
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    /** The floor breathes forever, so waiting for the app to rest would never end. The test moves time by hand instead. */
    private fun settle() = rule.mainClock.advanceTimeBy(1_200)

    /** For work done outside the test clock, such as reading files. */
    private fun waitFor(what: String, done: () -> Boolean) {
        repeat(200) {
            if (done()) return
            Thread.sleep(50)
            settle()
        }
        throw AssertionError("Still waiting for $what")
    }

    private fun SemanticsNodeInteraction.tap() {
        performClick()
        settle()
    }

    private fun SemanticsNodeInteraction.show() = performScrollTo().also { settle() }

    @Test
    fun opensOnTodayAndLeavesOutWhatNeedsAPhone() {
        val store = SettingsStore(folder.root)
        runBlocking { store.save(Settings(welcomed = true)) }
        rule.mainClock.autoAdvance = false
        rule.setContent { DesktopApp(DesktopPlatform(contentFiles()), store, StandInGuide) }
        waitFor("Today") { rule.onAllNodesWithText("How do you feel?").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Your guide. Drag to turn.").assertIsDisplayed()

        rule.onNodeWithText("You").tap()
        rule.onNodeWithText("Settings").show().tap()
        rule.onNodeWithText("Gentle man").assertIsDisplayed()
        listOf("Vibrate when the guide moves on", "Daily reminder", "Download gentle man", "Same as phone").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        rule.onNodeWithText("Same as computer").show().assertIsDisplayed()
        rule.onNodeWithText("Dark").show().tap()
        waitFor("the choice to be saved") { runBlocking { store.load() }.theme == Theme.Dark }

        fun back() = rule.runOnUiThread { BackKey.press() }.also { settle() }
        assertTrue(back())
        rule.onNodeWithText("Clear practice record").assertDoesNotExist()
        rule.onNodeWithText("Your guide").assertIsDisplayed()
        assertTrue(back())
        rule.onNodeWithText("How do you feel?").assertIsDisplayed()
        assertEquals("Today is the last place to go back to", false, back())
        assertEquals(setOf("settings.preferences_pb", "private.preferences_pb"), folder.root.list().orEmpty().toSet())
    }

    @Test
    fun settingsGoWhereEachSystemKeepsThem() {
        val home = folder.root.path
        assertEquals(File(home, "roaming/Bioenergetic"), userFolder("Windows 11", home) { if (it == "APPDATA") "$home/roaming" else null })
        assertEquals(File(home, "Library/Application Support/Bioenergetic"), userFolder("Mac OS X", home) { null })
        assertEquals(File(home, ".config/bioenergetic"), userFolder("Linux", home) { null })
        assertEquals(File(home, "own/bioenergetic"), userFolder("Linux", home) { if (it == "XDG_CONFIG_HOME") "$home/own" else null })
    }
}
