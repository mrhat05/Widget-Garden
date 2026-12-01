package dev.widgetgarden.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.RemoteViews
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.render.LifeRenderer
import dev.widgetgarden.render.ringColors
import dev.widgetgarden.time.LifeWeeks

/**
 * Tiny 2x1 "Life Weeks" widget: weeks lived, a 7-segment ring for the current
 * week of your life, and 52 dots for the weeks of your current year of age.
 */
class LifeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> updateAll(context)
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, LifeWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val store = GardenStore(context)
            val views = RemoteViews(context.packageName, R.layout.widget_life)
            views.setOnClickPendingIntent(R.id.widget_root, RingWidgetProvider.openApp(context))

            val birth = store.birthDate
            if (birth == null) {
                views.setTextViewText(R.id.life_number, "🎂")
                views.setTextViewText(R.id.life_unit, "")
                views.setTextViewText(R.id.life_caption, "Tap to set your birthday")
                views.setViewVisibility(R.id.life_ring, View.GONE)
                views.setViewVisibility(R.id.life_strip, View.GONE)
            } else {
                val life = LifeWeeks.of(birth)
                val (c0, c1) = ringColors(context, store.ringTheme, store.snapshot().flowerColor)[0].let { it[0] to it[1] }

                val ring = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
                LifeRenderer.weekRing(Canvas(ring), 160f, life.weekProgress, c0, c1)
                val strip = Bitmap.createBitmap(520, 80, Bitmap.Config.ARGB_8888)
                LifeRenderer.yearStrip(Canvas(strip), 520f, 80f, life.weeksIntoAge, c0, c1)

                views.setViewVisibility(R.id.life_ring, View.VISIBLE)
                views.setViewVisibility(R.id.life_strip, View.VISIBLE)
                views.setImageViewBitmap(R.id.life_ring, ring)
                views.setImageViewBitmap(R.id.life_strip, strip)
                views.setTextViewText(R.id.life_number, "%,d".format(life.weeks))
                views.setTextViewText(R.id.life_unit, " weeks lived")
                views.setTextViewText(R.id.life_caption, "Age ${life.age} · wk ${life.weeksIntoAge + 1}/52")
            }
            ids.forEach { manager.updateAppWidget(it, views) }
        }
    }
}
