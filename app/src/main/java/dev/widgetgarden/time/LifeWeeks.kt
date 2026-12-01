package dev.widgetgarden.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.temporal.ChronoUnit

data class LifeWeeks(
    /** Full weeks lived so far. */
    val weeks: Long,
    /** 0..6: which day of the current life-week we're on. */
    val dayInWeek: Int,
    /** 0..1 progress through the current life-week (moves through the day). */
    val weekProgress: Float,
    val age: Int,
    /** Full weeks since the last birthday, 0..52. */
    val weeksIntoAge: Int,
) {
    companion object {
        fun of(birth: LocalDate, now: LocalDateTime = LocalDateTime.now()): LifeWeeks {
            val today = now.toLocalDate()
            val days = ChronoUnit.DAYS.between(birth, today).coerceAtLeast(0)
            val dayInWeek = (days % 7).toInt()
            val dayFraction = now.toLocalTime().toSecondOfDay() / 86_400f
            val age = Period.between(birth, today).years.coerceAtLeast(0)
            val lastBirthday = birth.plusYears(age.toLong())
            return LifeWeeks(
                weeks = days / 7,
                dayInWeek = dayInWeek,
                weekProgress = ((dayInWeek + dayFraction) / 7f).coerceIn(0f, 1f),
                age = age,
                weeksIntoAge = (ChronoUnit.DAYS.between(lastBirthday, today) / 7).toInt().coerceIn(0, 52),
            )
        }
    }
}
