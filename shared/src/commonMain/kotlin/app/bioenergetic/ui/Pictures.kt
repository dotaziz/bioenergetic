package app.bioenergetic.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import app.bioenergetic.LocalPlatform
import app.bioenergetic.data.ContentFiles
import app.bioenergetic.warn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private val Loaded = ConcurrentHashMap<String, ImageBitmap>()

private fun load(content: ContentFiles, id: String): ImageBitmap? = try {
    content.open("cards/$id.webp").use { decodePicture(it.readBytes()) }?.also { Loaded[id] = it }
} catch (error: IOException) {
    warn("Pictures", "No picture for $id", error)
    null
}

/** The guide in the middle of the exercise, drawn in the exercise's own colour. Made by `studio cards`. */
@Composable
fun Picture(id: String, tone: Tone, modifier: Modifier = Modifier) {
    val content = LocalPlatform.current.files
    val picture by produceState(Loaded[id], id) { if (value == null) value = withContext(Dispatchers.IO) { load(content, id) } }
    picture?.let {
        val night = LocalDark.current
        val dark = lerp(tone.accent, Color.Black, if (night) 0.6f else 0.35f)
        val light = if (night) lerp(tone.accent, Color.White, 0.2f) else lerp(tone.accent, tone.card, 0.8f)
        Image(
            it, contentDescription = null, modifier, Alignment.BottomCenter, ContentScale.Fit,
            colorFilter = ColorFilter.colorMatrix(between(dark, light)),
        )
    }
}

/** Turns black into [dark] and the brightest grey in the pictures into [light]. */
private fun between(dark: Color, light: Color): ColorMatrix {
    fun row(from: Float, to: Float) = floatArrayOf((to - from) * GAIN, 0f, 0f, 0f, from * 255)
    return ColorMatrix(
        row(dark.red, light.red) + row(dark.green, light.green) + row(dark.blue, light.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f),
    )
}

private const val GAIN = 1.7f
