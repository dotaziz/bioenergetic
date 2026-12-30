package app.bioenergetic.core.motion

import kotlin.math.abs
import kotlin.math.atan2

/** Joint rotations relative to their parents, ready for a renderer. */
class SolvedPose(
    val rotations: List<Quat>,
    val rootPosition: Vec3,
    /** Extra joint movement such as the jaw sliding forward, by joint index. */
    val shifts: Map<Int, Vec3>,
    val face: Map<String, Float>,
    /** How far each placed hand or foot fell short of its target, in metres. */
    val misses: Map<String, Float>,
) {
    fun blend(o: SolvedPose, t: Float) = SolvedPose(
        rotations.zip(o.rotations) { a, b -> a.slerp(b, t) },
        rootPosition.lerp(o.rootPosition, t),
        (shifts.keys + o.shifts.keys).associateWith { (shifts[it] ?: Vec3.ZERO).lerp(o.shifts[it] ?: Vec3.ZERO, t) },
        lerp(face, o.face, t),
        // A limb on its way to a target is not a miss; one that both ends fail to reach is.
        misses.filterKeys { it in o.misses },
    )
}

class PoseSolver(val skeleton: Skeleton) {
    private val s = skeleton
    private val arms = listOf("L", "R").associateWith(::ArmRig)
    private val legs = listOf("L", "R").associateWith(::LegRig)
    private val torso = setOf(
        "root", "spine05", "spine04", "spine03", "spine02", "spine01", "neck01", "neck02", "neck03", "head",
    ).map(s::index).toSet()

    private inner class ArmRig(side: String) {
        val sign = if (side == "L") 1f else -1f
        val shoulder = s.index("upperarm01.$side")
        val upperTwist = s.index("upperarm02.$side")
        val elbow = s.index("lowerarm01.$side")
        val foreTwist = s.index("lowerarm02.$side")
        val wrist = s.index("wrist.$side")
        val clavicle = s.index("clavicle.$side")
        val upperDir = s.rest[elbow] - s.rest[shoulder]
        val lowerDir = s.rest[wrist] - s.rest[elbow]
        val hinge = -(upperDir cross lowerDir).normalized()
        val upperRest = boneFrame(upperDir, hinge)
        val lowerRest = boneFrame(lowerDir, hinge)
        val fingers = (1..5).map { f -> (1..3).map { s.index("finger$f-$it.$side") } }
        val point = (s.rest[fingers[2][0]] - s.rest[wrist]).normalized()
        val palm = ((s.rest[fingers[1][0]] - s.rest[wrist]) cross (s.rest[fingers[4][0]] - s.rest[wrist])).normalized() * -sign
        val handRest = boneFrame(point, point cross palm)
        val palmReach = (s.rest[fingers[2][0]] - s.rest[wrist]).length * 0.8f
        val tipReach = (s.rest[fingers[2][2]] - s.rest[wrist]).length + 0.025f
    }

    private inner class LegRig(side: String) {
        val sign = if (side == "L") 1f else -1f
        val hip = s.index("upperleg01.$side")
        val thighTwist = s.index("upperleg02.$side")
        val knee = s.index("lowerleg01.$side")
        val shinTwist = s.index("lowerleg02.$side")
        val ankle = s.index("foot.$side")
        val toe = s.index("toe.$side")
        val upperDir = s.rest[knee] - s.rest[hip]
        val lowerDir = s.rest[ankle] - s.rest[knee]
        val upperRest = boneFrame(upperDir, Vec3.LEFT)
        val lowerRest = boneFrame(lowerDir, Vec3.LEFT)
        val sole = s.rest[toe] - s.rest[ankle]
        val restYaw = atan2(sole.x, sole.z) / DEG
        val footRest = Quat.euler(0f, restYaw, 0f)
        val ballHeight = s.rest[toe].y
    }

