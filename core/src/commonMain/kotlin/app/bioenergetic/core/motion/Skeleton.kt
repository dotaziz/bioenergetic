package app.bioenergetic.core.motion

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class JointData(val name: String, val parent: String? = null, val position: List<Float>)

/** [surface] holds sample points on the skin as (joint index, x, y, z), used to rest the body on things. */
@Serializable
data class SkeletonData(
    val height: Float,
    val morphs: List<String>,
    val joints: List<JointData>,
    val surface: List<List<Float>> = emptyList(),
)

class Skeleton(val data: SkeletonData) {
    val names = data.joints.map { it.name }
    private val indices = names.withIndex().associate { (i, n) -> n to i }
    val rest = data.joints.map { vec(it.position) }
    val parents = IntArray(names.size) { i -> data.joints[i].parent?.let(::index) ?: -1 }

    init {
        require(parents.withIndex().all { (i, p) -> p < i }) { "Joints must be listed after their parents" }
    }

    fun index(name: String) = indices[name] ?: error("Unknown joint $name")
    fun rest(name: String) = rest[index(name)]

    /** This person resized so their legs match [other], letting anyone perform a movement made for someone else. */
    fun fitting(other: Skeleton): Pair<Skeleton, Float> {
        val scale = other.rest("upperleg01.L").y / rest("upperleg01.L").y
        val joints = data.joints.map { j -> j.copy(position = j.position.map { it * scale }) }
        val surface = data.surface.map { p -> listOf(p[0], p[1] * scale, p[2] * scale, p[3] * scale) }
        return Skeleton(data.copy(height = data.height * scale, joints = joints, surface = surface)) to scale
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = Skeleton(json.decodeFromString<SkeletonData>(text))
    }
}

fun vec(v: List<Float>): Vec3 {
    require(v.size == 3) { "Expected 3 numbers but got $v" }
    return Vec3(v[0], v[1], v[2])
}
