package dev.widgetgarden.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.widgetgarden.MainActivity
import dev.widgetgarden.ui.Tab
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenSnapshot
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.data.MOODS
import dev.widgetgarden.render.PlantLook
import dev.widgetgarden.render.PlantRenderer
import dev.widgetgarden.screen.LimitCheck
import dev.widgetgarden.screen.ScreenUsage
import dev.widgetgarden.widget.PlantWidgetProvider
import java.time.ZonedDateTime

/**
 * Evening "water your plant" reminder.
 *
 * Uses an inexact, window-based alarm (no exact-alarm permission needed). When it
 * fires it only posts if you haven't checked in today, then schedules tomorrow.
 */
object Reminder {
    private const val CHANNEL = "plant_reminders"
    private const val NOTIFICATION_ID = 42
    private const val SCREEN_NOTIFICATION_ID = 43
    private const val WINDOW_MS = 10 * 60_000L
    const val ACTION_FIRE = "dev.widgetgarden.REMINDER_FIRE"
    const val ACTION_TEST = "dev.widgetgarden.REMINDER_TEST"

    /** Schedules (or cancels) the next reminder from the saved settings. Safe to call often. */
    fun schedule(context: Context) {
        val store = GardenStore(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = firePending(context)
        alarms.cancel(pending)
        if (!store.reminderEnabled) {
            cancel(context)
            return
        }
        val now = ZonedDateTime.now()
        var at = now.toLocalDate().atStartOfDay(now.zone).plusMinutes(store.reminderMinutes.toLong())
        if (!at.isAfter(now)) at = at.plusDays(1)
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), WINDOW_MS, pending)
    }

    /** Posts the reminder only if today has no mood and no habits logged yet. */
    fun showIfNeeded(context: Context) {
        val snap = GardenStore(context).snapshot()
        if (snap.todayMood == 0 && snap.todayHabits == 0) show(context, snap)
    }

    fun show(context: Context, snap: GardenSnapshot = GardenStore(context).snapshot()) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(context)

        val (title, text) = when {
            snap.streak > 0 -> "Don't let your 🔥${snap.streak}-day streak wilt" to
                "Your ${snap.stageName.lowercase()} is thirsty. Check in before midnight to keep it going."
            snap.health == 2 -> "Your plant is wilting 🥀" to "It's been a while. One quick check-in brings it back."
            snap.health == 1 -> "Your plant is thirsty 💧" to "How was your day? A quick check-in waters it."
            else -> "Time to water your plant 💧" to "How was your day? Tap a mood to log it."
        }

        val open = PendingIntent.getActivity(
            context, 10,
            MainActivity.intent(context, Tab.Today),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_plant)
            .setLargeIcon(thirstyPlant(snap))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFF4CAF50.toInt())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(timeUntilMidnight())

        // One-tap check-ins straight from the notification.
        listOf(5, 4, 2).forEach { value ->
            val mood = MOODS.first { it.value == value }
            val log = PendingIntent.getBroadcast(
                context, 300 + value,
                Intent(context, PlantWidgetProvider::class.java)
                    .setAction(PlantWidgetProvider.ACTION_MOOD)
                    .putExtra(PlantWidgetProvider.EXTRA_VALUE, value),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, "${mood.emoji} ${mood.label}", log)
        }

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    /** Sent once per limit per day, the moment an app (or all apps together) passes its limit. */
    fun showScreenAlert(context: Context, screen: ScreenUsage, broken: LimitCheck) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(context)
        val snap = GardenStore(context).snapshot()
        val (title, text) = if (broken.pkg != null) {
            "${broken.label} is over its limit 🥀" to
                "${broken.minutes} of your ${broken.limit} min for ${broken.label} today. Close it and I'll perk back up 🌱"
        } else {
            val top = screen.apps.filter { it.minutes > 0 }.take(2).joinToString(" & ") { "${it.label} ${it.minutes}m" }
            "I'm wilting 📱 ${broken.minutes}/${broken.limit} min" to
                "You've spent ${broken.minutes} min today ($top). Put the phone down and I'll perk back up 🌱"
        }
        val open = PendingIntent.getActivity(
            context, 1,
            MainActivity.intent(context, Tab.Screen),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_plant)
            .setLargeIcon(plantBitmap(snap, health = 2))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFFE07A4F.toInt())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(SCREEN_NOTIFICATION_ID, notification)
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Plant reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "An evening nudge when you haven't checked in yet"
            }
        )
    }

    private fun thirstyPlant(snap: GardenSnapshot): Bitmap = plantBitmap(snap, health = maxOf(snap.health, 1))

    private fun plantBitmap(snap: GardenSnapshot, health: Int): Bitmap {
        val look = PlantLook(
            stage = snap.stage, health = health, mood = 0, flowerColor = snap.flowerColor,
        )
        return Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also {
            PlantRenderer.draw(Canvas(it), 256f, look)
        }
    }

    private fun timeUntilMidnight(): Long {
        val now = ZonedDateTime.now()
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        return midnight.toInstant().toEpochMilli() - now.toInstant().toEpochMilli()
    }

    private fun firePending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
