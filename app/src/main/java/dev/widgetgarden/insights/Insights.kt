package dev.widgetgarden.insights

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.widgetgarden.MainActivity
import dev.widgetgarden.ui.Tab
import dev.widgetgarden.R
import dev.widgetgarden.data.DayRecord
import dev.widgetgarden.data.GardenStore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

/** "On days you X, your mood averages A vs B." */
data class Insight(
    val label: String,
    val withAvg: Float,
    val withoutAvg: Float,
    val withDays: Int,
    val withoutDays: Int,
) {
    val delta get() = withAvg - withoutAvg
    val positive get() = delta > 0

    val headline: String
        get() = if (positive) "You feel better on $label days" else "$label days pull your mood down"

    val detail: String
        get() = "%.1f vs %.1f average mood (%s%.1f)".format(withAvg, withoutAvg, if (positive) "+" else "−", abs(delta))
}

data class InsightReport(
    val moodDays: Int,
    val insights: List<Insight>,
    val thisWeekAvg: Float?,
    val lastWeekAvg: Float?,
    val bestWeekday: DayOfWeek?,
    val bestWeekdayAvg: Float,
) {
    val unlocked get() = moodDays >= Insights.MIN_MOOD_DAYS

    val weekTrend: String?
        get() {
            val now = thisWeekAvg ?: return null
            val before = lastWeekAvg ?: return "This week: %.1f average mood".format(now)
            val d = now - before
            val arrow = when { d > 0.15f -> "↑"; d < -0.15f -> "↓"; else -> "→" }
            return "This week %.1f vs last week %.1f  %s".format(now, before, arrow)
        }
}

/**
 * Compares your mood on days you did something against days you didn't: each habit,
 * a focus session, finishing your one thing, and going over your screen-time limit.
 * Everything is computed on the phone from what you've logged.
 */
object Insights {
    const val MIN_MOOD_DAYS = 7
    private const val MIN_GROUP = 2
    private const val MIN_DELTA = 0.3f
    private const val LOOKBACK_DAYS = 120L
    private const val CHANNEL = "insights"
    private const val NOTIFICATION_ID = 70

    private class Factor(val label: String, val test: (DayRecord) -> Boolean?)

    fun compute(store: GardenStore, today: LocalDate = LocalDate.now()): InsightReport {
        val from = today.minusDays(LOOKBACK_DAYS)
        val days = store.days().values.filter { it.mood != 0 && !it.date.isAfter(today) && !it.date.isBefore(from) }
        val limit = store.screenLimit

        val factors = buildList {
            store.habitNames().forEachIndexed { i, name -> add(Factor(name) { it.habits and (1 shl i) != 0 }) }
            add(Factor("🎯 Focus") { it.focus > 0 })
            add(Factor("☀️ One-Thing-done") { it.oneThingDone })
            // Only days where we actually measured screen time count for this one.
            add(Factor("📱 Over-the-limit") { d -> d.screenMinutes?.let { it > limit } })
        }

        val insights = factors.mapNotNull { f ->
            val yes = ArrayList<Int>(); val no = ArrayList<Int>()
            for (d in days) when (f.test(d)) { true -> yes += d.mood; false -> no += d.mood; null -> {} }
            if (yes.size < MIN_GROUP || no.size < MIN_GROUP) return@mapNotNull null
            val i = Insight(f.label, yes.average().toFloat(), no.average().toFloat(), yes.size, no.size)
            if (abs(i.delta) >= MIN_DELTA) i else null
        }.sortedByDescending { abs(it.delta) }

        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val thisWeek = days.filter { !it.date.isBefore(monday) }.map { it.mood }
        val lastWeek = days.filter { it.date.isBefore(monday) && !it.date.isBefore(monday.minusWeeks(1)) }.map { it.mood }

        val byWeekday = days.groupBy { it.date.dayOfWeek }.filterValues { it.size >= 2 }
            .mapValues { (_, v) -> v.map { it.mood }.average().toFloat() }
        val best = byWeekday.maxByOrNull { it.value }

        return InsightReport(
            moodDays = days.size,
            insights = insights,
            thisWeekAvg = thisWeek.takeIf { it.isNotEmpty() }?.average()?.toFloat(),
            lastWeekAvg = lastWeek.takeIf { it.isNotEmpty() }?.average()?.toFloat(),
            bestWeekday = if (byWeekday.size >= 3) best?.key else null,
            bestWeekdayAvg = best?.value ?: 0f,
        )
    }

    fun weekdayName(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL, Locale.getDefault()) + "s"

    /** Once a week (Sunday evening, piggybacking on the watering reminder alarm). */
    fun notifyWeeklyIfDue(context: Context, today: LocalDate = LocalDate.now()) {
        if (today.dayOfWeek != DayOfWeek.SUNDAY) return
        val store = GardenStore(context)
        val week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
        if (store.insightSentWeek == week) return
        val report = compute(store, today)
        if (!report.unlocked) return
        if (show(context, report)) store.insightSentWeek = week
    }

    fun show(context: Context, report: InsightReport): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Weekly mood insights", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A Sunday summary of what makes you feel good"
                }
            )
        }
        val top = report.insights.firstOrNull()
        val lines = listOfNotNull(
            report.weekTrend,
            top?.let { "${it.headline}: ${it.detail}" },
            report.bestWeekday?.let { "Your best days are ${weekdayName(it)} (%.1f)".format(report.bestWeekdayAvg) },
        )
        if (lines.isEmpty()) return false
        val open = PendingIntent.getActivity(
            context, 7,
            MainActivity.intent(context, Tab.Insights),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_plant)
            .setContentTitle("🔍 Your week in moods")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } })
            .setColor(0xFF8B7CF8.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        return true
    }
}
