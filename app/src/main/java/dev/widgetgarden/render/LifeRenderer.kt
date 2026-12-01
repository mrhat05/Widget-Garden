package dev.widgetgarden.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

object LifeRenderer {
    private const val TRACK = 0x338A8A9A

    /**
     * A ring split into 7 day-segments for the current week of your life.
     * Past days are full, today fills as the day goes on, future days are tracks.
     */
    fun weekRing(canvas: Canvas, size: Float, progress: Float, c0: Int, c1: Int) {
        val u = size / 100f
        canvas.save(); canvas.scale(u, u)
        val stroke = 9f
        val r = 50f - stroke / 2f - 3f
        val oval = RectF(50f - r, 50f - r, 50f + r, 50f + r)
        val gap = 14f
        val seg = 360f / 7f - gap
        val filledDays = progress * 7f

        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; color = TRACK
        }
        for (d in 0 until 7) {
            val start = -90f + gap / 2f + d * (360f / 7f)
            canvas.drawArc(oval, start, seg, false, track)
            val fill = (filledDays - d).coerceIn(0f, 1f)
            if (fill <= 0.02f) continue
            val color = lerpColor(c0, c1, d / 6f)
            val glow = Paint(track).apply {
                this.color = withAlpha(color, 140); maskFilter = BlurMaskFilter(3.5f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawArc(oval, start, seg * fill, false, glow)
            canvas.drawArc(oval, start, seg * fill, false, Paint(track).apply { this.color = color })
        }
        // Centre dot pulses brighter as the week fills.
        canvas.drawCircle(50f, 50f, 4f + 4f * progress, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(lerpColor(c0, c1, progress), 200)
        })
        canvas.restore()
    }

    /** 52 dots (2 rows of 26) for the weeks of your current year of age; the current week glows. */
    fun yearStrip(canvas: Canvas, width: Float, height: Float, filled: Int, c0: Int, c1: Int) {
        val total = 52
        val perRow = 26
        val step = width / perRow
        val rowH = height / 2f
        val r = minOf(step * 0.36f, rowH * 0.36f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until total) {
            val cx = step * (i % perRow + 0.5f)
            val cy = rowH * (i / perRow + 0.5f)
            when {
                i < filled -> {
                    paint.color = lerpColor(c0, c1, i / (total - 1f)); paint.maskFilter = null
                    canvas.drawCircle(cx, cy, r, paint)
                }
                i == filled -> {
                    paint.color = withAlpha(c1, 160); paint.maskFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(cx, cy, r * 1.6f, paint)
                    paint.color = 0xFFFFFFFF.toInt(); paint.maskFilter = null
                    canvas.drawCircle(cx, cy, r * 1.05f, paint)
                }
                else -> {
                    paint.color = TRACK; paint.maskFilter = null
                    canvas.drawCircle(cx, cy, r * 0.8f, paint)
                }
            }
        }
    }
}
