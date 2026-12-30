package app.bioenergetic.avatar

import androidx.compose.runtime.Composable

/** Java has no way to ask the system, so the guide and the ground keep moving. */
@Composable
actual fun rememberReducedMotion() = false
