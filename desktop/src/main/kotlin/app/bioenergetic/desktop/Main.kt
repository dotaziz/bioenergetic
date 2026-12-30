package app.bioenergetic.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.bioenergetic.App
import app.bioenergetic.Guide
import app.bioenergetic.LocalPlatform
import app.bioenergetic.Platform
import app.bioenergetic.data.SettingsStore
import app.bioenergetic.ui.BackKey
import javax.imageio.ImageIO

/** Wide enough for the guide to stand beside the words. Made narrow, the window looks like the phone. */
val WindowSize = DpSize(1180.dp, 800.dp)

fun main() {
    val files = contentFiles()
    val platform = DesktopPlatform(files)
    val guide = desktopGuide(files)
    val store = SettingsStore(userFolder())
    val icon = checkNotNull(object {}.javaClass.getResourceAsStream("/icon.png")).use(ImageIO::read).toPainter()
    application {
        Window(::exitApplication, rememberWindowState(size = WindowSize), title = "Bioenergetic Exercises", icon = icon, onKeyEvent = ::escape) {
            DesktopApp(platform, store, guide)
        }
    }
}

/** Escape goes back, like the phone's back button. */
fun escape(event: KeyEvent) = event.key == Key.Escape && event.type == KeyEventType.KeyDown && BackKey.press()

/** The shared app with the desktop's own parts. Reminders and voice only practice need a phone. */
@Composable
fun DesktopApp(platform: Platform, store: SettingsStore, avatar: Guide) {
    CompositionLocalProvider(LocalPlatform provides platform) { App(store, reminders = null, voiceOnly = null, avatar) }
}
