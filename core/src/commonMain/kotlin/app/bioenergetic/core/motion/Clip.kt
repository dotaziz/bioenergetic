package app.bioenergetic.core.motion

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Serializable
data class Frame(
    val t: Float,
    /** Name of a shared pose to start from instead of the previous frame. */
    val base: String? = null,
    val set: Pose = Pose(),
    /** "soft" eases in and out, "steady" moves evenly, "quick" snaps like a kick or a blow. */
    val ease: String = "soft",
)

@Serializable
data class Actor(val who: String = "guide", val frames: List<Frame>)

/** Something in the room, or in a hand when [hold] names one, such as "guide.R". Then [pos] is ignored and [turn] rolls it in the grip. */
@Serializable
data class Prop(
    val kind: String,
    val pos: List<Float> = listOf(0f, 0f, 0f),
    val hold: String? = null,
    val turn: Float = 0f,
    val size: List<Float> = listOf(1f, 1f, 1f),
)

@Serializable
data class Camera(val target: List<Float> = listOf(0f, 0.9f, 0f), val turn: Float = 25f, val lift: Float = 6f, val distance: Float = 3.2f)

/** Plays once from 0 to [end], then repeats from [loopFrom]. */
@Serializable
data class Clip(
    val end: Float,
    val loopFrom: Float = 0f,
    val actors: List<Actor>,
    val props: List<Prop> = emptyList(),
    val camera: Camera = Camera(),
)

const val BREATH_IN = 2.4f
const val BREATH_OUT = 3.6f

/** Resting breath from 0 (empty) to 1 (full): a shorter breath in and a longer breath out. */
fun breathAt(seconds: Float): Float {
    val t = seconds % (BREATH_IN + BREATH_OUT)
    val phase = if (t < BREATH_IN) t / BREATH_IN else 1f - (t - BREATH_IN) / BREATH_OUT
    return (0.5 - 0.5 * cos(phase * PI)).toFloat()
}

class ClipPlayer(private val clip: Clip, private val solver: PoseSolver, who: String, poses: Map<String, Pose>) {
    private val times: List<Float>
    private val eases: List<String>
    private val frames: List<Pose>

    init {
        val actor = clip.actors.firstOrNull { it.who == who } ?: error("No actor '$who' in this clip")
        require(actor.frames.isNotEmpty() && actor.frames.first().t == 0f) { "The first frame must be at 0 seconds" }
        require(actor.frames.zipWithNext().all { (a, b) -> a.t < b.t }) { "Frames must be in time order" }
        require(clip.loopFrom < clip.end) { "The loop must start before the clip ends" }
        times = actor.frames.map { it.t }
        eases = actor.frames.map { it.ease }
        var last = Pose()
        frames = actor.frames.map { frame ->
            val base = frame.base?.let { poses[it] ?: error("Unknown pose '$it'") } ?: last
            frame.set.over(base).also { last = it }
        }
    }

    fun clipTime(seconds: Float) =
        if (seconds < clip.end) seconds else clip.loopFrom + (seconds - clip.loopFrom) % (clip.end - clip.loopFrom)

    fun at(seconds: Float): SolvedPose {
        val t = clipTime(seconds)
        val i = times.indexOfLast { it <= t }.coerceAtLeast(0)
        val a = frames[i]
        val solved = if (i == frames.lastIndex) {
            solver.solve(shake(a, a.tremor ?: 0f, seconds))
        } else {
            val b = frames[i + 1]
            val k = ease((t - times[i]) / (times[i + 1] - times[i]), eases[i + 1])
            val tremor = (a.tremor ?: 0f) + ((b.tremor ?: 0f) - (a.tremor ?: 0f)) * k
            val mixed = shake(a.mix(b, k), tremor, seconds)
            if (a.sameKind(b)) {
                solver.solve(mixed)
            } else {
                // Only limbs that change between "placed" and "swung" are blended, so planted feet stay put.
                solver.solve(mixed.keepingKind(a, b)).blend(solver.solve(mixed.keepingKind(b, a)), k)
            }
        }
        val held = a.breath
        val breath = if (held != null) held + ((frames.getOrNull(i + 1)?.breath ?: held) - held) *
            ease((t - times[i]) / ((times.getOrNull(i + 1) ?: (t + 1f)) - times[i]), "soft") else breathAt(seconds)
        return SolvedPose(
            solved.rotations, solved.rootPosition, solved.shifts,
            solved.face + mapOf("bellyBreath" to breath, "chestBreath" to breath * 0.5f), solved.misses,
        )
    }

