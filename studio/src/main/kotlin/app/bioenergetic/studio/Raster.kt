package app.bioenergetic.studio

import app.bioenergetic.core.motion.Camera
import app.bioenergetic.core.motion.Quat
import app.bioenergetic.core.motion.Vec3
import app.bioenergetic.core.motion.vec
import java.awt.image.BufferedImage
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

/** A small software renderer, so exercises can be checked without a phone or GPU. */
class Raster(private val width: Int, private val height: Int, camera: Camera, extraTurn: Float, backdrop: Boolean = true) {
    private val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    private val depth = FloatArray(width * height) { Float.POSITIVE_INFINITY }
    private val target = vec(camera.target)
    private val view = Quat.euler(camera.lift, 0f, 0f) * Quat.euler(0f, -(camera.turn + extraTurn), 0f)
    private val distance = camera.distance
    private val scale = height * 28f / 24f
    private val light = Vec3(-0.35f, 0.6f, 0.72f).normalized()

    init {
        if (backdrop) {
            val g = image.createGraphics()
            g.color = java.awt.Color(223, 232, 234)
            g.fillRect(0, 0, width, height)
            g.dispose()
            floorGrid()
        }
    }

    private fun toEye(p: Vec3) = view * (p - target)

    private fun floorGrid() {
        for (i in -8..8) for (j in 0..320) {
            val a = i * 0.25f
            val b = (j - 160) / 80f
            for (p in listOf(Vec3(a, 0f, b), Vec3(b, 0f, a))) {
                val e = toEye(p)
                val z = distance - e.z
                if (z < 0.1f) continue
                val x = (width / 2 + e.x / z * scale).toInt()
                val y = (height / 2 - e.y / z * scale).toInt()
                if (x in 0 until width && y in 0 until height) image.setRGB(x, y, OPAQUE or 0xC3D0D3)
            }
        }
    }

    fun draw(part: Part, positions: Array<Vec3>, normals: Array<Vec3>) {
        val eye = Array(positions.size) { toEye(positions[it]) }
        val turned = Array(normals.size) { view * normals[it] }
        val sx = FloatArray(eye.size) { width / 2 + eye[it].x / (distance - eye[it].z) * scale }
        val sy = FloatArray(eye.size) { height / 2 - eye[it].y / (distance - eye[it].z) * scale }
        val flat = part.colour.map { (it.pow(1 / 2.2f) * 255).toInt() }
        for (t in part.indices.indices step 3) {
            val a = part.indices[t]
            val b = part.indices[t + 1]
            val c = part.indices[t + 2]
            if (distance - eye[a].z < 0.1f || distance - eye[b].z < 0.1f || distance - eye[c].z < 0.1f) continue
            val area = (sx[b] - sx[a]) * (sy[c] - sy[a]) - (sy[b] - sy[a]) * (sx[c] - sx[a])
            if (area == 0f || (area > 0 && !part.twoSided)) continue
            val x0 = floor(minOf(sx[a], sx[b], sx[c])).toInt().coerceAtLeast(0)
            val x1 = ceil(maxOf(sx[a], sx[b], sx[c])).toInt().coerceAtMost(width - 1)
            val y0 = floor(minOf(sy[a], sy[b], sy[c])).toInt().coerceAtLeast(0)
            val y1 = ceil(maxOf(sy[a], sy[b], sy[c])).toInt().coerceAtMost(height - 1)
            for (y in y0..y1) for (x in x0..x1) {
                val px = x + 0.5f
                val py = y + 0.5f
                val v = ((px - sx[a]) * (sy[c] - sy[a]) - (py - sy[a]) * (sx[c] - sx[a])) / area
                val w = ((sx[b] - sx[a]) * (py - sy[a]) - (sy[b] - sy[a]) * (px - sx[a])) / area
                val u = 1 - v - w
                if (u < 0 || v < 0 || w < 0) continue
                val z = distance - (eye[a].z * u + eye[b].z * v + eye[c].z * w)
                val at = y * width + x
                if (z >= depth[at]) continue
                var rgb = flat
                val texture = part.texture
                if (texture != null && part.uvs != null) {
                    val tu = part.uvs[a * 2] * u + part.uvs[b * 2] * v + part.uvs[c * 2] * w
                    val tv = part.uvs[a * 2 + 1] * u + part.uvs[b * 2 + 1] * v + part.uvs[c * 2 + 1] * w
                    val texel = texture.getRGB(
                        (tu.mod(1f) * (texture.width - 1)).toInt(), (tv.mod(1f) * (texture.height - 1)).toInt(),
                    )
                    fun tint(k: Int) = part.tints?.let { it[a * 4 + k] * u + it[b * 4 + k] * v + it[c * 4 + k] * w } ?: 1f
                    if (part.cutout && (texel ushr 24) * tint(3) < 110) continue
                    rgb = List(3) { k -> (((texel shr (16 - 8 * k)) and 255) * flat[k] / 255 * tint(k).coerceIn(0f, 1f).pow(1 / 2.2f)).toInt() }
                }
                val n = (turned[a] * u + turned[b] * v + turned[c] * w).normalized()
                val facing = if (part.twoSided && n.z < 0) -n else n
                val lit = 0.45f + 0.7f * (facing dot light).coerceAtLeast(0f)
                fun shade(k: Int) = (rgb[k] * lit).toInt().coerceIn(0, 255)
                image.setRGB(x, y, OPAQUE or (shade(0) shl 16) or (shade(1) shl 8) or shade(2))
                depth[at] = z
            }
        }
    }

    fun finish() = image

    private companion object {
        const val OPAQUE = 0xFF shl 24
    }
}
