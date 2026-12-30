package app.bioenergetic.core.motion

import kotlin.math.sqrt

/** Result of placing a two-bone limb. [miss] is how far the end fell short of its target, in metres. */
data class LimbSolution(val upper: Quat, val lower: Quat, val mid: Vec3, val end: Vec3, val miss: Float)

/**
 * Places a limb so its end meets [target], bending towards [pole].
 * Limb frames point -Y along the bone with +X as the hinge.
 * Knees fold backwards ([hingeSign] = 1) and elbows fold forwards ([hingeSign] = -1).
 */
fun solveTwoBone(
    start: Vec3,
    target: Vec3,
    pole: Vec3,
    upperLength: Float,
    lowerLength: Float,
    hingeSign: Float,
): LimbSolution {
    val offset = target - start
    val dir = offset.normalized(-Vec3.UP)
    val reach = offset.length.coerceIn(
        kotlin.math.abs(upperLength - lowerLength) + 1e-3f,
        upperLength + lowerLength - 1e-3f,
    )
    val flat = pole - dir * (pole dot dir)
    val bend = if (flat.length > 1e-4f) flat.normalized() else perpendicular(dir)

    val along = (upperLength * upperLength - lowerLength * lowerLength + reach * reach) / (2f * reach)
    val out = sqrt((upperLength * upperLength - along * along).coerceAtLeast(0f))
    val mid = start + dir * along + bend * out
    val end = start + dir * reach

    val hinge = (bend cross dir).normalized() * hingeSign
    return LimbSolution(
        upper = boneFrame(mid - start, hinge),
        lower = boneFrame(end - mid, hinge),
        mid = mid,
        end = end,
        miss = (target - end).length,
    )
}

fun boneFrame(direction: Vec3, hinge: Vec3): Quat {
    val y = -direction.normalized(-Vec3.UP)
    val x = (hinge - y * (hinge dot y)).normalized(perpendicular(y))
    return Quat.basis(x, y, x cross y)
}

private fun perpendicular(v: Vec3): Vec3 =
    (if (kotlin.math.abs(v.x) < 0.9f) Vec3.LEFT cross v else Vec3.FORWARD cross v).normalized()
