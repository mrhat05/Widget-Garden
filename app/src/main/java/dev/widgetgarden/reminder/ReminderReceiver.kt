package dev.widgetgarden.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.widgetgarden.focus.Focus
import dev.widgetgarden.insights.Insights
import dev.widgetgarden.onething.OneThing
import dev.widgetgarden.widget.PlantWidgetProvider
import dev.widgetgarden.widget.WidgetUpdater

/** Fires the daily reminder and keeps it scheduled across reboots, updates and clock changes. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminder.ACTION_FIRE -> {
                Reminder.showIfNeeded(context)
                Reminder.schedule(context)
                Insights.notifyWeeklyIfDue(context) // Sundays only
            }
            Reminder.ACTION_TEST -> Reminder.show(context)
            else -> { // boot, app update, time / timezone change
                Reminder.schedule(context)
                OneThing.schedule(context)
                Focus.resume(context)
                PlantWidgetProvider.refreshScreen(context) // restarts the screen-time tick
                WidgetUpdater.updateAll(context)
            }
        }
    }
}
