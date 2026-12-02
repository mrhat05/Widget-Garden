package dev.widgetgarden.data

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One mood option shown in the check-in row. */
data class Mood(val value: Int, val emoji: String, val label: String, val color: Int)

val MOODS = listOf(
    Mood(1, "😫", "Rough", 0xFF7C8CF8.toInt()),
    Mood(2, "😕", "Meh", 0xFFA78BFA.toInt()),
    Mood(3, "😐", "Okay", 0xFFFBBF24.toInt()),
    Mood(4, "🙂", "Good", 0xFFFB923C.toInt()),
    Mood(5, "😄", "Great", 0xFFF472B6.toInt()),
)

const val DEFAULT_FLOWER = 0xFFF472B6.toInt()

fun moodColor(value: Int): Int = MOODS.firstOrNull { it.value == value }?.color ?: DEFAULT_FLOWER

val STAGE_NAMES = listOf("Seed", "Sprout", "Seedling", "Young plant", "Blooming", "Flourishing")

/** Growth points needed to reach each stage. */
private val STAGE_THRESHOLDS = intArrayOf(0, 3, 12, 30, 60, 110)

enum class RingTheme(val label: String) { Aurora("Aurora"), Sunset("Sunset"), Wallpaper("Wallpaper"), Mood("Mood") }

/** Everything the widgets and the app need to draw the plant, computed from history. */
data class GardenSnapshot(
    val today: LocalDate,
    val todayMood: Int,
    val todayHabits: Int,
    val lastMood: Int,
    val points: Int,
    val stage: Int,
    val stageProgress: Float,
    val pointsToNext: Int,
    /** 0 = healthy, 1 = thirsty, 2 = wilting */
    val health: Int,
    val streak: Int,
    val moodHistory: Map<LocalDate, Int>,
) {
    val stageName get() = STAGE_NAMES[stage]
    val flowerColor get() = moodColor(if (todayMood != 0) todayMood else lastMood)

    val healthMessage: String
        get() = when {
            health == 2 -> "Wilting... check in to revive me"
            health == 1 -> "A little thirsty"
            todayMood == 0 -> "How are you today?"
            else -> "Happy and growing"
        }
}

/**
 * Tiny SharedPreferences-backed store. Widgets need synchronous reads inside
 * broadcast receivers, so this stays deliberately simple.
 */
class GardenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("garden", Context.MODE_PRIVATE)

    var dayStartMinutes: Int
        get() = prefs.getInt("day_start", 0)
        set(v) = prefs.edit { putInt("day_start", v) }

    var dayEndMinutes: Int
        get() = prefs.getInt("day_end", 24 * 60)
        set(v) = prefs.edit { putInt("day_end", v) }

    var ringTheme: RingTheme
        get() = RingTheme.entries.getOrElse(prefs.getInt("ring_theme", 0)) { RingTheme.Aurora }
        set(v) = prefs.edit { putInt("ring_theme", v.ordinal) }

    var reminderEnabled: Boolean
        get() = prefs.getBoolean("reminder_on", true)
        set(v) = prefs.edit { putBoolean("reminder_on", v) }

    /** Minutes after midnight for the evening watering reminder. */
    var reminderMinutes: Int
        get() = prefs.getInt("reminder_at", 20 * 60)
        set(v) = prefs.edit { putInt("reminder_at", v) }

    var birthDate: LocalDate?
        get() = prefs.getString("birth_date", null)?.let(::parse)
        set(v) = prefs.edit { if (v == null) remove("birth_date") else putString("birth_date", v.toString()) }

    fun habitNames(): List<String> = DEFAULT_HABITS.mapIndexed { i, def -> prefs.getString("habit_$i", def) ?: def }

    fun setHabitNames(names: List<String>) = prefs.edit {
        names.forEachIndexed { i, n -> putString("habit_$i", n.ifBlank { DEFAULT_HABITS[i] }) }
    }

    fun mood(date: LocalDate): Int = prefs.getInt("mood_$date", 0)

    fun setMood(date: LocalDate, mood: Int) = prefs.edit {
        if (mood == 0) remove("mood_$date") else putInt("mood_$date", mood)
    }

    fun habits(date: LocalDate): Int = prefs.getInt("habits_$date", 0)

    /** Flips one habit for [date]; returns true if it is now done. */
    fun toggleHabit(date: LocalDate, index: Int): Boolean {
        val now = habits(date) xor (1 shl index)
        prefs.edit { putInt("habits_$date", now) }
        return now and (1 shl index) != 0
    }

    // ---------------------------------------------------------------- screen time

    var screenEnabled: Boolean
        get() = prefs.getBoolean("screen_on", false)
        set(v) = prefs.edit { putBoolean("screen_on", v) }

    /** Package names counted against the daily limit. */
    var screenApps: Set<String>
        get() = prefs.getStringSet("screen_apps", null) ?: DEFAULT_SCREEN_APPS
        set(v) = prefs.edit { putStringSet("screen_apps", v) }

    /** Combined daily limit in minutes. */
    var screenLimit: Int
        get() = prefs.getInt("screen_limit", 45)
        set(v) = prefs.edit { putInt("screen_limit", v) }

    fun screenMinutes(date: LocalDate): Int? =
        if (prefs.contains("screen_$date")) prefs.getInt("screen_$date", 0) else null

    fun isScreenFinal(date: LocalDate) = prefs.getBoolean("screenfin_$date", false)

    fun recordScreen(date: LocalDate, minutes: Int, final: Boolean) = prefs.edit {
        putInt("screen_$date", minutes)
        if (final) putBoolean("screenfin_$date", true)
    }

    /** Date we last sent the "over your limit" alert, so it fires at most once a day. */
    var screenAlertedDate: String?
        get() = prefs.getString("screen_alerted", null)
        set(v) = prefs.edit { putString("screen_alerted", v) }

    /** What the plant widget last showed for screen time; used to skip needless redraws. */
    var plantScreenKey: String?
        get() = prefs.getString("plant_screen_key", null)
        set(v) = prefs.edit { putString("plant_screen_key", v) }

    var plantRenderedDate: String?
        get() = prefs.getString("plant_rendered", null)
        set(v) = prefs.edit { putString("plant_rendered", v) }

    fun snapshot(today: LocalDate = LocalDate.now()): GardenSnapshot {
        val moods = HashMap<LocalDate, Int>()
        val habits = HashMap<LocalDate, Int>()
        val screen = HashMap<LocalDate, Int>()
        val screenFinal = HashSet<LocalDate>()
        for ((key, value) in prefs.all) {
            if (value is Boolean && key.startsWith("screenfin_")) {
                parse(key.removePrefix("screenfin_"))?.let { screenFinal += it }
                continue
            }
            val v = value as? Int ?: continue
            when {
                key.startsWith("mood_") -> parse(key.removePrefix("mood_"))?.let { moods[it] = v }
                key.startsWith("habits_") -> parse(key.removePrefix("habits_"))?.let { habits[it] = v }
                key.startsWith("screen_") -> parse(key.removePrefix("screen_"))?.let { screen[it] = v }
            }
        }

        val activeDays = (moods.keys + habits.filterValues { it != 0 }.keys).toSortedSet()
        var points = 0
        for (d in activeDays) {
            if (d.isAfter(today)) continue
            if ((moods[d] ?: 0) != 0) points += 3
            points += 2 * Integer.bitCount(habits[d] ?: 0)
        }
        // +2 for every finished day you stayed under your screen-time limit.
        val limit = screenLimit
        for (d in screenFinal) {
            if (d.isBefore(today) && (screen[d] ?: Int.MAX_VALUE) <= limit) points += SCREEN_SMART_POINTS
        }

        var stage = 0
        for (i in STAGE_THRESHOLDS.indices) if (points >= STAGE_THRESHOLDS[i]) stage = i
        val stageProgress: Float
        val toNext: Int
        if (stage == STAGE_THRESHOLDS.lastIndex) {
            stageProgress = 1f; toNext = 0
        } else {
            val lo = STAGE_THRESHOLDS[stage]; val hi = STAGE_THRESHOLDS[stage + 1]
            stageProgress = (points - lo).toFloat() / (hi - lo)
            toNext = hi - points
        }

        val lastActive = activeDays.lastOrNull { !it.isAfter(today) }
        val idleDays = lastActive?.let { ChronoUnit.DAYS.between(it, today).toInt() } ?: 0
        val health = when {
            lastActive == null -> 0 // brand new plant: be kind
            idleDays <= 1 -> 0
            idleDays <= 3 -> 1
            else -> 2
        }

        var streak = 0
        var cursor = if (today in activeDays) today else today.minusDays(1)
        while (cursor in activeDays) { streak++; cursor = cursor.minusDays(1) }

        val lastMood = moods.filterKeys { !it.isAfter(today) }.maxByOrNull { it.key }?.value ?: 0

        return GardenSnapshot(
            today = today,
            todayMood = moods[today] ?: 0,
            todayHabits = habits[today] ?: 0,
            lastMood = lastMood,
            points = points,
            stage = stage,
            stageProgress = stageProgress,
            pointsToNext = toNext,
            health = health,
            streak = streak,
            moodHistory = moods,
        )
    }

    private fun parse(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    companion object {
        val DEFAULT_HABITS = listOf("💧 Water", "🏃 Move", "📖 Read")
        val DEFAULT_SCREEN_APPS = setOf("com.instagram.android", "com.google.android.youtube")
        const val SCREEN_SMART_POINTS = 2
    }
}
