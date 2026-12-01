package dev.widgetgarden.render

import android.content.Context
import android.graphics.Color
import dev.widgetgarden.data.RingTheme

/** Returns 4 gradient pairs (start, end) for the day, week, month and year rings. */
fun ringColors(context: Context, theme: RingTheme, moodColor: Int): Array<IntArray> = when (theme) {
    RingTheme.Aurora -> arrayOf(
        intArrayOf(0xFF00F5A0.toInt(), 0xFF00D9F5.toInt()),
        intArrayOf(0xFF7F7FD5.toInt(), 0xFF86A8E7.toInt()),
        intArrayOf(0xFFF7797D.toInt(), 0xFFFBD786.toInt()),
        intArrayOf(0xFFC471F5.toInt(), 0xFFFA71CD.toInt()),
    )
    RingTheme.Sunset -> arrayOf(
        intArrayOf(0xFFFF512F.toInt(), 0xFFF09819.toInt()),
        intArrayOf(0xFFFF5F6D.toInt(), 0xFFFFC371.toInt()),
        intArrayOf(0xFFEE0979.toInt(), 0xFFFF6A00.toInt()),
        intArrayOf(0xFFDA4453.toInt(), 0xFFB06AB3.toInt()),
    )
    RingTheme.Wallpaper -> {
        fun c(id: Int) = context.getColor(id)
        arrayOf(
            intArrayOf(c(android.R.color.system_accent1_200), c(android.R.color.system_accent1_500)),
            intArrayOf(c(android.R.color.system_accent2_200), c(android.R.color.system_accent2_500)),
            intArrayOf(c(android.R.color.system_accent3_200), c(android.R.color.system_accent3_500)),
            intArrayOf(c(android.R.color.system_accent1_100), c(android.R.color.system_accent3_300)),
        )
    }
    RingTheme.Mood -> {
        val hsv = FloatArray(3).also { Color.colorToHSV(moodColor, it) }
        fun shift(deg: Float, sat: Float = hsv[1], v: Float = hsv[2]) =
            Color.HSVToColor(floatArrayOf((hsv[0] + deg + 360f) % 360f, sat.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))
        arrayOf(
            intArrayOf(shift(-20f), shift(20f)),
            intArrayOf(shift(30f, hsv[1] * 0.8f), shift(60f)),
            intArrayOf(shift(-50f, hsv[1] * 0.8f), shift(-25f)),
            intArrayOf(shift(90f, hsv[1] * 0.7f), shift(130f)),
        )
    }
}

fun lerpColor(a: Int, b: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    return Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * f).toInt(),
        (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt(),
    )
}

fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
