package com.combustionrobotics.motiondots

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Turns phone acceleration into the speed at which the dots flow, in dp/s.
 *
 * The dots flow opposite to the vehicle's acceleration and rest at steady speed.
 * Screen axes: +x is right, +y is down. No Android classes here, so it runs in plain unit tests.
 */
class MotionEngine {
    var vx = 0f
        private set
    var vy = 0f
        private set

    private var lat1 = 0f
    private var lat2 = 0f
    private var fwd1 = 0f
    private var fwd2 = 0f

    /**
     * @param a linear acceleration (gravity removed), m/s², x = screen right, y = screen up, z = out of the screen
     * @param g gravity sensor reading in the same axes. It points up when the phone is still.
     */
    fun update(a: FloatArray, g: FloatArray, dt: Float) {
        val gLen = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        if (gLen < 1f || dt <= 0f) return
        val ux = g[0] / gLen
        val uy = g[1] / gLen
        val uz = g[2] / gLen

        // "Right" is the screen's x axis, laid flat on the road plane.
        val rLen = sqrt(1f - (ux * ux).coerceAtMost(1f))
        if (rLen < 0.2f) return // phone is on its side, right is undefined
        val rx = (1f - ux * ux) / rLen
        val ry = -ux * uy / rLen
        val rz = -ux * uz / rLen
        // "Forward" is up × right: into the screen if upright, top of the phone if flat.
        val fx = uy * rz - uz * ry
        val fy = uz * rx - ux * rz
        val fz = ux * ry - uy * rx

        val lat = a[0] * rx + a[1] * ry + a[2] * rz
        val fwd = a[0] * fx + a[1] * fy + a[2] * fz

        // Two low-pass steps: keeps turns and braking, drops road and engine vibration.
        val k = 1f - exp(-2f * PI.toFloat() * CUTOFF_HZ * dt.coerceAtMost(0.1f))
        lat1 += k * (lat - lat1)
        lat2 += k * (lat1 - lat2)
        fwd1 += k * (fwd - fwd1)
        fwd2 += k * (fwd1 - fwd2)

        val size = hypot(lat2, fwd2)
        if (size <= DEAD_ZONE) {
            vx = 0f
            vy = 0f
            return
        }
        val speed = MAX_SPEED * tanh((size - DEAD_ZONE) * GAIN / MAX_SPEED)
        vx = -lat2 / size * speed // turning left pushes the dots right
        vy = fwd2 / size * speed // speeding up pushes the dots down
    }

    val moving get() = abs(vx) + abs(vy) > 0f

    companion object {
        const val CUTOFF_HZ = 1.2f
        const val DEAD_ZONE = 0.12f // m/s²
        const val GAIN = 90f // dp/s per m/s²
        const val MAX_SPEED = 420f // dp/s
    }
}
