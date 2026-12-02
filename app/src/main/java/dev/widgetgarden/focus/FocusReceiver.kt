package dev.widgetgarden.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.widgetgarden.widget.FocusWidgetProvider
import dev.widgetgarden.widget.PlantWidgetProvider
import dev.widgetgarden.widget.WidgetUpdater

/** Start / give up from the widget or notification, and the end-of-session alarm. */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Focus.ACTION_START -> {
                Focus.start(context)
                FocusWidgetProvider.updateAll(context)
            }
            Focus.ACTION_GIVE_UP -> {
                Focus.giveUp(context)
                WidgetUpdater.updateAll(context)
            }
            Focus.ACTION_DONE -> {
                if (Focus.finishIfDue(context)) {
                    FocusWidgetProvider.updateAll(context, celebrate = true)
                    // The plant grew: let it party, then settle back to idle.
                    PlantWidgetProvider.celebrate(context, goAsync()) { FocusWidgetProvider.updateAll(context) }
                }
            }
        }
    }
}
