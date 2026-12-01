package dev.widgetgarden.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the concentric progress rings in a 200x200 design space, scaled to [size].
 * Used both for the widget bitmap and the live, animated ring in the app.
 *
 * The outer "orbit" track at radius [ORBIT] is where the minute dot and the
 * seconds comet travel. On the widget those are drawn by an AnalogClock so they
 * move live without any app code running.
 */
object RingRenderer {
    const val ORBIT = 95f
    val RADII = floatArrayOf(83f, 70f, 57f, 44f)
    const val STROKE = 9.5f
    private const val TRACK = 0x2E8A8A9A

    fun draw(
        canvas: Canvas,
        size: Float,
        fractions: FloatArray,
        colors: Array<IntArray>,
        glowColor: Int,
        minuteAngle: Float? = null,
        secondAngle: Float? = null,
        accent: Int = 0xFFFFFFFF.toInt(),
    ) {
        val u = size / 200f
        canvas.save()
        canvas.scale(u, u)

        // Soft halo behind everything.
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(100f, 100f, 100f, intArrayOf(withAlpha(glowColor, 70), withAlpha(glowColor, 0)), null, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(100f, 100f, 100f, halo)

        // Orbit track for the live minute / second dots.
        val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.2f; color = TRACK
        }
        canvas.drawCircle(100f, 100f, ORBIT, orbit)
        for (i in 0 until 12) { // tiny hour ticks on the orbit
            val a = i * 30.0 * PI / 180.0
            val x = 100f + (ORBIT * sin(a)).toFloat(); val y = 100f - (ORBIT * cos(a)).toFloat()
            canvas.drawCircle(x, y, if (i % 3 == 0) 1.6f else 1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x668A8A9A })
        }

        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = STROKE; color = TRACK
        }
        for (i in RADII.indices) {
            val r = RADII[i]
            canvas.drawCircle(100f, 100f, r, track)
            val f = fractions.getOrElse(i) { 0f }.coerceIn(0f, 1f)
            if (f < 0.004f) continue
            drawArc(canvas, r, f, colors[i][0], colors[i][1])
        }

        if (minuteAngle != null) drawOrbitDot(canvas, minuteAngle, 4.2f, accent, 1f)
        if (secondAngle != null) {
            for (k in 3 downTo 1) drawOrbitDot(canvas, secondAngle - k * 4f, 2.2f - k * 0.4f, accent, 0.65f - k * 0.15f)
            drawOrbitDot(canvas, secondAngle, 2.2f, accent, 1f)
        }
        canvas.restore()
    }

    private fun drawArc(canvas: Canvas, r: Float, f: Float, c0: Int, c1: Int) {
        val oval = RectF(100f - r, 100f - r, 100f + r, 100f + r)
        val sweep = 360f * f
        val capDeg = (STROKE / 2f / r * 180f / PI).toFloat()
        val shader = SweepGradient(100f, 100f, intArrayOf(c0, c1, c1), floatArrayOf(0f, f, 1f)).apply {
            setLocalMatrix(Matrix().apply { setRotate(-90f - capDeg, 100f, 100f) })
        }

        // Glow pass
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = STROKE; strokeCap = Paint.Cap.ROUND
            this.shader = shader; alpha = 150
            maskFilter = BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawArc(oval, -90f, sweep, false, glow)

        // Crisp pass
        val crisp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = STROKE; strokeCap = Paint.Cap.ROUND
            this.shader = shader
        }
        canvas.drawArc(oval, -90f, sweep, false, crisp)

        // Glowing "comet head" at the tip
        val a = (-90f + sweep) * PI / 180.0
        val hx = 100f + (r * cos(a)).toFloat(); val hy = 100f + (r * sin(a)).toFloat()
        canvas.drawCircle(hx, hy, STROKE * 0.55f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(c1, 200); maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        })
        canvas.drawCircle(hx, hy, STROKE * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() })
    }

    private fun drawOrbitDot(canvas: Canvas, angleDeg: Float, radius: Float, color: Int, alpha: Float) {
        val a = angleDeg * PI / 180.0
        val x = 100f + (ORBIT * sin(a)).toFloat(); val y = 100f - (ORBIT * cos(a)).toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = withAlpha(color, (255 * alpha).toInt()) }
        canvas.drawCircle(x, y, radius * 1.8f, Paint(p).apply { this.color = withAlpha(color, (80 * alpha).toInt()) })
        canvas.drawCircle(x, y, radius, p)
    }
}
