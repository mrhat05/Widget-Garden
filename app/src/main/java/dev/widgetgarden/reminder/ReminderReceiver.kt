package dev.widgetgarden.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.widgetgarden.widget.PlantWidgetProvider

/** Fires the daily reminder and keeps it scheduled across reboots, updates and clock changes. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminder.ACTION_FIRE -> {
                Reminder.showIfNeeded(context)
                Reminder.schedule(context)
            }
            Reminder.ACTION_TEST -> Reminder.show(context)
            else -> { // boot, app update, time / timezone change
                Reminder.schedule(context)
                PlantWidgetProvider.refreshScreen(context) // restarts the screen-time tick
            }
        }
    }
}
