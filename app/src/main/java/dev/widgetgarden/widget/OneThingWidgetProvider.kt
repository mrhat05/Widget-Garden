package dev.widgetgarden.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.widget.RemoteViews
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.onething.OneThing
import java.time.LocalDate

/** Today's One Thing (3x1): the task that matters, with a big tick to finish it. */
class OneThingWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids, celebrate = false)
    }

    companion object {
        fun updateAll(context: Context, celebrate: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, OneThingWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, celebrate)
        }

        /** Clears yesterday's task off the widget at midnight. */
        fun refreshIfNewDay(context: Context) {
            if (GardenStore(context).oneThingRenderedDate != LocalDate.now().toString()) updateAll(context)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, celebrate: Boolean) {
            val store = GardenStore(context)
            val today = LocalDate.now()
            val text = store.oneThing(today)
            val done = store.oneThingDone(today)
            val views = RemoteViews(context.packageName, R.layout.widget_one_thing)

            if (text == null) {
                views.setTextViewText(R.id.one_check, "+")
                views.setInt(R.id.one_check, "setBackgroundResource", R.drawable.one_check_off)
                views.setTextColor(R.id.one_check, context.getColor(R.color.widget_text2))
                views.setTextViewText(R.id.one_label, "TODAY'S ONE THING")
                views.setTextViewText(R.id.one_text, "What matters most today?")
                views.setTextColor(R.id.one_text, context.getColor(R.color.widget_text2))
                views.setOnClickPendingIntent(R.id.one_check, OneThing.editActivity(context))
            } else {
                views.setTextViewText(R.id.one_check, if (done) "✓" else "")
                views.setInt(R.id.one_check, "setBackgroundResource", if (done) R.drawable.one_check_on else R.drawable.one_check_off)
                views.setTextColor(R.id.one_check, context.getColor(R.color.chip_on_text))
                views.setTextViewText(R.id.one_label, when {
                    celebrate -> "DONE! +${GardenStore.ONE_THING_POINTS} GROWTH 🌱"
                    done -> "DONE TODAY ✨"
                    else -> "TODAY'S ONE THING · +${GardenStore.ONE_THING_POINTS}"
                })
                val shown = if (done) SpannableString(text).apply {
                    setSpan(StrikethroughSpan(), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else text
                views.setTextViewText(R.id.one_text, shown)
                views.setTextColor(R.id.one_text, context.getColor(if (done) R.color.widget_text2 else R.color.widget_text))
                views.setOnClickPendingIntent(R.id.one_check, OneThing.toggleBroadcast(context))
            }
            views.setOnClickPendingIntent(R.id.one_body, OneThing.editActivity(context))

            ids.forEach { manager.updateAppWidget(it, views) }
            store.oneThingRenderedDate = today.toString()
        }
    }
}
