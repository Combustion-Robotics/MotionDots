package com.combustionrobotics.motiondots

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** Draws the dots. [velocity] gives the flow speed in dp/s for each frame. */
class DotsView(
    context: Context,
    private val settings: Settings,
    private val velocity: (timeNanos: Long) -> Pair<Float, Float>,
) : View(context) {

    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private var field: DotField? = null
    private var lastFrame = 0L

    /** Call after a settings change. */
    fun reload() {
        field = null
        wake()
    }

    /** Restarts drawing after the dots came to rest. */
    fun wake() = postInvalidateOnAnimation()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = reload()

    override fun onConfigurationChanged(newConfig: Configuration?) = reload()

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        val f = field ?: DotField(
            width / dp, height / dp, settings.dynamic, settings.largerDots, settings.moreDots,
        ).also {
            field = it
            setColors()
        }

        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.05f)
        val (vx, vy) = velocity(now)
        val active = f.step(vx, vy, dt)
        lastFrame = if (active) now else 0L

        for (d in f.dots) {
            if (d.alpha < 0.01f) continue
            halo.alpha = (d.alpha * 190).toInt()
            fill.alpha = (d.alpha * 255).toInt()
            canvas.drawCircle(d.x * dp, d.y * dp, (d.radius + 1.5f) * dp, halo)
            canvas.drawCircle(d.x * dp, d.y * dp, d.radius * dp, fill)
        }
        if (active) postInvalidateOnAnimation()
    }

    /** Dark dots in light mode, light dots in dark mode, with a thin ring for the opposite case. */
    private fun setColors() {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val rgb = settings.color.rgb
        fill.color = when {
            rgb != null -> rgb or (0xFF shl 24)
            night -> Color.rgb(210, 210, 215)
            else -> Color.rgb(60, 60, 67)
        }
        halo.color = if (night) Color.BLACK else Color.WHITE
    }
}
