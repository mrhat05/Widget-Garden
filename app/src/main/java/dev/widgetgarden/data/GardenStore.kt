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
    val todayFocus: Int = 0,
    val todayOneThing: String? = null,
    val todayOneThingDone: Boolean = false,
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

/** Everything logged for one day. */
data class DayRecord(
    val date: LocalDate,
    val mood: Int = 0,
    val habits: Int = 0,
    val screenMinutes: Int? = null,
    val screenFinal: Boolean = false,
    /** Whether every screen-time limit was kept (null for days recorded before per-app limits). */
    val screenOk: Boolean? = null,
    /** No limit of any kind was set that day, so there was nothing to keep. */
    val screenNoLimits: Boolean = false,
    val focus: Int = 0,
    val oneThing: String? = null,
    val oneThingDone: Boolean = false,
) {
    val active get() = mood != 0 || habits != 0 || focus > 0 || oneThingDone

    /** Kept every screen-time limit; older days fall back to the combined total. Null if not measured. */
    fun keptScreenLimits(combinedLimit: Int): Boolean? = when {
        screenMinutes == null || screenNoLimits -> null
        else -> screenOk ?: (screenMinutes <= combinedLimit)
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

    /** Combined daily limit in minutes for all tracked apps together. */
    var screenLimit: Int
        get() = prefs.getInt("screen_limit", 45)
        set(v) = prefs.edit { putInt("screen_limit", v) }

    /** Whether the combined limit applies (it can be off when every app has its own). */
    var screenTotalEnabled: Boolean
        get() = prefs.getBoolean("screen_total_on", true)
        set(v) = prefs.edit { putBoolean("screen_total_on", v) }

    /** Per-app daily limits in minutes (package -> minutes). Apps without one only count toward the combined limit. */
    var appLimits: Map<String, Int>
        get() = prefs.getStringSet("screen_app_limits", null).orEmpty().mapNotNull { entry ->
            val pkg = entry.substringBeforeLast('=')
            entry.substringAfterLast('=').toIntOrNull()?.let { pkg to it }
        }.toMap()
        set(v) = prefs.edit { putStringSet("screen_app_limits", v.map { (pkg, min) -> "$pkg=$min" }.toSet()) }

    fun setAppLimit(pkg: String, minutes: Int?) {
        appLimits = appLimits.toMutableMap().apply { if (minutes == null) remove(pkg) else put(pkg, minutes) }
    }

    fun screenMinutes(date: LocalDate): Int? =
        if (prefs.contains("screen_$date")) prefs.getInt("screen_$date", 0) else null

    fun isScreenFinal(date: LocalDate) = prefs.getBoolean("screenfin_$date", false)

    /**
     * Saves the day's total. [withinLimits] is whether every limit (per-app and combined) was kept,
     * or null when no limit was set at all (then the day earns no bonus).
     */
    fun recordScreen(date: LocalDate, minutes: Int, final: Boolean, withinLimits: Boolean?) = prefs.edit {
        putInt("screen_$date", minutes)
        if (withinLimits == null) {
            remove("screenok_$date"); putBoolean("screennone_$date", true)
        } else {
            putBoolean("screenok_$date", withinLimits); remove("screennone_$date")
        }
        if (final) putBoolean("screenfin_$date", true)
    }

    /** Limits we've already alerted about today ("pkg" or "total"), so each fires at most once a day. */
    fun screenAlertedToday(today: LocalDate): Set<String> {
        val raw = prefs.getString("screen_alerted_keys", null) ?: return emptySet()
        return if (raw.substringBefore('|') == today.toString()) raw.substringAfter('|').split(',').filter { it.isNotEmpty() }.toSet() else emptySet()
    }

    fun markScreenAlerted(today: LocalDate, keys: Set<String>) = prefs.edit {
        putString("screen_alerted_keys", "$today|${keys.joinToString(",")}")
    }

    /** What the plant widget last showed for screen time; used to skip needless redraws. */
    var plantScreenKey: String?
        get() = prefs.getString("plant_screen_key", null)
        set(v) = prefs.edit { putString("plant_screen_key", v) }

    var plantRenderedDate: String?
        get() = prefs.getString("plant_rendered", null)
        set(v) = prefs.edit { putString("plant_rendered", v) }

    // ---------------------------------------------------------------- focus bloom

    /** When the running focus session ends (epoch ms), or 0 if none is running. */
    var focusEndAt: Long
        get() = prefs.getLong("focus_end", 0L)
        set(v) = prefs.edit { putLong("focus_end", v) }

    var focusStartedAt: Long
        get() = prefs.getLong("focus_start", 0L)
        set(v) = prefs.edit { putLong("focus_start", v) }

    var focusMinutes: Int
        get() = prefs.getInt("focus_len", 25)
        set(v) = prefs.edit { putInt("focus_len", v) }

    fun focusSessions(date: LocalDate): Int = prefs.getInt("focus_$date", 0)

    fun setFocusSessions(date: LocalDate, n: Int) = prefs.edit {
        if (n <= 0) remove("focus_$date") else putInt("focus_$date", n)
    }

    var focusRenderedDate: String?
        get() = prefs.getString("focus_rendered", null)
        set(v) = prefs.edit { putString("focus_rendered", v) }

    // ---------------------------------------------------------------- today's one thing

    fun oneThing(date: LocalDate): String? = prefs.getString("one_$date", null)

    fun setOneThing(date: LocalDate, text: String?) = prefs.edit {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) { remove("one_$date"); remove("onedone_$date") } else putString("one_$date", t)
    }

    fun oneThingDone(date: LocalDate): Boolean = prefs.getBoolean("onedone_$date", false)

    fun setOneThingDone(date: LocalDate, done: Boolean) = prefs.edit {
        if (done) putBoolean("onedone_$date", true) else remove("onedone_$date")
    }

    var oneThingPromptEnabled: Boolean
        get() = prefs.getBoolean("one_prompt_on", true)
        set(v) = prefs.edit { putBoolean("one_prompt_on", v) }

    /** Minutes after midnight for the morning "what's your one thing?" prompt. */
    var oneThingPromptMinutes: Int
        get() = prefs.getInt("one_prompt_at", 8 * 60)
        set(v) = prefs.edit { putInt("one_prompt_at", v) }

    var oneThingRenderedDate: String?
        get() = prefs.getString("one_rendered", null)
        set(v) = prefs.edit { putString("one_rendered", v) }

    // ---------------------------------------------------------------- insights

    /** Monday of the week we last sent the weekly insight for. */
    var insightSentWeek: String?
        get() = prefs.getString("insight_week", null)
        set(v) = prefs.edit { putString("insight_week", v) }

    /** Every day that has anything logged, keyed by date. */
    fun days(): Map<LocalDate, DayRecord> {
        val out = HashMap<LocalDate, DayRecord>()
        fun upd(key: String, prefix: String, f: (DayRecord) -> DayRecord) {
            val d = parse(key.removePrefix(prefix)) ?: return
            out[d] = f(out[d] ?: DayRecord(d))
        }
        for ((key, value) in prefs.all) {
            when {
                key.startsWith("mood_") && value is Int -> upd(key, "mood_") { it.copy(mood = value) }
                key.startsWith("habits_") && value is Int -> upd(key, "habits_") { it.copy(habits = value) }
                key.startsWith("screen_") && value is Int -> upd(key, "screen_") { it.copy(screenMinutes = value) }
                key.startsWith("screenfin_") && value == true -> upd(key, "screenfin_") { it.copy(screenFinal = true) }
                key.startsWith("screenok_") && value is Boolean -> upd(key, "screenok_") { it.copy(screenOk = value) }
                key.startsWith("screennone_") && value == true -> upd(key, "screennone_") { it.copy(screenNoLimits = true) }
                key.startsWith("focus_") && value is Int -> upd(key, "focus_") { it.copy(focus = value) }
                key.startsWith("one_") && value is String -> upd(key, "one_") { it.copy(oneThing = value) }
                key.startsWith("onedone_") && value == true -> upd(key, "onedone_") { it.copy(oneThingDone = true) }
            }
        }
        return out
    }

    fun snapshot(today: LocalDate = LocalDate.now()): GardenSnapshot {
        val days = days()
        val moods = days.filterValues { it.mood != 0 }.mapValues { it.value.mood }

        val activeDays = days.filterValues { it.active }.keys.toSortedSet()
        var points = 0
        val limit = screenLimit
        for ((d, r) in days) {
            if (d.isAfter(today)) continue
            if (r.mood != 0) points += 3
            points += 2 * Integer.bitCount(r.habits)
            points += FOCUS_POINTS * r.focus
            if (r.oneThingDone) points += ONE_THING_POINTS
            // +2 for every finished day you stayed under your screen-time limit.
            if (r.screenFinal && d.isBefore(today) && r.keptScreenLimits(limit) == true) points += SCREEN_SMART_POINTS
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

        val todayRec = days[today] ?: DayRecord(today)
        return GardenSnapshot(
            today = today,
            todayMood = todayRec.mood,
            todayHabits = todayRec.habits,
            lastMood = lastMood,
            points = points,
            stage = stage,
            stageProgress = stageProgress,
            pointsToNext = toNext,
            health = health,
            streak = streak,
            moodHistory = moods,
            todayFocus = todayRec.focus,
            todayOneThing = todayRec.oneThing,
            todayOneThingDone = todayRec.oneThingDone,
        )
    }

    private fun parse(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    companion object {
        val DEFAULT_HABITS = listOf("💧 Water", "🏃 Move", "📖 Read")
        val DEFAULT_SCREEN_APPS = setOf("com.instagram.android", "com.google.android.youtube")
        const val SCREEN_SMART_POINTS = 2
        const val FOCUS_POINTS = 2
        /** 3x a habit: the one thing that matters most today. */
        const val ONE_THING_POINTS = 6
        const val FOCUS_GOAL = 4
    }
}
