package app.bioenergetic.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.bioenergetic.data.Settings
import app.bioenergetic.data.SettingsStore
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Opens the app's window on Today, with settings of its own, and closes it by itself. */
fun main(args: Array<String>) {
    Thread.setDefaultUncaughtExceptionHandler { _, error ->
        error.printStackTrace()
        exitProcess(1)
    }
    val folder = createTempDirectory("bioenergetic").toFile()
    val store = SettingsStore(folder)
    runBlocking { store.save(Settings(welcomed = true)) }
    val files = contentFiles()
    val platform = DesktopPlatform(files)
    val guide = desktopGuide(files)
    application(exitProcessOnExit = false) {
        Window(::exitApplication, rememberWindowState(size = WindowSize), title = "Bioenergetic Exercises", onKeyEvent = ::escape) {
            val layer = rememberGraphicsLayer()
            Box(Modifier.drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }) { DesktopApp(platform, store, guide) }
            LaunchedEffect(Unit) {
                delay(12.seconds)
                val file = File(args.first())
                ImageIO.write(layer.toImageBitmap().toAwtImage(), "png", file)
                println("Kept ${file.path}")
                exitApplication()
            }
        }
    }
    folder.deleteRecursively()
}
