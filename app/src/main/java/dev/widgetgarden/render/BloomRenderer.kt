package dev.widgetgarden.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The Focus Bloom: a four-petal flower in a 200x200 design space. Finished sessions
 * are glowing petals; the running session's petal fills from the centre outwards.
 */
object BloomRenderer {
    private const val PINK = 0xFFFF4F8B.toInt()
    private const val PINK_LIGHT = 0xFFFFC2D6.toInt()
    private const val GOLD = 0xFFFFD166.toInt()
    private const val GOLD_DEEP = 0xFFF4A03A.toInt()
    private const val TAU = (2 * PI).toFloat()

    private const val INNER = 18f
    private const val TIP = 90f

    private val PETAL = Path().apply {
        moveTo(0f, -INNER)
        cubicTo(-34f, -36f, -28f, -82f, 0f, -TIP)
        cubicTo(28f, -82f, 34f, -36f, 0f, -INNER)
        close()
    }

    /**
     * @param done finished sessions today (only the first 4 are drawn)
     * @param growing 0..1 progress of the running session, or null when idle
     * @param pulse 0..1 breathing glow of the growing petal
     * @param ink colour for empty petal outlines (matches the widget text)
     * @param phase 0..1 celebration phase, or null when not celebrating
     */
    fun draw(canvas: Canvas, size: Float, done: Int, growing: Float?, pulse: Float, ink: Int, phase: Float? = null) {
        val u = size / 200f
        canvas.save()
        canvas.scale(u, u)
        canvas.translate(100f, 100f)

        val petals = done.coerceIn(0, 4)
        val full = petals == 4

        // Soft halo that gets stronger with every petal.
        if (petals > 0 || growing != null) {
            val strength = (petals + (growing ?: 0f) * 0.6f) / 4f
            canvas.drawCircle(0f, 0f, 98f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(0f, 0f, 98f, withAlpha(PINK, (40 + 90 * strength).toInt()), 0, Shader.TileMode.CLAMP)
            })
        }

        if (phase != null) canvas.rotate(sin(phase * TAU) * 8f)

        for (i in 0 until 4) {
            canvas.save()
            canvas.rotate(i * 90f)
            when {
                i < petals -> donePetal(canvas, 1f)
                i == petals && growing != null -> growingPetal(canvas, growing, pulse, ink)
                else -> emptyPetal(canvas, ink)
            }
            canvas.restore()
        }

        // Centre.
        val r = if (full) 19f else 15f
        canvas.drawCircle(0f, 0f, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(-4f, -4f, r * 1.4f, lerpColor(GOLD, 0xFFFFFFFF.toInt(), 0.4f), GOLD_DEEP, Shader.TileMode.CLAMP)
        })
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(0xFF9A5B12.toInt(), 150) }
        canvas.drawCircle(-4f, -3f, 1.8f, dot); canvas.drawCircle(4f, 2f, 1.8f, dot); canvas.drawCircle(2f, -6f, 1.5f, dot)

        if (phase != null || full) sparkles(canvas, phase ?: 0.15f)
        canvas.restore()
    }

    private fun donePetal(c: Canvas, alpha: Float) {
        c.drawPath(PETAL, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(PINK, (150 * alpha).toInt())
            maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawPath(PETAL, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, -INNER, 0f, -TIP, PINK, PINK_LIGHT, Shader.TileMode.CLAMP)
            this.alpha = (255 * alpha).toInt()
        })
        c.drawLine(0f, -INNER - 6f, 0f, -TIP + 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(0xFFFFFFFF.toInt(), 110); strokeWidth = 2.2f; strokeCap = Paint.Cap.ROUND
        })
    }

    private fun emptyPetal(c: Canvas, ink: Int) {
        c.drawPath(PETAL, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.6f; color = withAlpha(ink, 120)
            pathEffect = DashPathEffect(floatArrayOf(7f, 7f), 0f)
        })
    }

    private fun growingPetal(c: Canvas, progress: Float, pulse: Float, ink: Int) {
        emptyPetal(c, ink)
        // Breathing glow so the petal looks alive while you focus.
        c.drawPath(PETAL, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(PINK, (50 + 110 * pulse).toInt())
            maskFilter = BlurMaskFilter(10f + 8f * pulse, BlurMaskFilter.Blur.NORMAL)
        })
        val p = progress.coerceIn(0.04f, 1f)
        c.save()
        c.clipRect(-40f, -INNER - (TIP - INNER) * p, 40f, 0f)
        c.drawPath(PETAL, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, -INNER, 0f, -TIP, PINK, PINK_LIGHT, Shader.TileMode.CLAMP)
            alpha = 225
        })
        c.restore()
    }

    private fun sparkles(c: Canvas, phase: Float) {
        val spots = arrayOf(floatArrayOf(-70f, -70f), floatArrayOf(72f, -64f), floatArrayOf(-74f, 68f), floatArrayOf(70f, 72f))
        spots.forEachIndexed { i, (x, y) ->
            val tw = abs(sin((phase + i * 0.23f) * TAU))
            val s = 3f + 7f * tw
            val star = Path().apply {
                moveTo(x, y - s); quadTo(x, y, x + s, y); quadTo(x, y, x, y + s)
                quadTo(x, y, x - s, y); quadTo(x, y, x, y - s); close()
            }
            c.drawPath(star, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(if (i % 2 == 0) GOLD else PINK_LIGHT, (100 + 155 * tw).toInt())
            })
        }
    }
}
