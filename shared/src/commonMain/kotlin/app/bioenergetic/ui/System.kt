package app.bioenergetic.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.Font
import androidx.lifecycle.Lifecycle
import java.util.Locale

/** The phone's back button or gesture, and Escape on a computer. The newest enabled one acts. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** Keeps the clock and battery readable when the app's colours differ from the phone's. */
@Composable
internal expect fun SystemBars(dark: Boolean)

@Composable
internal expect fun KeepScreenOn(on: Boolean)

/** True when a screen reader is exploring by touch. Nothing should fade away from it. */
@Composable
internal expect fun rememberTouchExploration(): Boolean

@Composable
internal expect fun currentLocale(): Locale

/** From this state on the app counts as in front of the person, and may play its background sound. */
internal expect val InFront: Lifecycle.State

internal expect fun hanken(weight: Int): Font

/** Null when the bytes are not a picture. */
internal expect fun decodePicture(bytes: ByteArray): ImageBitmap?
