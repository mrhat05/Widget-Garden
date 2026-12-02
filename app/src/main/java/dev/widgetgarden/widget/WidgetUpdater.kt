package dev.widgetgarden.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

object WidgetUpdater {
    fun updateAll(context: Context) {
        RingWidgetProvider.updateAll(context)
        PlantWidgetProvider.updateAll(context)
        LifeWidgetProvider.updateAll(context)
        FocusWidgetProvider.updateAll(context)
        OneThingWidgetProvider.updateAll(context)
    }

    /** Asks the launcher to drop a widget straight onto the home screen. */
    fun requestPin(context: Context, provider: Class<*>): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(ComponentName(context, provider), null, null)
    }
}
