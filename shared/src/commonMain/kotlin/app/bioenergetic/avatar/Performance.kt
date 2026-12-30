package app.bioenergetic.avatar

import androidx.compose.runtime.Composable
import app.bioenergetic.core.motion.Camera
import app.bioenergetic.core.motion.Clip
import app.bioenergetic.core.motion.Pose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A movement to perform. [seconds] is read every frame; when it is null the clip runs freely from [start]. */
class Performance(
    val clip: Clip,
    val poses: Map<String, Pose>,
    val start: Float = 0f,
    val seconds: (() -> Float)? = null,
)

/** The lens every guide is drawn with, in millimetres on a picture 24 mm high. */
const val LENS = 28f

private const val RADIANS = (PI / 180).toFloat()

/** How far down the picture the floor under the camera's target appears, from 0 at the top to 1. */
fun floorLine(camera: Camera): Float {
    val lift = camera.lift * RADIANS
    val height = camera.target[1]
    return 0.5f + LENS / 24f * height * cos(lift) / (camera.distance + height * sin(lift))
}

/** True when the person has asked their system for less movement. */
@Composable
expect fun rememberReducedMotion(): Boolean
