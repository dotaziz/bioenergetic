package app.bioenergetic

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

actual val LocalPlatform: ProvidableCompositionLocal<Platform> = staticCompositionLocalOf { error("The desktop window has to provide LocalPlatform") }

internal actual fun warn(tag: String, message: String, error: Throwable?) {
    System.err.println("$tag: $message")
    error?.printStackTrace()
}