    fun solve(pose: Pose): SolvedPose {
        val root = pose.root ?: Root(listOf(0f, s.rest[0].y, 0f))
        if (root.settle == null) return place(pose, vec(root.pos))
        // Rest the torso on the surface first, so hands and feet are then placed from the right height.
        val trial = place(pose, vec(root.pos))
        val frames = worldFrames(trial)
        val lowest = s.data.surface.filter { it[0].toInt() in torso }.minOfOrNull { skinPoint(frames, it).y }
            ?: error("This skeleton has no surface points to settle with")
        return place(pose, vec(root.pos) + Vec3(0f, root.settle - lowest, 0f))
    }

    fun skinPoint(frames: List<Pair<Quat, Vec3>>, point: List<Float>): Vec3 {
        val joint = point[0].toInt()
        val (turn, at) = frames[joint]
        return at + turn * (Vec3(point[1], point[2], point[3]) - s.rest[joint])
    }

    /** Turn and place of something gripped in a hand: +Y leaves the fist on the thumb side and +Z faces away from the palm. */
    fun grip(frames: List<Pair<Quat, Vec3>>, side: String): Pair<Quat, Vec3> {
        val rig = arms[side] ?: error("Unknown hand '$side'")
        val (turn, at) = frames[rig.wrist]
        // A relaxed grip lets the handle lean from the thumb towards the fingertips.
        // boneFrame lays its bone along -Y, and the handle leaves along +Y.
        val thumb = ((rig.point cross rig.palm) * -rig.sign * 0.8f + rig.point * 0.6f).normalized()
        return turn * boneFrame(-thumb, thumb cross rig.palm) to at + turn * (rig.point * rig.palmReach + rig.palm * 0.025f)
    }

    private fun place(pose: Pose, rootPosition: Vec3): SolvedPose {
        val world = arrayOfNulls<Quat>(s.names.size)
        val at = arrayOfNulls<Vec3>(s.names.size)
        val shifts = mutableMapOf<Int, Vec3>()
        val misses = mutableMapOf<String, Float>()

        fun locate(i: Int): Vec3 = at[i] ?: run {
            val p = s.parents[i]
            val turn = world[p] ?: error("${s.names[p]} is not posed yet")
            (locate(p) + turn * (s.rest[i] - s.rest[p])).also { at[i] = it }
        }

        fun chain(names: List<String>, total: List<Float>?) = names.forEach { name ->
            val i = s.index(name)
            val part = total?.map { it / names.size } ?: listOf(0f, 0f, 0f)
            world[i] = world[s.parents[i]]!! * Quat.euler(part[0], part[1], part[2])
        }

        val pelvis = euler(pose.root?.rot)
        world[0] = pelvis
        at[0] = rootPosition
        chain(listOf("spine05", "spine04", "spine03"), pose.spine)
        chain(listOf("spine02", "spine01"), pose.chest)
        chain(listOf("neck01", "neck02", "neck03"), pose.neck)
        chain(listOf("head"), pose.head)

        val head = world[s.index("head")]!!
        val jaw = s.index("jaw")
        world[jaw] = head * Quat.euler(pose.jaw?.get(0) ?: 0f, 0f, 0f)
        pose.jaw?.let { shifts[jaw] = Vec3(it[2] / 1000f, 0f, it[1] / 1000f) }
        val tongue = s.index("tongue00")
        world[tongue] = world[jaw]
        pose.tongue?.let { shifts[tongue] = Vec3(0f, 0.004f, 0.034f) * it }
        val gaze = Quat.euler(-(pose.eyes?.get(1) ?: 0f), pose.eyes?.get(0) ?: 0f, 0f)
        listOf("L", "R").forEach { world[s.index("eye.$it")] = head * gaze }

        val chest = world[s.index("spine01")]!!
        listOf("L" to pose.armL, "R" to pose.armR).forEach { (side, arm) ->
            val girdle = if (side == "L") pose.shoulderL else pose.shoulderR
            val curl = if (side == "L") pose.fingersL else pose.fingersR
            arms.getValue(side).solve(arm ?: RELAXED, girdle, curl, chest, world, ::locate) { misses["hand$side"] = it }
        }
        listOf("L" to pose.legL, "R" to pose.legR).forEach { (side, leg) ->
            legs.getValue(side).solve(leg ?: Leg(swing = listOf(0f, 0f, 0f)), pelvis, world, ::locate) {
                misses["foot$side"] = it
            }
        }

        val local = s.names.indices.map { i ->
            val turn = world[i] ?: world[s.parents[i]]!!.also { world[i] = it }
            if (i == 0) turn else (world[s.parents[i]]!!.inverse * turn).normalized()
        }
        return SolvedPose(local, rootPosition, shifts, pose.face.orEmpty(), misses.filterValues { it > 0.005f })
    }

