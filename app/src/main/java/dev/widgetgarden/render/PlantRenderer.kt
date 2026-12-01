package dev.widgetgarden.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class PlantLook(
    /** 0 seed .. 5 flourishing */
    val stage: Int,
    /** 0 healthy, 1 thirsty, 2 wilting */
    val health: Int,
    /** Today's mood 1..5, 0 if not logged. Drives the face. */
    val mood: Int,
    val flowerColor: Int,
    /** -1..1 idle sway */
    val sway: Float = 0f,
    val blink: Boolean = false,
    val celebrating: Boolean = false,
    /** 0..1 loop phase for the celebration bounce and sparkles */
    val phase: Float = 0f,
)

/**
 * Draws the plant procedurally in a 200x200 design space. Every frame of the widget
 * animation and the app's 60fps plant both come from this one function.
 */
object PlantRenderer {
    private val STEM_H = floatArrayOf(0f, 34f, 54f, 72f, 86f, 98f)

    private class Leaf(val t: Float, val side: Int, val scale: Float)

    private val LEAVES = arrayOf(
        emptyArray(),
        arrayOf(Leaf(1f, -1, 0.7f), Leaf(1f, 1, 0.7f)),
        arrayOf(Leaf(.45f, -1, .8f), Leaf(.6f, 1, .85f), Leaf(1f, -1, .7f), Leaf(1f, 1, .7f)),
        arrayOf(Leaf(.3f, -1, .9f), Leaf(.45f, 1, 1f), Leaf(.6f, -1, .95f), Leaf(.75f, 1, .85f), Leaf(.92f, -1, .6f), Leaf(.92f, 1, .6f)),
        arrayOf(Leaf(.22f, 1, .9f), Leaf(.35f, -1, 1f), Leaf(.5f, 1, 1f), Leaf(.64f, -1, .95f), Leaf(.78f, 1, .8f)),
        arrayOf(Leaf(.18f, -1, .95f), Leaf(.28f, 1, 1f), Leaf(.4f, -1, 1.05f), Leaf(.52f, 1, 1f), Leaf(.64f, -1, .95f), Leaf(.76f, 1, .85f), Leaf(.86f, -1, .7f)),
    )

    private const val FACE = 0xFF4A2A1A.toInt()
    private const val TAU = (2 * PI).toFloat()

    fun draw(canvas: Canvas, size: Float, look: PlantLook, autoFit: Boolean = true) {
        val u = size / 200f
        canvas.save()
        canvas.scale(u, u)
        if (autoFit) {
            // Young plants only use the bottom of the 200x200 space: zoom in so they fill the frame.
            val top = if (look.stage == 0) 104f else 131f - STEM_H[look.stage] - 24f
            val bottom = 196f
            val zoom = (200f / (bottom - top + 16f)).coerceIn(1f, 1.6f)
            canvas.translate(100f, 100f)
            canvas.scale(zoom, zoom)
            canvas.translate(-100f, -(top + bottom) / 2f)
        }

        val bounce = if (look.celebrating) abs(sin(look.phase * TAU * 2)) * 8f else 0f
        val shadowW = 42f - bounce * 1.6f
        canvas.drawOval(RectF(100f - shadowW, 184f, 100f + shadowW, 194f), fill(0x2A000000))

        canvas.save()
        canvas.translate(0f, -bounce)
        drawPot(canvas)
        if (look.stage == 0) drawSeed(canvas, look) else drawPlant(canvas, look)
        drawFace(canvas, look)
        canvas.restore()

        if (look.celebrating) drawSparkles(canvas, look)
        canvas.restore()
    }

    // ---------------------------------------------------------------- pot

