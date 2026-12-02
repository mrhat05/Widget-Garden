package dev.widgetgarden.focus

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.widgetgarden.MainActivity
import dev.widgetgarden.ui.Tab
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.reminder.Reminder
import java.time.LocalDate

/**
 * Focus Bloom: a 25-minute focus timer. Each finished session grows one petal on
 * today's bloom (4 = full bloom) and +2 growth for the plant. Giving up after the
 * first minute drops a petal.
 *
 * The countdown itself is drawn by the system (widget Chronometer + notification
 * chronometer), so no code runs while you focus. One alarm marks the end.
 */
object Focus {
    const val ACTION_START = "dev.widgetgarden.FOCUS_START"
    const val ACTION_GIVE_UP = "dev.widgetgarden.FOCUS_GIVE_UP"
    const val ACTION_DONE = "dev.widgetgarden.FOCUS_DONE"

    private const val CHANNEL_RUNNING = "focus_running"
    private const val CHANNEL_DONE = "focus_done"
    private const val RUNNING_ID = 50
    private const val DONE_ID = 51
    /** Leaving within this grace period (e.g. a mis-tap) doesn't cost a petal. */
    private const val GRACE_MS = 60_000L

    fun isRunning(store: GardenStore) = store.focusEndAt > 0

    fun start(context: Context) {
        val store = GardenStore(context)
        if (isRunning(store)) return
        val now = System.currentTimeMillis()
        val end = now + store.focusMinutes * 60_000L
        store.focusStartedAt = now
        store.focusEndAt = end
        scheduleEnd(context, end)
        NotificationManagerCompat.from(context).cancel(DONE_ID)
        showRunning(context, store, end)
    }

    /** Stops the running session. Returns true if a petal fell. */
    fun giveUp(context: Context): Boolean {
        val store = GardenStore(context)
        if (!isRunning(store)) return false
        val elapsed = System.currentTimeMillis() - store.focusStartedAt
        clear(context, store)
        val today = LocalDate.now()
        val sessions = store.focusSessions(today)
        val fell = elapsed > GRACE_MS && sessions > 0
        if (fell) store.setFocusSessions(today, sessions - 1)
        return fell
    }

    /** Completes the session if its time is up. Safe to call from anywhere; returns true if it just finished. */
    fun finishIfDue(context: Context): Boolean {
        val store = GardenStore(context)
        val end = store.focusEndAt
        if (end == 0L || System.currentTimeMillis() < end - 1_000) return false
        clear(context, store)
        val today = LocalDate.now()
        val n = store.focusSessions(today) + 1
        store.setFocusSessions(today, n)
        Reminder.cancel(context) // a focus session counts as today's check-in
        showDone(context, store, n)
        return true
    }

    /** After a reboot or update: finish an overdue session, or re-arm the end alarm. */
    fun resume(context: Context) {
        if (finishIfDue(context)) return
        val store = GardenStore(context)
        if (isRunning(store)) {
            scheduleEnd(context, store.focusEndAt)
            showRunning(context, store, store.focusEndAt)
        }
    }

    fun canRingOnTime(context: Context) = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun exactAlarmSettings(context: Context) =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))

    private fun clear(context: Context, store: GardenStore) {
        store.focusEndAt = 0
        store.focusStartedAt = 0
        context.getSystemService(AlarmManager::class.java).cancel(broadcast(context, ACTION_DONE, 0))
        NotificationManagerCompat.from(context).cancel(RUNNING_ID)
    }

    private fun scheduleEnd(context: Context, at: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = broadcast(context, ACTION_DONE, 0)
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            // Without "Alarms & reminders" access the system may deliver this a little late.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    // ---------------------------------------------------------------- notifications

    private fun showRunning(context: Context, store: GardenStore, end: Long) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val petal = store.focusSessions(LocalDate.now()) + 1
        val n = NotificationCompat.Builder(context, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_stat_plant)
            .setContentTitle("🎯 Focusing · petal $petal growing")
            .setContentText("Stay with it. Leaving early drops a petal.")
            .setWhen(end)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setColor(BLOOM_COLOR)
            .setContentIntent(openApp(context))
            .addAction(0, "Give up", broadcast(context, ACTION_GIVE_UP, 1))
            .build()
        NotificationManagerCompat.from(context).notify(RUNNING_ID, n)
    }

    private fun showDone(context: Context, store: GardenStore, sessions: Int) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val goal = GardenStore.FOCUS_GOAL
        val (title, text) = when {
            sessions == goal -> "🌸 Full bloom!" to "$goal focus sessions today. That's a seriously good day."
            sessions > goal -> "🌸 Bonus petal · $sessions today" to "Beyond full bloom. Take a real break, you earned it."
            else -> "🌸 Petal grown · $sessions/$goal" to "${store.focusMinutes} minutes of real focus. Take 5, then grow the next one."
        }
        val n = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_plant)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(BLOOM_COLOR)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .addAction(0, "🎯 Start another", broadcast(context, ACTION_START, 2))
            .build()
        NotificationManagerCompat.from(context).notify(DONE_ID, n)
    }

    private fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_RUNNING) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_RUNNING, "Focus timer", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "The countdown while a focus session runs"
                }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_DONE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_DONE, "Focus finished", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Tells you when a focus session is done"
                }
            )
        }
    }

    private fun canNotify(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 5,
        MainActivity.intent(context, Tab.Focus),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun broadcast(context: Context, action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
        context, 500 + requestCode,
        Intent(context, FocusReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    const val BLOOM_COLOR = 0xFFFF4F8B.toInt()
}
