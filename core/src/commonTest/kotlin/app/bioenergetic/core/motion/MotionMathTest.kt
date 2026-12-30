package app.bioenergetic.core.motion

import kotlin.test.Test
import kotlin.test.assertTrue

class MotionMathTest {
    private fun assertNear(expected: Vec3, actual: Vec3, tolerance: Float = 2e-3f) =
        assertTrue((expected - actual).length < tolerance, "expected $expected but was $actual")

    @Test
    fun eulerFollowsTheDocumentedDirections() {
        assertNear(Vec3.FORWARD, Quat.euler(90f, 0f, 0f) * Vec3.UP)
        assertNear(Vec3.LEFT, Quat.euler(0f, 90f, 0f) * Vec3.FORWARD)
        assertNear(-Vec3.LEFT, Quat.euler(0f, 0f, 90f) * Vec3.UP)
    }

    @Test
    fun basisRoundTripsEveryBranch() {
        listOf(
            Quat.euler(20f, 30f, 40f), Quat.euler(180f, 0f, 0f),
            Quat.euler(0f, 180f, 0f), Quat.euler(0f, 0f, 180f),
        ).forEach { q ->
            val b = Quat.basis(q * Vec3.LEFT, q * Vec3.UP, q * Vec3.FORWARD)
            assertNear(q * Vec3(1f, 2f, 3f), b * Vec3(1f, 2f, 3f))
        }
    }

    @Test
    fun kneeReachesTargetAndBendsForward() {
        val hip = Vec3(0f, 0.9f, 0f)
        val ankle = Vec3(0f, 0.1f, 0.05f)
        val s = solveTwoBone(hip, ankle, Vec3.FORWARD, 0.42f, 0.41f, hingeSign = 1f)
        assertNear(ankle, s.end)
        assertTrue(s.mid.z > 0.05f && s.miss < 1e-4f)
        assertNear(s.mid, hip + s.upper * Vec3(0f, -0.42f, 0f))
        assertNear(ankle, s.mid + s.lower * Vec3(0f, -0.41f, 0f))
        // Shared hinge: folding the knee is a positive rotation about +X.
        assertNear(s.upper * Vec3.LEFT, s.lower * Vec3.LEFT)
        assertTrue((s.upper.inverse * s.lower).x > 0f)
    }

    @Test
    fun elbowFoldsTheOtherWay() {
        val s = solveTwoBone(Vec3.ZERO, Vec3(0f, -0.4f, 0.1f), -Vec3.FORWARD, 0.28f, 0.25f, hingeSign = -1f)
        assertTrue(s.mid.z < 0f)
        assertTrue((s.upper.inverse * s.lower).x < 0f)
    }

    @Test
    fun unreachableTargetReportsTheMiss() {
        val s = solveTwoBone(Vec3.ZERO, Vec3(0f, -2f, 0f), Vec3.FORWARD, 0.4f, 0.4f, hingeSign = 1f)
        assertTrue(s.miss > 1.19f)
    }
}
