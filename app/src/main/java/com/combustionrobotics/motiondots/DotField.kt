package com.combustionrobotics.motiondots

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Where every dot is and how visible it is. All sizes are in dp.
 *
 * The dots form a grid that covers the whole screen but only shows near the left and right edges.
 * At rest that is one column of four per side. As the grid flows, more columns fade in.
 */
class DotField(
    private val width: Float,
    private val height: Float,
    private val dynamic: Boolean,
    largerDots: Boolean,
    moreDots: Boolean,
) {
    class Dot(internal val bx: Float, internal val by: Float, internal val depth: Float, internal val size: Float) {
        var x = 0f
        var y = 0f
        var radius = 0f
        var alpha = 0f
    }

    val baseRadius = if (largerDots) 9f else 6f
    val dots: List<Dot>

    private val rows = if (moreDots) 7 else 4
    private val gaps = max(2, ((width - 2 * MARGIN) / 56f).roundToInt())
    private val pitchX = (width - 2 * MARGIN) / gaps
    private val pitchY = height / rows
    private val periodX = pitchX * (gaps + 1)
    private val periodY = pitchY * (rows + 1)

    private var offX = 0.0
    private var offY = 0.0
    private var energy = 0f

    init {
        val random = Random(7)
        fun jitter(range: Float) = if (dynamic) (random.nextFloat() - 0.5f) * range else 0f
        dots = List((gaps + 1) * (rows + 1)) { i ->
            val nearness = if (dynamic) random.nextFloat() else 0.5f
            Dot(
                bx = MARGIN + i % (gaps + 1) * pitchX + jitter(pitchX * 0.8f),
                by = (i / (gaps + 1) + 0.5f) * pitchY + jitter(pitchY * 0.8f),
                depth = 0.6f + 0.8f * nearness,
                size = 0.65f + 0.7f * nearness,
            )
        }
        layout()
    }

    /** Moves the field on by [dt] seconds. Returns false once nothing is moving any more. */
    fun step(vx: Float, vy: Float, dt: Float): Boolean {
        offX += vx * dt
        offY += vy * dt
        val speed = hypot(vx, vy)
        val target = min(1f, speed / FULL_SPEED)
        energy += (target - energy) * (1f - exp(-dt / if (target > energy) 0.25f else 0.8f))

        // Once calm, drift slowly to the nearest column so the resting dots line up with the edge.
        var settling = 0.0
        if (speed == 0f && !dynamic) {
            settling = floor(offX / pitchX + 0.5) * pitchX - offX
            offX += settling * (1f - exp(-dt / 1.2f))
        }
        layout()
        return speed > 0f || energy > 0.005f || abs(settling) > 0.1
    }

    private fun layout() {
        val band = REST_BAND + (width * 0.34f - REST_BAND).coerceAtLeast(0f) * energy
        for (d in dots) {
            d.x = wrap(d.bx + offX * d.depth, MARGIN - pitchX / 2, periodX)
            d.y = wrap(d.by + offY * d.depth, -pitchY / 2, periodY)
            val fromEdge = min(d.x, width - d.x)
            val fade = ((fromEdge - band * 0.6f) / (band * 0.4f)).coerceIn(0f, 1f)
            d.alpha = 1f - fade * fade * (3f - 2f * fade)
            d.radius = baseRadius * d.size
        }
    }

    private fun wrap(v: Double, start: Float, period: Float): Float {
        val t = (v - start) / period
        return (start + (t - floor(t)) * period).toFloat()
    }

    companion object {
        const val MARGIN = 16f
        const val REST_BAND = 36f
        const val FULL_SPEED = 160f // dp/s at which the dots reach furthest inward
    }
}
