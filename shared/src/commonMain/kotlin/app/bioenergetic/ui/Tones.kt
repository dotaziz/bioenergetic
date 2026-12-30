package app.bioenergetic.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The colour of a need: [wash] fills the room, [card] a surface on it, [accent] words and buttons. */
data class Tone(val wash: Color, val card: Color, val accent: Color)

private class Shades(val light: Tone, val dark: Tone)

private fun tone(wash: Long, card: Long, accent: Long) = Tone(Color(wash), Color(card), Color(accent))

private val Tones = mapOf(
    "ground" to Shades(tone(0xFFDDE7DA, 0xFFD3E2CC, 0xFF36593F), tone(0xFF20342A, 0xFF2A4133, 0xFFB4D3B6)),
    "breathe" to Shades(tone(0xFFDAE7EB, 0xFFC9E1E7, 0xFF23566A), tone(0xFF1D343B, 0xFF214450, 0xFFA5CFDB)),
    "loosen" to Shades(tone(0xFFECE4DA, 0xFFF1DCC8, 0xFF74472A), tone(0xFF352A20, 0xFF4A3728, 0xFFEBC3A0)),
    "express" to Shades(tone(0xFFECE1E3, 0xFFEBD3D7, 0xFF773D4E), tone(0xFF36252B, 0xFF4B3039, 0xFFEBB6C2)),
    "partner" to Shades(tone(0xFFE4E1EC, 0xFFDDD6EA, 0xFF514377), tone(0xFF2A2639, 0xFF3A3450, 0xFFC9BCEB)),
)

@Composable
fun toneOf(need: String): Tone {
    val shades = Tones[need] ?: error("No colour for '$need'")
    return if (LocalDark.current) shades.dark else shades.light
}

/** Gives everything inside the colour of [need], or the usual lake colours when there is none. */
@Composable
fun Toned(need: String?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val tone = need?.let { toneOf(it) }
    val colours = if (tone == null) base else base.copy(
        primary = tone.accent, secondaryContainer = tone.card, primaryContainer = tone.card, background = tone.wash,
    )
    MaterialTheme(colours, typography = MaterialTheme.typography, content = content)
}
