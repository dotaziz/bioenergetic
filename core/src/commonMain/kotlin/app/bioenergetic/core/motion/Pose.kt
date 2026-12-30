package app.bioenergetic.core.motion

import kotlinx.serialization.Serializable

/**
 * One body position. Distances are metres and angles are degrees.
 *
 * The world has +Y up. A standing guide faces +Z and their left is +X. Rotations are [pitch, yaw, roll]:
 * +pitch bends forward, +yaw turns left, +roll leans right. Every property left out is inherited from the
 * previous frame.
 */
@Serializable
data class Pose(
    val root: Root? = null,
    /** Lower back, relative to the pelvis. */
    val spine: List<Float>? = null,
    /** Upper back, relative to the lower back. */
    val chest: List<Float>? = null,
    val neck: List<Float>? = null,
    val head: List<Float>? = null,
    /** Shoulder girdle as [raise, forward]. */
    val shoulderL: List<Float>? = null,
    val shoulderR: List<Float>? = null,
    val armL: Arm? = null,
    val armR: Arm? = null,
    val legL: Leg? = null,
    val legR: Leg? = null,
    /** Fingers as [curl 0..1, spread 0..1]. */
    val fingersL: List<Float>? = null,
    val fingersR: List<Float>? = null,
    /** Jaw as [open degrees, forward mm, left mm]. */
    val jaw: List<Float>? = null,
    /** Gaze as [left, up]. */
    val eyes: List<Float>? = null,
    /** Tongue out, 0..1. */
    val tongue: Float? = null,
    /** Expression weights such as lipsReach or browsUp, 0..1. */
    val face: Map<String, Float>? = null,
    /** Involuntary leg vibration, 0..1. */
    val tremor: Float? = null,
    /** Breath held in the body, 0..1. Leave out for natural breathing. */
    val breath: Float? = null,
) {
    fun over(base: Pose) = Pose(
        root ?: base.root, spine ?: base.spine, chest ?: base.chest, neck ?: base.neck, head ?: base.head,
        shoulderL ?: base.shoulderL, shoulderR ?: base.shoulderR, armL ?: base.armL, armR ?: base.armR,
        legL ?: base.legL, legR ?: base.legR, fingersL ?: base.fingersL, fingersR ?: base.fingersR,
        jaw ?: base.jaw, eyes ?: base.eyes, tongue ?: base.tongue, face ?: base.face,
        tremor ?: base.tremor, breath ?: base.breath,
    )

    /** The same position with left and right exchanged. */
    fun mirrored() = Pose(
        root?.copy(pos = root.pos.flipX(), rot = root.rot.flipTurn()),
        spine?.flipTurn(), chest?.flipTurn(), neck?.flipTurn(), head?.flipTurn(),
        shoulderR, shoulderL, armR?.mirrored(), armL?.mirrored(), legR?.mirrored(), legL?.mirrored(),
        fingersR, fingersL, jaw?.let { listOf(it[0], it[1], -it[2]) }, eyes?.let { listOf(-it[0], it[1]) },
        tongue, face, tremor, breath,
    )
}

/** Pelvis position and turn. With [settle], height is ignored and the torso rests on that surface height. */
@Serializable
data class Root(val pos: List<Float>, val rot: List<Float> = listOf(0f, 0f, 0f), val settle: Float? = null)

/**
 * Either place the [hand] in the world, or swing the arm from the shoulder.
 * [swing] is [forward, out to the side, twist inwards], where zero hangs straight down.
 */
@Serializable
data class Arm(
    val hand: List<Float>? = null,
    /** What touches [hand]: "wrist", "palm" or "tips". The last two need [point]. */
    val at: String = "wrist",
    /** Direction the elbow points. */
    val elbowTo: List<Float>? = null,
    val swing: List<Float>? = null,
    val elbow: Float = 0f,
    /** Direction the fingers point. */
    val point: List<Float>? = null,
    /** Direction the palm faces. */
    val palm: List<Float>? = null,
    /** Bend of the wrist when [point] is not given: [towards palm, towards thumb]. */
    val wrist: List<Float> = listOf(0f, 0f),
) {
    fun mirrored() = copy(
        hand = hand?.flipX(), elbowTo = elbowTo?.flipX(), point = point?.flipX(), palm = palm?.flipX(),
    )
}

/**
 * Either place the ball of the foot in the world ([ball] y = 0 is on the floor), or swing the leg from the hip.
 * [swing] is [forward, out to the side, twist outwards], where zero is straight down.
 */
@Serializable
data class Leg(
    val ball: List<Float>? = null,
    /** Heel lift. 180 is kneeling with the top of the foot on the floor. */
    val heel: Float = 0f,
    /** Toes turned outwards. */
    val out: Float = 0f,
    /** Compass direction of an untwisted foot; 0 faces +Z. */
    val facing: Float = 0f,
    val kneeTo: List<Float>? = null,
    val swing: List<Float>? = null,
    val knee: Float = 0f,
    /** Toes pointed (+) or heel pushed out (-). */
    val ankle: Float = 0f,
) {
    fun mirrored() = copy(ball = ball?.flipX(), kneeTo = kneeTo?.flipX(), facing = -facing)
}

private fun List<Float>.flipX() = listOf(-this[0], this[1], this[2])
private fun List<Float>.flipTurn() = listOf(this[0], -this[1], -this[2])