    private fun shake(pose: Pose, amount: Float, seconds: Float): Pose {
        val root = pose.root ?: return pose
        if (amount <= 0f) return pose
        val wave = sin(seconds * 2f * PI.toFloat() * 7.3f) + 0.4f * sin(seconds * 2f * PI.toFloat() * 11.1f)
        fun Leg?.shaken() = this?.swing?.let { copy(knee = knee + wave * amount * 1.8f) } ?: this
        return pose.copy(
            root = if (root.settle == null) root.copy(pos = listOf(root.pos[0], root.pos[1] + wave * amount * 0.0022f, root.pos[2])) else root,
            legL = pose.legL.shaken(), legR = pose.legR.shaken(),
        )
    }
}

private fun ease(t: Float, kind: String) = when (kind) {
    "soft" -> t * t * (3f - 2f * t)
    "steady" -> t
    "quick" -> 1f - (1f - t) * (1f - t) * (1f - t)
    else -> error("Unknown ease '$kind'")
}

private fun sameKind(a: Arm?, b: Arm?) = a?.hand.isNullOrEmpty() == b?.hand.isNullOrEmpty() && a?.at == b?.at &&
    (a?.point == null) == (b?.point == null) && (a?.palm == null) == (b?.palm == null) &&
    (a?.elbowTo == null) == (b?.elbowTo == null)

private fun sameKind(a: Leg?, b: Leg?) =
    (a?.ball == null) == (b?.ball == null) && (a?.kneeTo == null) == (b?.kneeTo == null)

private fun sameKind(a: Root?, b: Root?) = (a?.settle == null) == (b?.settle == null)

private fun Pose.sameKind(o: Pose) = sameKind(root, o.root) && sameKind(armL, o.armL) && sameKind(armR, o.armR) &&
    sameKind(legL, o.legL) && sameKind(legR, o.legR)

/** This mixed pose, with every part that cannot be mixed taken from [mine]. */
private fun Pose.keepingKind(mine: Pose, other: Pose) = copy(
    root = if (sameKind(mine.root, other.root)) root else mine.root,
    armL = if (sameKind(mine.armL, other.armL)) armL else mine.armL,
    armR = if (sameKind(mine.armR, other.armR)) armR else mine.armR,
    legL = if (sameKind(mine.legL, other.legL)) legL else mine.legL,
    legR = if (sameKind(mine.legR, other.legR)) legR else mine.legR,
)

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun mix(a: List<Float>?, b: List<Float>?, t: Float): List<Float>? = when {
    a == null && b == null -> null
    else -> List((a ?: b)!!.size) { mix(a?.get(it) ?: 0f, b?.get(it) ?: 0f, t) }
}

private fun Pose.mix(o: Pose, t: Float) = Pose(
    root = if (root == null || o.root == null) o.root ?: root else Root(
        mix(root.pos, o.root.pos, t)!!, mix(root.rot, o.root.rot, t)!!,
        root.settle?.let { mix(it, o.root.settle ?: it, t) },
    ),
    spine = mix(spine, o.spine, t), chest = mix(chest, o.chest, t), neck = mix(neck, o.neck, t), head = mix(head, o.head, t),
    shoulderL = mix(shoulderL, o.shoulderL, t), shoulderR = mix(shoulderR, o.shoulderR, t),
    armL = mix(armL, o.armL, t), armR = mix(armR, o.armR, t), legL = mix(legL, o.legL, t), legR = mix(legR, o.legR, t),
    fingersL = mix(fingersL ?: o.fingersL, o.fingersL ?: fingersL, t), fingersR = mix(fingersR ?: o.fingersR, o.fingersR ?: fingersR, t),
    jaw = mix(jaw, o.jaw, t), eyes = mix(eyes, o.eyes, t), tongue = mix(tongue ?: 0f, o.tongue ?: 0f, t),
    face = lerp(face.orEmpty(), o.face.orEmpty(), t),
)

private fun mix(a: Arm?, b: Arm?, t: Float): Arm? {
    if (a == null || b == null) return if (t < 0.5f) a else b
    return Arm(
        mix(a.hand, b.hand, t), a.at, mix(a.elbowTo, b.elbowTo, t), mix(a.swing, b.swing, t), mix(a.elbow, b.elbow, t),
        mix(a.point, b.point, t), mix(a.palm, b.palm, t), mix(a.wrist, b.wrist, t)!!,
    )
}

private fun mix(a: Leg?, b: Leg?, t: Float): Leg? {
    if (a == null || b == null) return if (t < 0.5f) a else b
    return Leg(
        mix(a.ball, b.ball, t), mix(a.heel, b.heel, t), mix(a.out, b.out, t), mix(a.facing, b.facing, t),
        mix(a.kneeTo, b.kneeTo, t), mix(a.swing, b.swing, t), mix(a.knee, b.knee, t), mix(a.ankle, b.ankle, t),
    )
}
