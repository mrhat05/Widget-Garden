package dev.widgetgarden.onething

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import dev.widgetgarden.widget.OneThingWidgetProvider
import dev.widgetgarden.widget.PlantWidgetProvider
import dev.widgetgarden.widget.WidgetUpdater

class OneThingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            OneThing.ACTION_PROMPT -> {
                OneThing.promptIfNeeded(context)
                OneThing.schedule(context)
            }
            OneThing.ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(OneThing.KEY_TEXT)?.toString()
                if (!text.isNullOrBlank()) {
                    OneThing.set(context, text)
                    OneThingWidgetProvider.updateAll(context)
                }
            }
            OneThing.ACTION_TOGGLE -> {
                if (OneThing.toggle(context)) {
                    OneThingWidgetProvider.updateAll(context, celebrate = true)
                    PlantWidgetProvider.celebrate(context, goAsync()) { OneThingWidgetProvider.updateAll(context) }
                } else {
                    WidgetUpdater.updateAll(context)
                }
            }
        }
    }
}
