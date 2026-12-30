package app.bioenergetic.ui

import androidx.compose.runtime.Composable
import java.io.IOException
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.lifecycle.Lifecycle
import java.util.Locale
import org.jetbrains.skia.Image

/** Stands in for the phone's back button. The window calls [press] when Escape is pressed. */
object BackKey {
    internal class Handler(val enabled: () -> Boolean, val act: () -> Unit)

    internal val handlers = mutableListOf<Handler>()

    /** Returns false when there is nowhere to go back to. */
    fun press(): Boolean {
        val handler = handlers.lastOrNull { it.enabled() } ?: return false
        handler.act()
        return true
    }
}

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {
    val on by rememberUpdatedState(enabled)
    val act by rememberUpdatedState(onBack)
    val handler = remember { BackKey.Handler({ on }) { act() } }
    DisposableEffect(handler) {
        BackKey.handlers += handler
        onDispose { BackKey.handlers -= handler }
    }
}

@Composable
internal actual fun SystemBars(dark: Boolean) = Unit

@Composable
internal actual fun KeepScreenOn(on: Boolean) = DisposableEffect(on) {
    val awake = if (on) stayAwake() else null
    onDispose {
        awake?.run {
            // The first helper starts a second one, which would otherwise stay until the app closes.
            descendants().forEach(ProcessHandle::destroy)
            destroy()
        }
    }
}

/** Asks the system to keep the screen on, through a helper that also ends when the app does. Null where there is none, as on Windows. */
private fun stayAwake(): Process? {
    val me = ProcessHandle.current().pid().toString()
    val untilGone = listOf("tail", "--pid=$me", "-f", "/dev/null")
    val why = "A session is running"
    val ways = when {
        System.getProperty("os.name").startsWith("Mac") -> listOf(listOf("caffeinate", "-d", "-w", me))
        System.getProperty("os.name").startsWith("Linux") -> listOf(
            listOf("gnome-session-inhibit", "--inhibit", "idle", "--reason", why) + untilGone,
            listOf("systemd-inhibit", "--what=idle", "--who=Bioenergetic", "--why=$why") + untilGone,
        )
        else -> emptyList()
    }
    return ways.firstNotNullOfOrNull { way ->
        try {
            ProcessBuilder(way).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        } catch (missing: IOException) {
            System.getLogger("Screen").log(System.Logger.Level.DEBUG, "${way.first()} is not here", missing)
            null
        }
    }
}

@Composable
internal actual fun rememberTouchExploration() = false

@Composable
internal actual fun currentLocale(): Locale = Locale.getDefault()

/** A window beside another one is still being watched, so it need not have the focus. */
internal actual val InFront = Lifecycle.State.STARTED

@OptIn(ExperimentalTextApi::class)
internal actual fun hanken(weight: Int): Font = Font(
    "font/hanken_grotesk.ttf",
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

internal actual fun decodePicture(bytes: ByteArray): ImageBitmap? = try {
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
} catch (_: IllegalArgumentException) {
    null
}
