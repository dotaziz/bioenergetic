package app.bioenergetic.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import app.bioenergetic.core.motion.breathAt
import app.bioenergetic.avatar.rememberReducedMotion

/** The floor the guide stands on. It swells and settles at the pace of a resting breath. */
@Composable
fun Ground(line: Float, floor: Color, light: Color, shadow: Color, modifier: Modifier = Modifier) {
    val still = rememberReducedMotion()
    var breath by remember { mutableFloatStateOf(0f) }
    if (!still) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { breath = breathAt((it - start) / 1e9f) }
        }
    }
    Canvas(modifier) {
        val centre = Offset(size.width / 2, size.height * line * 0.48f)
        drawCircle(
            Brush.radialGradient(listOf(light, light.copy(alpha = 0f)), centre, size.width * (0.72f + 0.05f * breath)),
            radius = size.width * (0.72f + 0.05f * breath), center = centre,
        )
        val edge = size.height * line + 14.dp.toPx()
        val crest = edge - (22.dp.toPx() + 12.dp.toPx() * breath) * 2
        drawPath(
            Path().apply {
                moveTo(0f, edge)
                quadraticTo(size.width / 2, crest, size.width, edge)
                // Twice as deep as the screen, so no edge shows when a page lifts the floor.
                lineTo(size.width, size.height * 2)
                lineTo(0f, size.height * 2)
                close()
            },
            floor,
        )
        val feet = Offset(size.width / 2, size.height * line + 12.dp.toPx())
        val reach = size.width * 0.24f
        scale(1f, 0.16f, feet) {
            drawCircle(Brush.radialGradient(listOf(shadow, shadow.copy(alpha = 0f)), feet, reach), reach, feet)
        }
    }
}
