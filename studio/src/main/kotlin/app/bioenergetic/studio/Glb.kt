package app.bioenergetic.studio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

class Part(
    val name: String,
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray?,
    val joints: IntArray?,
    val weights: FloatArray?,
    val morphs: Map<String, FloatArray>,
    val indices: IntArray,
    val colour: FloatArray,
    val texture: BufferedImage?,
    /** Red, green, blue and alpha for each vertex. */
    val tints: FloatArray?,
    val cutout: Boolean,
    val twoSided: Boolean,
)

/** Java brightens grey pictures when asked for colours, so their stored values are copied over instead. */
private fun BufferedImage.withPlainGreys(): BufferedImage {
    if (raster.numBands > 2) return this
    val plain = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until height) for (x in 0 until width) {
        val grey = raster.getSample(x, y, 0)
        val alpha = if (raster.numBands == 2) raster.getSample(x, y, 1) else 255
        plain.setRGB(x, y, (alpha shl 24) or (grey shl 16) or (grey shl 8) or grey)
    }
    return plain
}

/** Reads the subset of binary glTF written by tools/character. */
fun readGlb(file: File): List<Part> {
    val data = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    val size = data.getInt(12)
    val doc = Json.parseToJsonElement(String(data.array(), 20, size)).jsonObject
    val start = 28 + size
    fun list(name: String) = doc[name]?.jsonArray?.map { it.jsonObject }.orEmpty()
    val views = list("bufferViews")
    val accessors = list("accessors")
    fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
    fun offset(view: Int) = start + views[view].int("byteOffset")
    val width = mapOf("SCALAR" to 1, "VEC2" to 2, "VEC3" to 3, "VEC4" to 4)
    fun floats(i: Int): FloatArray = accessors[i].let { a ->
        val at = offset(a.int("bufferView"))
        FloatArray(a.int("count") * width.getValue(a.getValue("type").jsonPrimitive.content)) { data.getFloat(at + it * 4) }
    }
    fun ints(i: Int): IntArray = accessors[i].let { a ->
        val at = offset(a.int("bufferView"))
        val short = a.int("componentType") == 5123
        IntArray(a.int("count") * width.getValue(a.getValue("type").jsonPrimitive.content)) {
            if (short) data.getShort(at + it * 2).toInt() and 0xffff else data.getInt(at + it * 4)
        }
    }
    val images = list("images").map { image ->
        val view = image.int("bufferView")
        ImageIO.read(ByteArrayInputStream(data.array(), offset(view), views[view].int("byteLength"))).withPlainGreys()
    }
    val textures = list("textures").map { images[it.int("source")] }
    val materials = list("materials")
    return list("meshes").flatMap { mesh ->
        val targets = mesh["extras"]?.jsonObject?.get("targetNames")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        mesh.getValue("primitives").jsonArray.map { it.jsonObject }.map { p ->
            val attributes = p.getValue("attributes").jsonObject
            val material = materials[p.int("material")]
            val pbr = material.getValue("pbrMetallicRoughness").jsonObject
            Part(
                name = mesh.getValue("name").jsonPrimitive.content,
                positions = floats(attributes.int("POSITION")),
                normals = floats(attributes.int("NORMAL")),
                uvs = attributes["TEXCOORD_${pbr["baseColorTexture"]?.jsonObject?.get("texCoord")?.jsonPrimitive?.int ?: 0}"]?.let { floats(it.jsonPrimitive.int) },
                joints = attributes["JOINTS_0"]?.let { ints(it.jsonPrimitive.int) },
                weights = attributes["WEIGHTS_0"]?.let { floats(it.jsonPrimitive.int) },
                morphs = targets.zip(p["targets"]?.jsonArray.orEmpty()) { n, t -> n to floats(t.jsonObject.int("POSITION")) }.toMap(),
                indices = ints(p.int("indices")),
                colour = pbr.getValue("baseColorFactor").jsonArray.map { it.jsonPrimitive.float }.toFloatArray(),
                texture = pbr["baseColorTexture"]?.jsonObject?.let { textures[it.int("index")] },
                tints = attributes["COLOR_0"]?.jsonPrimitive?.int?.let { i ->
                    val values = floats(i)
                    if (accessors[i].getValue("type").jsonPrimitive.content == "VEC4") values
                    else FloatArray(values.size / 3 * 4) { if (it % 4 == 3) 1f else values[it / 4 * 3 + it % 4] }
                },
                cutout = (material["alphaMode"]?.jsonPrimitive?.contentOrNull ?: "OPAQUE") != "OPAQUE",
                twoSided = material["doubleSided"]?.jsonPrimitive?.contentOrNull == "true",
            )
        }
    }
}
