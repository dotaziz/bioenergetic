package app.bioenergetic.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.bioenergetic.Guide
import app.bioenergetic.avatar.floorLine

/** Holds the place of the 3D guide in tests, which have no graphics card. */
val StandInGuide: Guide = { look, performance, description, visible, modifier ->
    val colour = MaterialTheme.colorScheme.primary
    Canvas(modifier.semantics { contentDescription = description }) {
        if (visible) {
            val floor = size.height * floorLine(performance.clip.camera).coerceAtMost(0.95f)
            val tall = floor * 0.85f
            fun at(x: Float, up: Float) = Offset(size.width / 2 + x * tall, floor - up * tall)
            fun limb(from: Offset, to: Offset, wide: Float) = drawLine(colour, from, to, wide * tall, StrokeCap.Round)
            drawCircle(look.skin.swatch, 0.075f * tall, at(0f, 0.92f))
            limb(at(0f, 0.74f), at(0f, 0.52f), 0.17f)
            listOf(-1f, 1f).forEach { side ->
                limb(at(side * 0.11f, 0.77f), at(side * 0.17f, 0.45f), 0.05f)
                limb(at(side * 0.045f, 0.5f), at(side * 0.07f, 0.03f), 0.075f)
            }
        }
    }
}
