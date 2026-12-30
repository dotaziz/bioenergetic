package app.bioenergetic.avatar

import androidx.compose.ui.graphics.Color

enum class Body(val label: String, val file: String) { Woman("Woman", "woman"), Man("Man", "man") }

enum class SkinTone(val label: String, val texture: String, val tint: Color, val swatch: Color) {
    Deep("Deep", "dark", Color(0xFFCEC3BE), Color(0xFF45291D)),
    Rich("Rich", "dark", Color.White, Color(0xFF6B4230)),
    Brown("Brown", "warm", Color(0xFFB49682), Color(0xFF93694B)),
    Tan("Tan", "warm", Color(0xFFDCC8B8), Color(0xFFC1946F)),
    Warm("Warm", "warm", Color(0xFFEBDCD0), Color(0xFFE0B794)),
    Fair("Fair", "light", Color(0xFFE6D3C8), Color(0xFFF0D3C0)),
}

enum class Face(val label: String, val morph: String?) { A("Face 1", null), B("Face 2", "faceB"), C("Face 3", "faceC") }

enum class Hair(val label: String, val mesh: String) {
    Afro("Afro", "afro"), Short("Short", "short"), Braid("Braid", "braid"),
    Ponytail("Ponytail", "ponytail"), Shaved("Shaved", "none"),
}

enum class Outfit(val label: String, val mesh: String) { Fitted("Tank and shorts", "fitted"), Sport("Tee and leggings", "sport") }

enum class TopColour(val label: String, val colour: Color) {
    Fern("Fern", Color(0xFF3B6F63)), Lake("Lake", Color(0xFF3D6480)), Plum("Plum", Color(0xFF6E4A66)),
    Ochre("Ochre", Color(0xFFB98A3C)), Stone("Stone", Color(0xFF8B9499)),
}

data class AvatarLook(
    val body: Body = Body.Woman,
    val skin: SkinTone = SkinTone.Rich,
    val face: Face = Face.A,
    val hair: Hair = Hair.Afro,
    val outfit: Outfit = Outfit.Fitted,
    val top: TopColour = TopColour.Fern,
) {
    /** The tee and leggings only exist for the woman's body. */
    val wornOutfit get() = if (body == Body.Man) Outfit.Fitted else outfit

    fun shows(part: String): Boolean = when {
        part.startsWith("hair:") -> part.substringAfter(':').substringBefore(':') == hair.mesh
        part.startsWith("outfit:") -> part.split(":")[1] == wornOutfit.mesh
        part.startsWith("body:under:") -> wornOutfit.mesh !in part.removePrefix("body:under:").split("+")
        else -> true
    }
}
