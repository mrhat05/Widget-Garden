package dev.widgetgarden.onething

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.reminder.Reminder
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Today's One Thing: the single most important task of the day. A morning prompt
 * lets you type it straight into the notification; finishing it is worth 3x a habit.
 */
object OneThing {
    const val ACTION_PROMPT = "dev.widgetgarden.ONE_PROMPT"
    const val ACTION_REPLY = "dev.widgetgarden.ONE_REPLY"
    const val ACTION_TOGGLE = "dev.widgetgarden.ONE_TOGGLE"
    const val KEY_TEXT = "one_thing_text"

    private const val CHANNEL = "one_thing"
    private const val NOTIFICATION_ID = 60
    private const val WINDOW_MS = 10 * 60_000L

    /** Sets today's one thing (blank clears it). */
    fun set(context: Context, text: String?) {
        GardenStore(context).setOneThing(LocalDate.now(), text)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** Flips done/not done. Returns true if it is now done. */
    fun toggle(context: Context): Boolean {
        val store = GardenStore(context)
        val today = LocalDate.now()
        if (store.oneThing(today) == null) return false
        val done = !store.oneThingDone(today)
        store.setOneThingDone(today, done)
        if (done) Reminder.cancel(context)
        return done
    }

    fun schedule(context: Context) {
        val store = GardenStore(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = promptPending(context)
        alarms.cancel(pending)
        if (!store.oneThingPromptEnabled) return
        val now = ZonedDateTime.now()
        var at = now.toLocalDate().atStartOfDay(now.zone).plusMinutes(store.oneThingPromptMinutes.toLong())
        if (!at.isAfter(now)) at = at.plusDays(1)
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), WINDOW_MS, pending)
    }

    /** Morning prompt, only if today's one thing isn't set yet. */
    fun promptIfNeeded(context: Context) {
        if (GardenStore(context).oneThing(LocalDate.now()) == null) prompt(context)
    }

    fun prompt(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Today's One Thing", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A morning prompt to pick the one task that matters today"
                }
            )
        }

        val reply = PendingIntent.getBroadcast(
            context, 600,
            Intent(context, OneThingReceiver::class.java).setAction(ACTION_REPLY),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT, // RemoteInput needs a mutable intent
        )
        val input = RemoteInput.Builder(KEY_TEXT).setLabel("The one thing that matters today…").build()
        val action = NotificationCompat.Action.Builder(0, "✍️ Write it", reply)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            .build()

        val text = "If you only got one thing done today, what should it be? Finishing it is worth +${GardenStore.ONE_THING_POINTS} growth."
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_plant)
            .setContentTitle("☀️ What's your one thing today?")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFFFFB84D.toInt())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(editActivity(context, 601))
            .addAction(action)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
    }

    fun editActivity(context: Context, requestCode: Int = 602): PendingIntent = PendingIntent.getActivity(
        context, requestCode,
        Intent(context, OneThingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun toggleBroadcast(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 603,
        Intent(context, OneThingReceiver::class.java).setAction(ACTION_TOGGLE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun promptPending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 604,
        Intent(context, OneThingReceiver::class.java).setAction(ACTION_PROMPT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
