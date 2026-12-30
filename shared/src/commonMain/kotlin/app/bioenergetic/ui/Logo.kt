package app.bioenergetic.ui

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private const val BODY = "M256 318 C 250 276 214 270 176 246 C 122 212 108 156 140 122 C 152 110 166 104 180 104 " +
    "M256 318 C 262 276 298 270 336 246 C 390 212 404 156 372 122 C 360 110 346 104 332 104 M256 312 L256 392"
private const val GROUND = "M150 422 Q256 392 362 422"
private const val HEAD = "M214 158 a42 42 0 1 1 84 0 a42 42 0 1 1 -84 0"

/** Mind and body rising from one source and turning back to each other, drawn as a person on the ground. */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    val colours = MaterialTheme.colorScheme
    val mark = remember(colours.primary, colours.tertiary) { draw(colours.primary, colours.tertiary) }
    Image(mark, contentDescription = null, modifier)
}

private fun draw(body: Color, head: Color) = ImageVector.Builder("Logo", 64.dp, 64.dp, 512f, 512f).apply {
    listOf(BODY to 34f, GROUND to 20f).forEach { (path, width) ->
        addPath(
            addPathNodes(path), stroke = SolidColor(body), strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }
    addPath(addPathNodes(HEAD), fill = SolidColor(head))
}.build()
