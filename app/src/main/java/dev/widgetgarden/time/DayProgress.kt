package dev.widgetgarden.time

import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

data class DayProgress(
    val day: Float,
    val week: Float,
    val month: Float,
    val year: Float,
    /** True while inside the user's "awake" window. */
    val inWindow: Boolean,
    /** Wall-clock millis the countdown is heading to (end of window, or next start). */
    val countdownTarget: Long,
    val monthLabel: String,
    val yearLabel: String,
) {
    val fractions get() = floatArrayOf(day, week, month, year)
    val dayPercent get() = (day * 100).toInt()
}

object Progress {
    fun compute(now: ZonedDateTime, startMinutes: Int, endMinutes: Int): DayProgress {
        val zone = now.zone
        fun window(date: LocalDate): Pair<ZonedDateTime, ZonedDateTime> {
            val start = date.atStartOfDay(zone).plusMinutes(startMinutes.toLong())
            var end = date.atStartOfDay(zone).plusMinutes(endMinutes.toLong())
            if (!end.isAfter(start)) end = end.plusDays(1)
            return start to end
        }

        val today = now.toLocalDate()
        var dayFraction: Float
        var inWindow = false
        var target: ZonedDateTime
        val candidates = listOf(window(today.minusDays(1)), window(today))
        val current = candidates.firstOrNull { (s, e) -> !now.isBefore(s) && now.isBefore(e) }
        if (current != null) {
            inWindow = true
            dayFraction = fraction(current.first, now, current.second)
            target = current.second
        } else {
            val (todayStart, _) = window(today)
            if (now.isBefore(todayStart)) {
                dayFraction = 0f; target = todayStart
            } else {
                dayFraction = 1f; target = window(today.plusDays(1)).first
            }
        }

        val firstDow = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val weekStart = today.with(TemporalAdjusters.previousOrSame(firstDow)).atStartOfDay(zone)
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone)
        val yearStart = today.withDayOfYear(1).atStartOfDay(zone)

        return DayProgress(
            day = dayFraction,
            week = fraction(weekStart, now, weekStart.plusWeeks(1)),
            month = fraction(monthStart, now, monthStart.plusMonths(1)),
            year = fraction(yearStart, now, yearStart.plusYears(1)),
            inWindow = inWindow,
            countdownTarget = target.toInstant().toEpochMilli(),
            monthLabel = today.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            yearLabel = today.year.toString(),
        )
    }

    private fun fraction(start: ZonedDateTime, now: ZonedDateTime, end: ZonedDateTime): Float {
        val total = Duration.between(start, end).toMillis().toFloat()
        val done = Duration.between(start, now).toMillis().toFloat()
        return (done / total).coerceIn(0f, 1f)
    }

    fun formatRemaining(millis: Long, withSeconds: Boolean): String {
        val s = (millis / 1000).coerceAtLeast(0)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return when {
            withSeconds && h > 0 -> "${h}h ${m}m ${sec}s"
            withSeconds -> "${m}m ${sec}s"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }

    fun formatMinutes(minutes: Int): String = "%02d:%02d".format((minutes / 60) % 24, minutes % 60)
}
