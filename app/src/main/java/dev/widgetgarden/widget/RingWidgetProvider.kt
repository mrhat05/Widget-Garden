package dev.widgetgarden.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.widget.RemoteViews
import dev.widgetgarden.MainActivity
import dev.widgetgarden.ui.Tab
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.render.RingRenderer
import dev.widgetgarden.render.ringColors
import dev.widgetgarden.time.DayProgress
import dev.widgetgarden.time.Progress
import java.time.ZonedDateTime

/**
 * Day Progress Ring widget.
 *
 * What moves without any code running:
 *  - the minute dot and seconds comet (an AnalogClock with custom hands on the orbit track)
 *  - the countdown (a Chronometer counting down to the end of your day)
 * What we redraw every ~5 minutes: the gradient rings bitmap and percentages.
 */
class RingWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        render(context, manager, intArrayOf(id))
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                updateAll(context)
                PlantWidgetProvider.refreshIfNewDay(context)
                FocusWidgetProvider.tick(context)
                OneThingWidgetProvider.refreshIfNewDay(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(tickIntent(context))
    }

    companion object {
        const val ACTION_TICK = "dev.widgetgarden.RING_TICK"
        private const val RING_PX = 440
        private const val TICK_MS = 5 * 60_000L

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RingWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val store = GardenStore(context)
            val snap = store.snapshot()
            val progress = Progress.compute(ZonedDateTime.now(), store.dayStartMinutes, store.dayEndMinutes)
            val colors = ringColors(context, store.ringTheme, snap.flowerColor)

            val bitmap = Bitmap.createBitmap(RING_PX, RING_PX, Bitmap.Config.ARGB_8888)
            RingRenderer.draw(Canvas(bitmap), RING_PX.toFloat(), progress.fractions, colors, glowColor = colors[0][1])

            val views = RemoteViews(
                mapOf(
                    SizeF(100f, 100f) to build(context, R.layout.widget_ring_small, bitmap, progress, colors, legend = false),
                    SizeF(230f, 100f) to build(context, R.layout.widget_ring_wide, bitmap, progress, colors, legend = true),
                    SizeF(170f, 220f) to build(context, R.layout.widget_ring_large, bitmap, progress, colors, legend = true),
                )
            )
            ids.forEach { manager.updateAppWidget(it, views) }
            scheduleNext(context, progress)
        }

        private fun build(
            context: Context,
            layout: Int,
            bitmap: Bitmap,
            p: DayProgress,
            colors: Array<IntArray>,
            legend: Boolean,
        ): RemoteViews = RemoteViews(context.packageName, layout).apply {
            setImageViewBitmap(R.id.ring_image, bitmap)
            setTextViewText(R.id.center_percent, "${p.dayPercent}%")

            val base = SystemClock.elapsedRealtime() + (p.countdownTarget - System.currentTimeMillis())
            setChronometer(R.id.countdown, base, null, true)
            setChronometerCountDown(R.id.countdown, true)
            setTextViewText(R.id.countdown_label, if (p.inWindow) "left today" else "until your day starts")

            if (legend) {
                val labels = listOf("Today", "Week", p.monthLabel, p.yearLabel)
                val values = p.fractions
                for (i in 0 until 4) {
                    setTextViewText(LABEL_IDS[i], labels[i])
                    setTextViewText(VALUE_IDS[i], "${(values[i] * 100).toInt()}%")
                    setInt(DOT_IDS[i], "setColorFilter", colors[i][1])
                }
            }
            setOnClickPendingIntent(R.id.widget_root, openApp(context))
        }

        private val LABEL_IDS = intArrayOf(R.id.legend_label_0, R.id.legend_label_1, R.id.legend_label_2, R.id.legend_label_3)
        private val VALUE_IDS = intArrayOf(R.id.legend_value_0, R.id.legend_value_1, R.id.legend_value_2, R.id.legend_value_3)
        private val DOT_IDS = intArrayOf(R.id.legend_dot_0, R.id.legend_dot_1, R.id.legend_dot_2, R.id.legend_dot_3)

        /** Non-waking, inexact alarm: refreshes only while the phone is awake, so it costs ~nothing. */
        private fun scheduleNext(context: Context, p: DayProgress) {
            val now = System.currentTimeMillis()
            var next = now + TICK_MS
            if (p.countdownTarget in (now + 1)..next) next = p.countdownTarget + 1_000
            context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, next, tickIntent(context))
        }

        private fun tickIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, RingWidgetProvider::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Opens the app on [tab]; each tab gets its own request code so their extras don't overwrite each other. */
        fun openApp(context: Context, tab: Tab = Tab.Today): PendingIntent = PendingIntent.getActivity(
            context, 20 + tab.ordinal,
            MainActivity.intent(context, tab),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