    private fun drawPot(c: Canvas) {
        val body = Path().apply {
            moveTo(61f, 140f); lineTo(139f, 140f); lineTo(131.5f, 181f)
            quadTo(130.5f, 187f, 124.5f, 187f); lineTo(75.5f, 187f)
            quadTo(69.5f, 187f, 68.5f, 181f); close()
        }
        c.drawPath(body, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(61f, 0f, 139f, 0f,
                intArrayOf(0xFFD9774A.toInt(), 0xFFF29E6D.toInt(), 0xFFC4552F.toInt()), floatArrayOf(0f, .32f, 1f), Shader.TileMode.CLAMP)
        })
        c.drawRect(61f, 143f, 139f, 148f, fill(0x26000000))
        c.drawRoundRect(RectF(54f, 127f, 146f, 144f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(54f, 0f, 146f, 0f,
                intArrayOf(0xFFE0845A.toInt(), 0xFFF7B088.toInt(), 0xFFC9603A.toInt()), floatArrayOf(0f, .3f, 1f), Shader.TileMode.CLAMP)
        })
        c.drawOval(RectF(61f, 124f, 139f, 135f), fill(0xFF5D4037.toInt()))
        c.drawOval(RectF(66f, 125.5f, 134f, 131f), fill(0xFF6D4C41.toInt()))
    }

    // ---------------------------------------------------------------- plant

    private fun drawSeed(c: Canvas, look: PlantLook) {
        c.save(); c.rotate(-18f, 100f, 129f)
        c.drawOval(RectF(93f, 125f, 107f, 133f), fill(0xFF8D6E63.toInt()))
        c.restore()
        val tipX = 106f + look.sway * 2.5f
        val sprout = Path().apply { moveTo(100f, 127f); quadTo(99f + look.sway, 114f, tipX, 112f) }
        c.drawPath(sprout, stroke(0xFF66BB6A.toInt(), 2.4f))
        drawLeaf(c, tipX, 112f, -30f + look.sway * 8f, 0.45f, 0xFF388E3C.toInt(), 0xFF9CCC65.toInt())
    }

    private fun drawPlant(c: Canvas, look: PlantLook) {
        val s = look.stage
        val h = STEM_H[s]
        val healthT = look.health / 2f
        val droopX = when (look.health) { 1 -> 10f; 2 -> 26f; else -> 0f }
        val droopY = when (look.health) { 1 -> 4f; 2 -> 30f; else -> 0f }
        val swayAmp = 3f + s * 1.4f

        val px = floatArrayOf(100f, 100f, 100f + look.sway * swayAmp * 0.45f + droopX * 0.2f, 100f + look.sway * swayAmp + droopX)
        val py = floatArrayOf(131f, 131f - h * 0.5f, 131f - h * 0.92f + droopY * 0.1f, 131f - h + droopY)

        val stemColor = lerpColor(0xFF4CAF50.toInt(), 0xFFA59A4A.toInt(), healthT)
        val leafDark = lerpColor(0xFF2E7D32.toInt(), 0xFF8B7D3A.toInt(), healthT * 0.8f)
        val leafLight = lerpColor(0xFF9CCC65.toInt(), 0xFFD4C26A.toInt(), healthT * 0.8f)

        val stem = Path().apply { moveTo(px[0], py[0]); cubicTo(px[1], py[1], px[2], py[2], px[3], py[3]) }
        c.drawPath(stem, stroke(stemColor, 3.6f + s * 0.35f))
        c.save(); c.translate(-0.8f, 0f)
        c.drawPath(stem, stroke(withAlpha(lerpColor(stemColor, 0xFFFFFFFF.toInt(), 0.4f), 120), 1f))
        c.restore()

        val miniFlowers = ArrayList<FloatArray>()
        LEAVES[s].forEachIndexed { i, leaf ->
            val (lx, ly) = bez(px, py, leaf.t)
            val (tx, ty) = bezTangent(px, py, leaf.t)
            val base = Math.toDegrees(atan2(ty, tx).toDouble()).toFloat()
            val angle = base + leaf.side * (55f + look.health * 22f) + look.sway * 6f * leaf.side
            drawLeaf(c, lx, ly, angle, leaf.scale, leafDark, leafLight)
            if (s == 5 && (i == 2 || i == 5)) {
                val len = 25f * leaf.scale * 0.95f
                val rad = Math.toRadians(angle.toDouble())
                miniFlowers += floatArrayOf(lx + len * cos(rad).toFloat(), ly + len * sin(rad).toFloat())
            }
        }

        val (tx, ty) = bezTangent(px, py, 1f)
        val tipAngle = Math.toDegrees(atan2(ty, tx).toDouble()).toFloat()
        val petal = lerpColor(look.flowerColor, 0xFFB8A99A.toInt(), healthT * 0.6f)
        val spin = look.sway * 8f + if (look.celebrating) look.phase * 360f else 0f
        when {
            s >= 4 -> drawFlower(c, px[3], py[3], if (s == 5) 1.1f else 0.9f, petal, if (s == 5) 8 else 6, spin)
            s == 3 -> drawBud(c, px[3], py[3], tipAngle + 90f, petal)
        }
        miniFlowers.forEach { drawFlower(c, it[0], it[1], 0.45f, petal, 6, -spin) }
    }

    private fun drawLeaf(c: Canvas, x: Float, y: Float, angle: Float, scale: Float, dark: Int, light: Int) {
        val l = 25f * scale
        val w = 9.5f * scale
        c.save(); c.translate(x, y); c.rotate(angle)
        val path = Path().apply {
            moveTo(0f, 0f)
            cubicTo(l * 0.25f, -w, l * 0.75f, -w * 0.9f, l, 0f)
            cubicTo(l * 0.75f, w * 0.9f, l * 0.25f, w, 0f, 0f)
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, -w, l, w, dark, light, Shader.TileMode.CLAMP)
        })
        c.drawLine(1.5f, 0f, l * 0.82f, 0f, stroke(withAlpha(lerpColor(dark, 0xFFFFFFFF.toInt(), 0.5f), 150), 0.9f))
        c.restore()
    }

    private fun drawFlower(c: Canvas, x: Float, y: Float, scale: Float, color: Int, petals: Int, rotation: Float) {
        c.save(); c.translate(x, y); c.scale(scale, scale); c.rotate(rotation)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(0f, 0f, 16f, lerpColor(color, 0xFFFFFFFF.toInt(), 0.55f), color, Shader.TileMode.CLAMP)
        }
        val oval = RectF(-5f, -16f, 5f, -2f)
        repeat(petals) { i ->
            c.save(); c.rotate(i * 360f / petals); c.drawOval(oval, paint); c.restore()
        }
        c.drawCircle(0f, 0f, 5.2f, fill(0xFFFFD166.toInt()))
        val dot = fill(0xFFE9A23B.toInt())
        c.drawCircle(-1.8f, -1.2f, 0.9f, dot); c.drawCircle(1.6f, 1.4f, 0.9f, dot); c.drawCircle(1.5f, -1.8f, 0.8f, dot)
        c.restore()
    }

    private fun drawBud(c: Canvas, x: Float, y: Float, rotation: Float, color: Int) {
        c.save(); c.translate(x, y); c.rotate(rotation)
        val bud = Path().apply {
            moveTo(0f, 2f); cubicTo(-6.5f, -2f, -4.5f, -12f, 0f, -16f); cubicTo(4.5f, -12f, 6.5f, -2f, 0f, 2f)
        }
        c.drawPath(bud, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, -16f, 0f, 2f, lerpColor(color, 0xFFFFFFFF.toInt(), 0.4f), color, Shader.TileMode.CLAMP)
        })
        drawLeaf(c, 0f, 1f, -120f, 0.3f, 0xFF2E7D32.toInt(), 0xFF7CB342.toInt())
        drawLeaf(c, 0f, 1f, -60f, 0.3f, 0xFF2E7D32.toInt(), 0xFF7CB342.toInt())
        c.restore()
    }

    // ---------------------------------------------------------------- face

    private fun drawFace(c: Canvas, look: PlantLook) {
        val eyeY = 158f
        val eyes = floatArrayOf(87f, 113f)
        var e = when (look.mood) { 1 -> -0.7f; 2 -> -0.3f; 3 -> 0.05f; 4 -> 0.6f; 5 -> 1f; else -> 0.5f }
        if (look.health == 1) e = e * 0.5f - 0.2f
        if (look.health == 2) e = -0.8f

        val line = stroke(FACE, 2.3f)
        when {
            look.celebrating -> eyes.forEach { x ->
                c.drawPath(Path().apply { moveTo(x - 4f, eyeY + 1.5f); quadTo(x, eyeY - 4.5f, x + 4f, eyeY + 1.5f) }, line)
            }
            look.blink -> eyes.forEach { x -> c.drawLine(x - 3.6f, eyeY, x + 3.6f, eyeY, line) }
            look.health == 2 -> eyes.forEach { x ->
                c.drawPath(Path().apply { moveTo(x - 3.8f, eyeY - 0.5f); quadTo(x, eyeY + 3f, x + 3.8f, eyeY - 0.5f) }, line)
            }
            else -> eyes.forEach { x ->
                c.drawCircle(x, eyeY, 3.6f, fill(FACE))
                c.drawCircle(x + 1.2f, eyeY - 1.3f, 1.15f, fill(0xFFFFFFFF.toInt()))
            }
        }

        if (look.celebrating || e > 0.3f) {
            val blush = fill(0x66FF7A8A)
            c.drawCircle(79.5f, 166f, 4.6f, blush); c.drawCircle(120.5f, 166f, 4.6f, blush)
        }

        if (look.celebrating) {
            val mouth = Path().apply { moveTo(93f, 166.5f); quadTo(100f, 181f, 107f, 166.5f); close() }
            c.drawPath(mouth, fill(FACE))
            c.drawCircle(100f, 172.5f, 2.6f, fill(0xFFFF8FA3.toInt()))
        } else {
            c.drawPath(Path().apply { moveTo(93.5f, 168f); quadTo(100f, 168f + e * 7f, 106.5f, 168f) }, line)
        }

        if (look.health >= 1 && !look.celebrating) {
            val drop = Path().apply { moveTo(127f, 143f); quadTo(131.5f, 150.5f, 127f, 153.5f); quadTo(122.5f, 150.5f, 127f, 143f) }
            c.drawPath(drop, fill(0xFF8ECAE6.toInt()))
        }
    }

    // ---------------------------------------------------------------- celebration

    private fun drawSparkles(c: Canvas, look: PlantLook) {
        val spots = arrayOf(
            floatArrayOf(36f, 62f), floatArrayOf(164f, 50f), floatArrayOf(26f, 118f),
            floatArrayOf(174f, 110f), floatArrayOf(68f, 24f), floatArrayOf(136f, 20f),
        )
        val palette = intArrayOf(0xFFFFC94D.toInt(), 0xFFFF7EB6.toInt(), look.flowerColor)
        spots.forEachIndexed { i, (x, y) ->
            val tw = abs(sin((look.phase + i * 0.17f) * TAU))
            val s = 2.5f + 6f * tw
            val star = Path().apply {
                moveTo(x, y - s); quadTo(x, y, x + s, y); quadTo(x, y, x, y + s)
                quadTo(x, y, x - s, y); quadTo(x, y, x, y - s); close()
            }
            c.drawPath(star, fill(withAlpha(palette[i % palette.size], (90 + 165 * tw).toInt())))
        }
        for (j in 0..1) {
            val p = (look.phase + j * 0.5f) % 1f
            val hx = if (j == 0) 58f else 144f
            val hy = 118f - p * 78f
            c.save(); c.translate(hx, hy); c.scale(1.4f, 1.4f)
            val heart = Path().apply {
                moveTo(0f, 3f); cubicTo(-6f, -2f, -3f, -7f, 0f, -3.5f); cubicTo(3f, -7f, 6f, -2f, 0f, 3f); close()
            }
            c.drawPath(heart, fill(withAlpha(0xFFFF5C8A.toInt(), (255 * (1f - p)).toInt())))
            c.restore()
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun bez(x: FloatArray, y: FloatArray, t: Float): Pair<Float, Float> {
        val m = 1 - t
        val a = m * m * m; val b = 3 * m * m * t; val cc = 3 * m * t * t; val d = t * t * t
        return (a * x[0] + b * x[1] + cc * x[2] + d * x[3]) to (a * y[0] + b * y[1] + cc * y[2] + d * y[3])
    }

    private fun bezTangent(x: FloatArray, y: FloatArray, t: Float): Pair<Float, Float> {
        val m = 1 - t
        val a = 3 * m * m; val b = 6 * m * t; val cc = 3 * t * t
        return (a * (x[1] - x[0]) + b * (x[2] - x[1]) + cc * (x[3] - x[2])) to
            (a * (y[1] - y[0]) + b * (y[2] - y[1]) + cc * (y[3] - y[2]))
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = width
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
}
