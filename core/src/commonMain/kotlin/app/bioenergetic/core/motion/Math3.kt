package app.bioenergetic.core.motion

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

const val DEG: Float = (PI / 180.0).toFloat()

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)

    fun normalized(fallback: Vec3 = UP): Vec3 = length.let { if (it < 1e-6f) fallback else this * (1f / it) }
    fun lerp(o: Vec3, t: Float) = this + (o - this) * t

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UP = Vec3(0f, 1f, 0f)
        val FORWARD = Vec3(0f, 0f, 1f)
        val LEFT = Vec3(1f, 0f, 0f)
    }
}

data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {
    operator fun times(o: Quat) = Quat(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    operator fun times(v: Vec3): Vec3 {
        val q = Vec3(x, y, z)
        val t = (q cross v) * 2f
        return v + t * w + (q cross t)
    }

    val inverse get() = Quat(-x, -y, -z, w)

    fun normalized(): Quat {
        val s = 1f / sqrt(x * x + y * y + z * z + w * w)
        return Quat(x * s, y * s, z * s, w * s)
    }

    fun slerp(other: Quat, t: Float): Quat {
        var d = x * other.x + y * other.y + z * other.z + w * other.w
        val o = if (d < 0f) Quat(-other.x, -other.y, -other.z, -other.w) else other
        d = kotlin.math.abs(d)
        val (a, b) = if (d > 0.9995f) {
            1f - t to t
        } else {
            val angle = acos(d)
            sin((1f - t) * angle) / sin(angle) to sin(t * angle) / sin(angle)
        }
        return Quat(x * a + o.x * b, y * a + o.y * b, z * a + o.z * b, w * a + o.w * b).normalized()
    }

    companion object {
        val IDENTITY = Quat(0f, 0f, 0f, 1f)

        fun axisAngle(axis: Vec3, degrees: Float): Quat {
            val half = degrees * DEG / 2f
            val v = axis.normalized() * sin(half)
            return Quat(v.x, v.y, v.z, cos(half))
        }

        /** Degrees, applied as yaw, then pitch, then roll. +pitch bends forward, +yaw turns left, +roll leans right. */
        fun euler(pitch: Float, yaw: Float, roll: Float) =
            axisAngle(Vec3.UP, yaw) * axisAngle(Vec3.LEFT, pitch) * axisAngle(Vec3.FORWARD, roll)

        /** Rotation whose local axes map onto the given orthonormal world axes. */
        fun basis(x: Vec3, y: Vec3, z: Vec3): Quat {
            val trace = x.x + y.y + z.z
            return when {
                trace > 0f -> {
                    val s = sqrt(trace + 1f) * 2f
                    Quat((y.z - z.y) / s, (z.x - x.z) / s, (x.y - y.x) / s, s / 4f)
                }
                x.x > y.y && x.x > z.z -> {
                    val s = sqrt(1f + x.x - y.y - z.z) * 2f
                    Quat(s / 4f, (y.x + x.y) / s, (z.x + x.z) / s, (y.z - z.y) / s)
                }
                y.y > z.z -> {
                    val s = sqrt(1f + y.y - x.x - z.z) * 2f
                    Quat((y.x + x.y) / s, s / 4f, (z.y + y.z) / s, (z.x - x.z) / s)
                }
                else -> {
                    val s = sqrt(1f + z.z - x.x - y.y) * 2f
                    Quat((z.x + x.z) / s, (z.y + y.z) / s, s / 4f, (x.y - y.x) / s)
                }
            }.normalized()
        }
    }
}
