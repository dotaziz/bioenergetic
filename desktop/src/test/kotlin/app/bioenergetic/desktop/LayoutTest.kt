@file:OptIn(ExperimentalTestApi::class)

package app.bioenergetic.desktop

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.bioenergetic.data.Settings
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.ui.isWide
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class LayoutTest {
    private val pictures = File("build/pictures").apply { mkdirs() }

    /** The floor breathes forever, so time is moved by hand. */
    private fun app(width: Int, height: Int, check: DesktopComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width, height) {
        val folder = createTempDirectory("bioenergetic").toFile()
        val store = SettingsStore(folder)
        runBlocking { store.save(Settings(welcomed = true)) }
        mainClock.autoAdvance = false
        setContent { DesktopApp(DesktopPlatform(contentFiles()), store, StandInGuide) }
        repeat(200) {
            if (onAllNodesWithText("How do you feel?").fetchSemanticsNodes().isEmpty()) {
                Thread.sleep(50)
                mainClock.advanceTimeBy(1_200)
            }
        }
        check()
        folder.deleteRecursively()
    }

    private fun DesktopComposeUiTest.keep(name: String) {
        // Pictures are read from disk outside the test clock.
        repeat(6) { Thread.sleep(60); mainClock.advanceTimeBy(400) }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(pictures, "$name.png"))
    }

    private fun DesktopComposeUiTest.go(text: String) {
        onNodeWithText(text).performClick()
        mainClock.advanceTimeBy(1_200)
    }

    private fun DesktopComposeUiTest.guide() = onNodeWithContentDescription("Your guide", substring = true).getUnclippedBoundsInRoot()
    private fun DesktopComposeUiTest.words(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot()

    @Test
    fun guideStandsBesideTheWordsInAWideWindow() = app(1180, 800) {
        assertTrue(guide().right <= words("How do you feel?").left)
        keep("wide-today")
        go("Exercises")
        assertTrue(guide().right <= words("In book order").left, "The guide stays beside the list")
        keep("wide-exercises")
        go("Read")
        keep("wide-read")
        go("You")
        keep("wide-you")
        go("Today")
        go("Start")
        assertTrue(guide().right <= words("Begin").left)
        keep("wide-session")
    }

    @Test
    fun guideStandsAboveTheWordsInANarrowWindow() = app(440, 900) {
        assertTrue(guide().bottom <= words("How do you feel?").top)
        keep("narrow-today")
    }

    @Test
    fun aPhoneOnItsSideKeepsThePhoneLayout() {
        assertFalse(isWide(930.dp, 412.dp))
        assertTrue(isWide(1180.dp, 800.dp))
    }
}