    private fun ArmRig.solve(
        arm: Arm, girdle: List<Float>?, fingerPose: List<Float>?, chest: Quat,
        world: Array<Quat?>, locate: (Int) -> Vec3, onMiss: (Float) -> Unit,
    ) {
        val raise = girdle?.get(0) ?: 0f
        val forward = girdle?.get(1) ?: 0f
        world[clavicle] = chest * Quat.euler(0f, -sign * forward, sign * raise)
        world[s.parents[shoulder]] = world[clavicle]

        val upper: Quat
        val lower: Quat
        if (arm.hand != null) {
            val reach = when (arm.at) {
                "wrist" -> 0f
                "palm" -> palmReach
                "tips" -> tipReach
                else -> error("Unknown hand contact '${arm.at}'")
            }
            val point = arm.point?.let { vec(it).normalized() }
            require(reach == 0f || point != null) { "A hand placed by its ${arm.at} needs 'point'" }
            val target = vec(arm.hand) - (point ?: Vec3.ZERO) * reach
            val pole = arm.elbowTo?.let(::vec) ?: (chest * Vec3(sign * 0.5f, -0.4f, -1f))
            val r = solveTwoBone(locate(shoulder), target, pole, upperDir.length, lowerDir.length, -1f)
            onMiss(r.miss)
            upper = r.upper * upperRest.inverse
            lower = r.lower * lowerRest.inverse
        } else {
            val (flex, out, twist) = arm.swing ?: listOf(0f, 0f, 0f)
            val frame = chest * Quat.axisAngle(Vec3.FORWARD, sign * out) * Quat.axisAngle(Vec3.LEFT, -flex) *
                Quat.axisAngle(Vec3.UP, -sign * twist)
            upper = frame * upperRest.inverse
            lower = frame * Quat.axisAngle(Vec3.LEFT, -arm.elbow) * lowerRest.inverse
        }
        world[shoulder] = upper
        world[upperTwist] = upper
        world[elbow] = lower

        val hand = if (arm.point != null || arm.palm != null) {
            val y = (arm.point?.let(::vec) ?: (lower * point)).normalized()
            val facing = arm.palm?.let(::vec) ?: (lower * palm)
            boneFrame(y, y cross facing) * handRest.inverse
        } else {
            lower * Quat.axisAngle(point cross palm, arm.wrist[0]) * Quat.axisAngle(palm * sign, arm.wrist[1])
        }
        world[foreTwist] = lower * twistAbout((lower.inverse * hand).normalized(), lowerDir.normalized(), 0.6f)
        world[wrist] = hand

        val curl = fingerPose?.get(0) ?: 0.22f
        val spread = fingerPose?.get(1) ?: 0f
        fingers.forEachIndexed { f, bones ->
            val thumb = f == 0
            val along = (s.rest[bones[2]] - s.rest[bones[0]]).normalized()
            val bend = if (thumb) (along cross (point + palm).normalized()).normalized() else (along cross palm).normalized()
            var turn = hand * Quat.axisAngle(palm * sign, if (thumb) spread * 18f else (2.4f - f) * spread * 9f)
            bones.forEachIndexed { k, bone ->
                val degrees = curl * if (thumb) floatArrayOf(18f, 32f, 40f)[k] else floatArrayOf(72f, 95f, 62f)[k]
                turn *= Quat.axisAngle(bend, degrees)
                world[bone] = turn
            }
        }
    }

