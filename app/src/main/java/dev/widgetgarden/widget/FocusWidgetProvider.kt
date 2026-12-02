package dev.widgetgarden.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.focus.Focus
import dev.widgetgarden.render.BloomRenderer
import dev.widgetgarden.ui.Tab
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos

/**
 * Focus Bloom widget (2x2). Tap the flower to start a session; a live countdown runs
 * under it while the current petal breathes and fills. ✕ gives up.
 */
class FocusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids, celebrate = false)
    }

    companion object {
        private const val PX = 260
        private const val PULSE_FRAMES = 10
        private const val CELEBRATE_FRAMES = 12

        fun updateAll(context: Context, celebrate: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, FocusWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, celebrate)
        }

        /** From the ring's 5-minute tick: refresh the growing petal, and reset at midnight. */
        fun tick(context: Context) {
            val store = GardenStore(context)
            if (Focus.isRunning(store) || store.focusRenderedDate != LocalDate.now().toString()) updateAll(context)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, celebrate: Boolean) {
            Focus.finishIfDue(context) // in case the end alarm was delayed
            val store = GardenStore(context)
            val today = LocalDate.now()
            val done = store.focusSessions(today)
            val running = Focus.isRunning(store)
            val ink = context.getColor(R.color.widget_text2)
            val goal = GardenStore.FOCUS_GOAL

            val views = RemoteViews(context.packageName, R.layout.widget_focus)
            views.removeAllViews(R.id.bloom_flipper)
            val frames: List<Bitmap>
            val interval: Int
            when {
                celebrate -> {
                    frames = (0 until CELEBRATE_FRAMES).map { k ->
                        bitmap { BloomRenderer.draw(it, PX.toFloat(), done, null, 0f, ink, phase = k / CELEBRATE_FRAMES.toFloat()) }
                    }.let { it + it }
                    interval = 90
                }
                running -> {
                    val len = store.focusEndAt - store.focusStartedAt
                    val progress = ((System.currentTimeMillis() - store.focusStartedAt).toFloat() / len).coerceIn(0f, 1f)
                    frames = (0 until PULSE_FRAMES).map { k ->
                        val pulse = ((1 - cos(2 * PI * k / PULSE_FRAMES)) / 2).toFloat()
                        bitmap { BloomRenderer.draw(it, PX.toFloat(), done, progress, pulse, ink) }
                    }
                    interval = 130
                }
                else -> {
                    frames = listOf(bitmap { BloomRenderer.draw(it, PX.toFloat(), done, null, 0f, ink) })
                    interval = 1000
                }
            }
            frames.forEach { bmp ->
                views.addView(R.id.bloom_flipper, RemoteViews(context.packageName, R.layout.plant_frame).apply {
                    setImageViewBitmap(R.id.frame, bmp)
                })
            }
            views.setInt(R.id.bloom_flipper, "setFlipInterval", interval)
            views.setDisplayedChild(R.id.bloom_flipper, 0)

            if (running) {
                val base = SystemClock.elapsedRealtime() + (store.focusEndAt - System.currentTimeMillis())
                views.setViewVisibility(R.id.focus_timer, View.VISIBLE)
                views.setViewVisibility(R.id.focus_count, View.GONE)
                views.setChronometer(R.id.focus_timer, base, null, true)
                views.setChronometerCountDown(R.id.focus_timer, true)
                views.setTextViewText(R.id.focus_label, "petal ${done + 1} growing…")
                views.setViewVisibility(R.id.focus_stop, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.focus_stop, Focus.broadcast(context, Focus.ACTION_GIVE_UP, 10))
                views.setOnClickPendingIntent(R.id.bloom_area, RingWidgetProvider.openApp(context, Tab.Focus))
            } else {
                views.setViewVisibility(R.id.focus_timer, View.GONE)
                views.setViewVisibility(R.id.focus_count, View.VISIBLE)
                views.setViewVisibility(R.id.focus_stop, View.GONE)
                views.setTextViewText(R.id.focus_count, if (done == 0) "🎯 Focus" else "🌸 $done/$goal")
                views.setTextViewText(R.id.focus_label, when {
                    celebrate -> "Petal grown! +${GardenStore.FOCUS_POINTS} 🌱"
                    done == 0 -> "Tap to focus ${store.focusMinutes} min"
                    done < goal -> "Tap to grow petal ${done + 1}"
                    else -> "Full bloom · tap for more"
                })
                views.setOnClickPendingIntent(R.id.bloom_area, Focus.broadcast(context, Focus.ACTION_START, 11))
            }

            ids.forEach { manager.updateAppWidget(it, views) }
            store.focusRenderedDate = today.toString()
        }

        private inline fun bitmap(draw: (Canvas) -> Unit): Bitmap =
            Bitmap.createBitmap(PX, PX, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }
}
