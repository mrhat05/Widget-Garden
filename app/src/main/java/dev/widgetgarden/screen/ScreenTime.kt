package dev.widgetgarden.screen

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import dev.widgetgarden.data.GardenStore
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** One tracked app's time today, and its own daily limit if it has one. */
data class AppUsage(val pkg: String, val label: String, val millis: Long, val limitMinutes: Int? = null) {
    val minutes get() = (millis / 60_000).toInt()
    val ratio get() = limitMinutes?.let { if (it <= 0) 0f else minutes.toFloat() / it } ?: 0f
    val over get() = limitMinutes != null && minutes > limitMinutes
}

/** A single limit being checked: one app's own limit, or the combined limit (pkg = null). */
data class LimitCheck(val pkg: String?, val label: String, val minutes: Int, val limit: Int) {
    val ratio get() = if (limit <= 0) 0f else minutes.toFloat() / limit
    val over get() = minutes > limit
    val short get() = if (pkg == null) "📱 $minutes/$limit min" else "📱 $label $minutes/$limit"
}

data class ScreenUsage(
    val enabled: Boolean,
    val granted: Boolean,
    /** Combined limit for all tracked apps, or null when only per-app limits apply. */
    val totalLimit: Int?,
    val apps: List<AppUsage>,
) {
    /** Tracking is on and Android lets us read usage. */
    val active get() = enabled && granted
    val minutes get() = (apps.sumOf { it.millis } / 60_000).toInt()

    /** Every limit in force: each app's own limit, plus the combined one. */
    val checks: List<LimitCheck>
        get() = buildList {
            apps.forEach { a -> a.limitMinutes?.let { add(LimitCheck(a.pkg, a.label, a.minutes, it)) } }
            totalLimit?.let { add(LimitCheck(null, "All apps", minutes, it)) }
        }

    /** The limit closest to (or furthest past) breaking: this is what the plant reacts to. */
    val worst: LimitCheck? get() = checks.maxByOrNull { it.ratio }

    val overChecks get() = if (active) checks.filter { it.over } else emptyList()
    val over get() = overChecks.isNotEmpty()
    val ratio get() = worst?.ratio ?: 0f

    /** How the plant should look because of screen time: 0 fine, 1 thirsty (80%+), 2 wilting (any limit broken). */
    val health
        get() = when {
            !active -> 0
            over -> 2
            ratio >= 0.8f -> 1
            else -> 0
        }

    /** True if every limit is kept, false if any broke, null if no limits are set (no bonus either way). */
    val keptLimits: Boolean? get() = if (checks.isEmpty()) null else checks.none { it.over }

    val shortLabel get() = worst?.short ?: "📱 $minutes min"
}

/**
 * Reads how long the chosen "distracting" apps were in the foreground today,
 * straight from Android's usage events (needs the one-time Usage access permission).
 */
object ScreenTime {

    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun accessSettingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Today's usage. Also records today's total and finalizes yesterday for the growth bonus. */
    fun today(context: Context, store: GardenStore = GardenStore(context)): ScreenUsage {
        val enabled = store.screenEnabled
        val granted = hasAccess(context)
        val packages = store.screenApps
        val totalLimit = if (store.screenTotalEnabled) store.screenLimit else null
        if (!enabled || !granted || packages.isEmpty()) {
            return ScreenUsage(enabled, granted, totalLimit, emptyList())
        }

        val limits = store.appLimits
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val today = now.toLocalDate()
        val totals = foreground(context, dayStart(today, zone), now.toInstant().toEpochMilli(), packages)
        val usage = build(context, enabled, granted, totalLimit, packages, limits, totals)
        store.recordScreen(today, usage.minutes, final = false, withinLimits = usage.keptLimits)

        // Lock in yesterday's full day once, so its bonus is based on the whole day.
        val yesterday = today.minusDays(1)
        if (!store.isScreenFinal(yesterday)) {
            val y = foreground(context, dayStart(yesterday, zone), dayStart(today, zone), packages)
            val yUsage = build(context, enabled, granted, totalLimit, packages, limits, y)
            store.recordScreen(yesterday, yUsage.minutes, final = true, withinLimits = yUsage.keptLimits)
        }
        return usage
    }

    private fun build(
        context: Context, enabled: Boolean, granted: Boolean, totalLimit: Int?,
        packages: Set<String>, limits: Map<String, Int>, totals: Map<String, Long>,
    ): ScreenUsage {
        val apps = packages
            .map { AppUsage(it, label(context, it), totals[it] ?: 0L, limits[it]) }
            .sortedWith(compareByDescending<AppUsage> { it.ratio }.thenByDescending { it.millis })
        return ScreenUsage(enabled, granted, totalLimit, apps)
    }

    private fun dayStart(date: LocalDate, zone: ZoneId) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Sums foreground time per package using RESUMED / PAUSED activity events. */
    private fun foreground(context: Context, start: Long, end: Long, packages: Set<String>): Map<String, Long> {
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(start, end)
        val event = UsageEvents.Event()
        val openSince = HashMap<String, Long>()
        val seen = HashSet<String>()
        val totals = HashMap<String, Long>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg !in packages) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    openSince.putIfAbsent(pkg, event.timeStamp)
                    seen += pkg
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    // A pause with no resume means the app was already open when the range began.
                    val from = openSince.remove(pkg) ?: if (pkg !in seen) start else null
                    seen += pkg
                    if (from != null) totals[pkg] = (totals[pkg] ?: 0L) + (event.timeStamp - from)
                }
            }
        }
        openSince.forEach { (pkg, from) -> totals[pkg] = (totals[pkg] ?: 0L) + (end - from) } // still open now
        return totals
    }

    fun label(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg.substringAfterLast('.'))
}
