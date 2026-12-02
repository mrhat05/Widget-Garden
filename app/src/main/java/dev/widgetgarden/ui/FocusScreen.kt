package dev.widgetgarden.ui

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.focus.Focus
import dev.widgetgarden.render.BloomRenderer
import dev.widgetgarden.widget.FocusWidgetProvider
import java.time.LocalDate
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.PaddingValues

private data class FocusState(val running: Boolean, val endAt: Long, val startedAt: Long, val done: Int, val now: Long)

@Composable
fun FocusCard(store: GardenStore, version: Int, onChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    var minutes by remember { mutableIntStateOf(store.focusMinutes) }
    var exactOk by remember { mutableStateOf(Focus.canRingOnTime(context)) }
    LifecycleResumeEffect(Unit) {
        exactOk = Focus.canRingOnTime(context)
        onPauseOrDispose { }
    }

    var poke by remember { mutableIntStateOf(0) }
    val state by produceState(read(store), version, poke) {
        while (true) {
            if (Focus.finishIfDue(context)) onChanged(true) // finished while the app is open
            value = read(store)
            delay(if (value.running) 250 else 2000)
        }
    }

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse",
    )
    val ink = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val goal = GardenStore.FOCUS_GOAL

    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(130.dp)) {
                val progress = if (state.running) {
                    ((state.now - state.startedAt).toFloat() / (state.endAt - state.startedAt)).coerceIn(0f, 1f)
                } else null
                drawIntoCanvas { BloomRenderer.draw(it.nativeCanvas, size.minDimension, state.done, progress, pulse, ink) }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🎯 Focus Bloom", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (state.running) {
                    val left = (state.endAt - state.now).coerceAtLeast(0)
                    Text(
                        "%d:%02d".format(left / 60_000, (left / 1000) % 60),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Petal ${state.done + 1} is growing…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = {
                        val fell = Focus.giveUp(context)
                        if (fell) Toast.makeText(context, "A petal fell 🥀", Toast.LENGTH_SHORT).show()
                        poke++; onChanged(false)
                    }) { Text("Give up") }
                } else {
                    Text(
                        when {
                            state.done == 0 -> "No petals yet today"
                            state.done < goal -> "${state.done}/$goal petals today"
                            else -> "Full bloom! ${state.done} sessions 🌸"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = {
                        Focus.start(context.applicationContext)
                        FocusWidgetProvider.updateAll(context.applicationContext)
                        poke++
                    }) { Text("Start $minutes min") }
                }
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 25, 45, 60).forEach { m ->
                    FilterChip(
                        selected = minutes == m,
                        enabled = !state.running,
                        onClick = { minutes = m; store.focusMinutes = m },
                        label = { Text("${m}m", maxLines = 1) },
                    )
                }
            }
            Text(
                "Each session grows a petal and +${GardenStore.FOCUS_POINTS} 🌱. Leaving after the first minute drops one.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!exactOk) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "⏰ Allow exact alarms so the timer ends right on time, even with the screen off.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { context.startActivity(Focus.exactAlarmSettings(context)) }) { Text("Allow") }
                }
            }
        }
    }
}

private fun read(store: GardenStore) = FocusState(
    running = store.focusEndAt > 0,
    endAt = store.focusEndAt,
    startedAt = store.focusStartedAt,
    done = store.focusSessions(LocalDate.now()),
    now = System.currentTimeMillis(),
)

/** Focus: grow petals with timed sessions, with your day's remaining time beside it. */
@Composable
fun FocusScreen(app: AppModel, padding: PaddingValues) {
    val snap = remember(app.version) { app.store.snapshot() }
    TabPage(padding, "Focus", "One session at a time") {
        item { FocusCard(app.store, app.version, app.onChanged) }
        item { RingCard(app.store, snap, app.version) }
    }
}
