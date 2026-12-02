package dev.widgetgarden.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import dev.widgetgarden.R
import dev.widgetgarden.data.GardenSnapshot
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.data.MOODS
import dev.widgetgarden.reminder.Reminder
import dev.widgetgarden.screen.ScreenTime
import dev.widgetgarden.screen.ScreenUsage
import android.app.AlarmManager
import dev.widgetgarden.render.PlantLook
import dev.widgetgarden.render.PlantRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin

/**
 * Mood Plant widget.
 *
 * The plant is animated with a ViewFlipper that auto-flips through pre-rendered
 * frames with a crossfade, so it sways and blinks on your home screen with zero
 * code running. Tapping a mood or habit swaps in a "celebration" loop for a few
 * seconds, then settles back to idle.
 */
class PlantWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids, celebrate = false)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        render(context, manager, intArrayOf(id), celebrate = false)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val store = GardenStore(context)
        val today = LocalDate.now()
        when (intent.action) {
            ACTION_MOOD -> {
                store.setMood(today, intent.getIntExtra(EXTRA_VALUE, 0))
                Reminder.cancel(context) // checked in: the evening nudge is no longer needed
                RingWidgetProvider.updateAll(context) // the "Mood" ring theme follows your mood
                celebrate(context)
            }
            ACTION_HABIT -> {
                val nowDone = store.toggleHabit(today, intent.getIntExtra(EXTRA_VALUE, 0))
                if (nowDone) {
                    Reminder.cancel(context)
                    celebrate(context)
                } else {
                    updateAll(context)
                }
            }
            ACTION_SCREEN_TICK -> refreshScreen(context)
            else -> super.onReceive(context, intent)
        }
    }

    private fun celebrate(context: Context) = celebrate(context, goAsync())

    companion object {
        /** Plays the celebration loop on every plant widget, then settles back to idle. */
        fun celebrate(context: Context, pending: android.content.BroadcastReceiver.PendingResult, after: () -> Unit = {}) {
            updateAll(context, celebrate = true)
            RingWidgetProvider.updateAll(context)
            CoroutineScope(Dispatchers.Default).launch {
                try {
                    delay(CELEBRATE_MS)
                    updateAll(context, celebrate = false)
                    after()
                } finally {
                    pending.finish()
                }
            }
        }

        const val ACTION_MOOD = "dev.widgetgarden.MOOD"
        const val ACTION_HABIT = "dev.widgetgarden.HABIT"
        const val EXTRA_VALUE = "value"
        private const val ACTION_SCREEN_TICK = "dev.widgetgarden.SCREEN_TICK"
        private const val SCREEN_TICK_MS = 10 * 60_000L
        private const val FRAME_PX = 280
        private const val CELEBRATE_MS = 3400L
        private const val SWAY_STEPS = 16
        private const val IDLE_FRAMES = 32
        private const val IDLE_INTERVAL_MS = 110
        private const val CELEBRATE_STEPS = 12
        private const val CELEBRATE_INTERVAL_MS = 85

        fun updateAll(context: Context, celebrate: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlantWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, celebrate)
        }

        /** Called from the ring's periodic tick so the plant resets its mood buttons at midnight. */
        fun refreshIfNewDay(context: Context) {
            if (GardenStore(context).plantRenderedDate != LocalDate.now().toString()) updateAll(context)
        }

        /** 10-minute tick while screen-time tracking is on: redraw only if what we show changed. */
        fun refreshScreen(context: Context) {
            val store = GardenStore(context)
            val screen = ScreenTime.today(context, store)
            if (screenKey(screen) != store.plantScreenKey || store.plantRenderedDate != LocalDate.now().toString()) {
                updateAll(context)
            } else {
                alertIfOver(context, store, screen)
                scheduleScreenTick(context, screen.active)
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, celebrate: Boolean) {
            val store = GardenStore(context)
            val screen = ScreenTime.today(context, store)
            // Screen time can make the plant look worse than check-ins alone would.
            val snap = store.snapshot().let { it.copy(health = maxOf(it.health, screen.health)) }
            val frames = if (celebrate) celebrationFrames(snap) else idleFrames(snap)
            val habitNames = store.habitNames()

            val views = RemoteViews(
                mapOf(
                    SizeF(110f, 110f) to build(context, R.layout.widget_plant_small, snap, screen, frames, celebrate, habitNames, full = false),
                    SizeF(250f, 110f) to build(context, R.layout.widget_plant_wide, snap, screen, frames, celebrate, habitNames, full = true),
                )
            )
            ids.forEach { manager.updateAppWidget(it, views) }
            store.plantRenderedDate = snap.today.toString()
            store.plantScreenKey = screenKey(screen)
            alertIfOver(context, store, screen)
            scheduleScreenTick(context, screen.active)
        }

        private fun screenKey(s: ScreenUsage) = "${LocalDate.now()}|${s.active}|${s.health}|${s.shortLabel}"

        private fun alertIfOver(context: Context, store: GardenStore, screen: ScreenUsage) {
            if (!screen.over) return
            // One alert per broken limit per day: YouTube, then later Instagram, then the combined total.
            val today = LocalDate.now()
            val sent = store.screenAlertedToday(today)
            val fresh = screen.overChecks.filter { (it.pkg ?: "total") !in sent }
            if (fresh.isEmpty()) return
            store.markScreenAlerted(today, sent + fresh.map { it.pkg ?: "total" })
            Reminder.showScreenAlert(context, screen, fresh.maxBy { it.ratio })
        }

        private fun scheduleScreenTick(context: Context, on: Boolean) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val pending = PendingIntent.getBroadcast(
                context, 2,
                Intent(context, PlantWidgetProvider::class.java).setAction(ACTION_SCREEN_TICK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            alarms.cancel(pending)
            // Non-waking: only runs while you're using the phone, which is exactly when usage changes.
            if (on) alarms.set(AlarmManager.RTC, System.currentTimeMillis() + SCREEN_TICK_MS, pending)
        }

        private fun subtitle(snap: GardenSnapshot, screen: ScreenUsage, celebrate: Boolean): String = when {
            celebrate -> "Yay! Thank you 💚"
            screen.over -> "${screen.shortLabel} · I'm wilting!"
            screen.active && screen.health == 1 -> "${screen.shortLabel} · slow down"
            screen.active && snap.todayMood != 0 -> screen.shortLabel
            else -> snap.healthMessage
        }

        private fun build(
            context: Context,
            layout: Int,
            snap: GardenSnapshot,
            screen: ScreenUsage,
            frames: List<Bitmap>,
            celebrate: Boolean,
            habitNames: List<String>,
            full: Boolean,
        ) = RemoteViews(context.packageName, layout).apply {
            removeAllViews(R.id.plant_flipper)
            frames.forEach { bmp ->
                addView(R.id.plant_flipper, RemoteViews(context.packageName, R.layout.plant_frame).apply {
                    setImageViewBitmap(R.id.frame, bmp)
                })
            }
            setInt(R.id.plant_flipper, "setFlipInterval", if (celebrate) CELEBRATE_INTERVAL_MS else IDLE_INTERVAL_MS)
            setDisplayedChild(R.id.plant_flipper, 0)

            val streak = if (snap.streak > 0) "  🔥${snap.streak}" else ""
            setTextViewText(R.id.plant_title, snap.stageName + streak)
            setOnClickPendingIntent(R.id.plant_flipper_area, RingWidgetProvider.openApp(context))

            if (!full) return@apply

            setTextViewText(R.id.plant_subtitle, subtitle(snap, screen, celebrate))
            setProgressBar(R.id.plant_progress, 100, (snap.stageProgress * 100).toInt(), false)

            MOODS.forEachIndexed { i, mood ->
                val id = MOOD_IDS[i]
                setTextViewText(id, mood.emoji)
                setInt(id, "setBackgroundResource", if (snap.todayMood == mood.value) R.drawable.mood_selected else R.drawable.mood_idle)
                setOnClickPendingIntent(id, broadcast(context, ACTION_MOOD, mood.value, 100 + mood.value))
            }
            habitNames.forEachIndexed { i, name ->
                val id = HABIT_IDS[i]
                val done = snap.todayHabits and (1 shl i) != 0
                setTextViewText(id, name)
                setInt(id, "setBackgroundResource", if (done) R.drawable.chip_on else R.drawable.chip_off)
                setTextColor(id, context.getColor(if (done) R.color.chip_on_text else R.color.chip_off_text))
                setOnClickPendingIntent(id, broadcast(context, ACTION_HABIT, i, 200 + i))
            }
        }

        private val MOOD_IDS = intArrayOf(R.id.mood_1, R.id.mood_2, R.id.mood_3, R.id.mood_4, R.id.mood_5)
        private val HABIT_IDS = intArrayOf(R.id.habit_0, R.id.habit_1, R.id.habit_2)

        private fun broadcast(context: Context, action: String, value: Int, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, requestCode,
                Intent(context, PlantWidgetProvider::class.java).setAction(action).putExtra(EXTRA_VALUE, value),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun baseLook(s: GardenSnapshot) = PlantLook(
            stage = s.stage, health = s.health, mood = s.todayMood, flowerColor = s.flowerColor,
        )

        /**
         * Two smooth sine-eased sways (16 steps each) with one blink. A sine wave only
         * hits 9 distinct positions, so the 32 frames share just 10 bitmaps.
         */
        private fun idleFrames(s: GardenSnapshot): List<Bitmap> {
            val base = baseLook(s)
            val cache = HashMap<Pair<Int, Boolean>, Bitmap>()
            val amp = if (s.health == 2) 0.4f else 1f
            return (0 until IDLE_FRAMES).map { i ->
                val raw = sin(2 * PI * i / SWAY_STEPS).toFloat()
                val key = Math.round(raw * 1000) // stable key so equal positions reuse one bitmap
                val blink = i == IDLE_FRAMES / 2
                cache.getOrPut(key to blink) { frame(base.copy(sway = raw * amp, blink = blink)) }
            }
        }

        /** Bouncy, sparkly 12-frame loop played twice. */
        private fun celebrationFrames(s: GardenSnapshot): List<Bitmap> {
            val base = baseLook(s)
            val unique = (0 until CELEBRATE_STEPS).map { k ->
                val phase = k / CELEBRATE_STEPS.toFloat()
                frame(base.copy(celebrating = true, phase = phase, sway = sin(phase * 2 * PI).toFloat()))
            }
            return unique + unique
        }

        private fun frame(look: PlantLook): Bitmap =
            Bitmap.createBitmap(FRAME_PX, FRAME_PX, Bitmap.Config.ARGB_8888).also {
                PlantRenderer.draw(Canvas(it), FRAME_PX.toFloat(), look)
            }
    }
}
