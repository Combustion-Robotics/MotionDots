package com.combustionrobotics.motiondots

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MotionTest {
    private val g = 9.81f
    private val upright = floatArrayOf(0f, g, 0f)
    private val flat = floatArrayOf(0f, 0f, g)

    private fun run(gravity: FloatArray, seconds: Float = 3f, accel: (Float) -> FloatArray) = MotionEngine().apply {
        val dt = 1 / 60f
        for (i in 0 until (seconds / dt).toInt()) update(accel(i * dt), gravity, dt)
    }

    @Test fun speedingUpMovesDotsDown() {
        // Forward is into the screen when upright, and the top of the phone when flat.
        for (e in listOf(run(upright) { floatArrayOf(0f, 0f, -2f) }, run(flat) { floatArrayOf(0f, 2f, 0f) })) {
            assertTrue(e.vy > 50f)
            assertEquals(0f, e.vx, 1f)
        }
    }

    @Test fun brakingMovesDotsUp() = assertTrue(run(upright) { floatArrayOf(0f, 0f, 3f) }.vy < -50f)

    @Test fun rightTurnMovesDotsLeft() = assertTrue(run(upright) { floatArrayOf(2f, 0f, 0f) }.vx < -50f)

    @Test fun leftTurnMovesDotsRight() = assertTrue(run(flat) { floatArrayOf(-2f, 0f, 0f) }.vx > 50f)

    @Test fun tiltedPhoneGivesTheSameResultAsUpright() {
        val t = 0.7f
        val tilted = run(floatArrayOf(0f, g * cos(t), g * sin(t))) { floatArrayOf(0f, 2 * sin(t), -2 * cos(t)) }
        assertEquals(run(upright) { floatArrayOf(0f, 0f, -2f) }.vy, tilted.vy, 1f)
    }

    @Test fun potholesDoNotMoveDots() {
        val bumps = run(upright) { floatArrayOf(0f, 3 * sin(2 * PI.toFloat() * 12 * it), 0f) }
        assertFalse(bumps.moving)
    }

    @Test fun roadVibrationIsFilteredOut() {
        val shake = run(upright) { floatArrayOf(3 * sin(2 * PI.toFloat() * 15 * it), 0f, 0f) }
        assertTrue(abs(shake.vx) < 3f)
    }

    @Test fun steadySpeedRests() = assertFalse(run(upright) { floatArrayOf(0.05f, 0f, 0.05f) }.moving)

    private fun DotField.visible() = dots.filter { it.alpha > 0.5f && it.y in 0f..800f && it.x in 0f..400f }

    @Test fun restShowsFourDotsPerSide() {
        val v = DotField(400f, 800f, dynamic = false, largerDots = false, moreDots = false).visible()
        assertEquals(4, v.count { it.x < 200 })
        assertEquals(4, v.count { it.x > 200 })
    }

    @Test fun returnsToFourPerSideAfterARide() {
        val f = DotField(400f, 800f, dynamic = false, largerDots = false, moreDots = false)
        repeat(100) { f.step(-133f, 70f, 1 / 60f) }
        assertTrue(f.visible().size > 8)
        var frames = 0
        while (f.step(0f, 0f, 1 / 60f)) assertTrue("never rests", ++frames < 900)
        assertEquals(4, f.visible().count { it.x < 200 })
        assertEquals(4, f.visible().count { it.x > 200 })
    }

    @Test fun middleOfScreenStaysClear() {
        for (dynamic in listOf(false, true)) {
            val f = DotField(400f, 800f, dynamic, largerDots = true, moreDots = true)
            repeat(300) {
                f.step(400f, 100f, 1 / 60f)
                assertTrue(f.dots.none { it.alpha > 0.01f && it.x in 140f..260f })
            }
        }
    }
}