    private fun LegRig.solve(
        leg: Leg, pelvis: Quat, world: Array<Quat?>, locate: (Int) -> Vec3, onMiss: (Float) -> Unit,
    ) {
        val foot: Quat
        if (leg.ball != null) {
            val yaw = Quat.euler(0f, leg.facing + sign * leg.out, 0f)
            val turned = yaw * Quat.euler(leg.heel, 0f, 0f)
            foot = turned * footRest.inverse
            val ball = vec(leg.ball) + Vec3(0f, ballHeight, 0f)
            val target = ball - foot * sole
            val pole = leg.kneeTo?.let(::vec) ?: (pelvis * Vec3.FORWARD + yaw * Vec3.FORWARD * 0.6f)
            val r = solveTwoBone(locate(hip), target, pole, upperDir.length, lowerDir.length, 1f)
            onMiss(r.miss)
            world[hip] = r.upper * upperRest.inverse
            world[knee] = r.lower * lowerRest.inverse
            val planted = leg.heel in 5f..100f && abs(leg.ball[1]) < 0.06f
            world[toe] = if (planted) yaw * Quat.euler((leg.heel - 60f).coerceAtLeast(0f), 0f, 0f) * footRest.inverse else foot
        } else {
            val (flex, out, twist) = leg.swing ?: listOf(0f, 0f, 0f)
            val frame = pelvis * Quat.axisAngle(Vec3.FORWARD, sign * out) * Quat.axisAngle(Vec3.LEFT, -flex) *
                Quat.axisAngle(Vec3.UP, sign * twist)
            val shin = frame * Quat.axisAngle(Vec3.LEFT, leg.knee)
            world[hip] = frame * upperRest.inverse
            world[knee] = shin * lowerRest.inverse
            foot = shin * Quat.axisAngle(Vec3.LEFT, leg.ankle) * footRest.inverse
            world[toe] = foot
        }
        world[thighTwist] = world[hip]
        world[shinTwist] = world[knee]
        world[ankle] = foot
    }

    /** World turn and position of every joint. */
    fun worldFrames(pose: SolvedPose): List<Pair<Quat, Vec3>> {
        val out = ArrayList<Pair<Quat, Vec3>>(s.names.size)
        s.names.indices.forEach { i ->
            val p = s.parents[i]
            out += if (p < 0) {
                pose.rotations[i] to pose.rootPosition
            } else {
                val (turn, at) = out[p]
                val offset = s.rest[i] - s.rest[p] + (pose.shifts[i] ?: Vec3.ZERO)
                (turn * pose.rotations[i]).normalized() to at + turn * offset
            }
        }
        return out
    }

    private companion object {
        val RELAXED = Arm(swing = listOf(6f, 7f, 0f), elbow = 14f)
    }
}

private fun euler(v: List<Float>?) = if (v == null) Quat.IDENTITY else Quat.euler(v[0], v[1], v[2])

/** The part of [q] that spins about [axis], scaled by [share]. */
private fun twistAbout(q: Quat, axis: Vec3, share: Float): Quat {
    val along = Vec3(q.x, q.y, q.z) dot axis
    if (abs(along) < 1e-6f && abs(q.w) < 1e-6f) return Quat.IDENTITY
    var degrees = 2f * atan2(along, q.w) / DEG
    if (degrees > 180f) degrees -= 360f
    if (degrees < -180f) degrees += 360f
    return Quat.axisAngle(axis, degrees * share)
}

internal fun lerp(a: Map<String, Float>, b: Map<String, Float>, t: Float) =
    (a.keys + b.keys).associateWith { (a[it] ?: 0f) + ((b[it] ?: 0f) - (a[it] ?: 0f)) * t }
