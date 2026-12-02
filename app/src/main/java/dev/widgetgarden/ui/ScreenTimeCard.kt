package dev.widgetgarden.ui

import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.screen.ScreenTime
import dev.widgetgarden.screen.ScreenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import dev.widgetgarden.screen.AppUsage

private data class InstalledApp(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun ScreenTimeCard(store: GardenStore, version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(store.screenEnabled) }
    var granted by remember { mutableStateOf(ScreenTime.hasAccess(context)) }
    var limit by remember { mutableFloatStateOf(store.screenLimit.toFloat()) }
    var totalOn by remember { mutableStateOf(store.screenTotalEnabled) }
    var limits by remember { mutableStateOf(store.appLimits) }
    var apps by remember { mutableStateOf(store.screenApps) }
    var showPicker by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AppUsage?>(null) }

    // Coming back from the Usage access screen: re-check, and turn tracking on if just granted.
    LifecycleResumeEffect(Unit) {
        val now = ScreenTime.hasAccess(context)
        if (now && !granted && enabled) onChanged()
        granted = now
        onPauseOrDispose { }
    }

    val usage by produceState(
        initialValue = ScreenUsage(enabled, granted, if (totalOn) limit.roundToInt() else null, emptyList()),
        enabled, granted, apps, limits, totalOn, version,
    ) {
        while (true) {
            value = withContext(Dispatchers.Default) { ScreenTime.today(context, store) }
            delay(30_000)
        }
    }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("📱 Tracking", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Your plant wilts when any app goes over its limit",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = { on ->
                    enabled = on; store.screenEnabled = on; onChanged()
                    if (on && !granted) context.startActivity(ScreenTime.accessSettingsIntent())
                })
            }

            if (enabled && !granted) {
                Text(
                    "Allow Usage access for Widget Garden so the plant can see how long those apps were open. " +
                        "Nothing leaves your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { context.startActivity(ScreenTime.accessSettingsIntent()) }) { Text("Grant usage access") }
            }

            if (enabled && granted) UsageSummary(usage)
        }
    }

    if (enabled && granted) {
        // Per-app limits: each app is judged on its own.
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("⏱️ App limits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Tap an app to give it its own daily limit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                usage.apps.forEach { app -> AppLimitRow(app) { editing = app } }
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Choose apps (${apps.size})")
                }
            }
        }

        // Optional cap on all tracked apps together.
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Combined limit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            if (totalOn) "All tracked apps together: ${limit.roundToInt()} min" else "Off: only per-app limits count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = totalOn, onCheckedChange = { on ->
                        totalOn = on; store.screenTotalEnabled = on; onChanged()
                    })
                }
                if (totalOn) {
                    Slider(
                        value = limit,
                        onValueChange = { limit = (it / 15f).roundToInt() * 15f },
                        valueRange = 15f..240f,
                        steps = 14,
                        onValueChangeFinished = { store.screenLimit = limit.roundToInt(); onChanged() },
                    )
                }
            }
        }
    }

    editing?.let { app ->
        LimitDialog(
            app = app,
            onDismiss = { editing = null },
            onSave = { minutes ->
                store.setAppLimit(app.pkg, minutes)
                limits = store.appLimits
                editing = null
                onChanged()
            },
        )
    }

    if (showPicker) {
        AppPicker(
            selected = apps,
            onDismiss = { showPicker = false },
            onSave = { picked ->
                apps = picked; store.screenApps = picked; showPicker = false; onChanged()
            },
        )
    }
}

@Composable
private fun healthColor(ratio: Float, over: Boolean) = when {
    over -> MaterialTheme.colorScheme.error
    ratio >= 0.8f -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun UsageSummary(usage: ScreenUsage) {
    val worst = usage.worst
    val ratio by animateFloatAsState((worst?.ratio ?: 0f).coerceIn(0f, 1f), tween(900), label = "screen")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${usage.minutes}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(" min today", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    worst == null -> "No limits set"
                    usage.over -> if (usage.overChecks.size > 1) "🥀 ${usage.overChecks.size} limits broken" else "🥀 ${worst.label} over"
                    usage.health == 1 -> "😰 ${worst.label} close"
                    else -> "🌿 All within limits"
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (worst != null) {
            LinearProgressIndicator(
                progress = { ratio },
                color = healthColor(worst.ratio, worst.over),
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
            )
            Text(
                "Closest to its limit: ${worst.label} · ${worst.minutes}/${worst.limit} min",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BonusStatus(usage)
    }
}

/** Today's +2 growth bonus: earned by keeping every limit you've set (per-app and/or combined). */
@Composable
private fun BonusStatus(usage: ScreenUsage) {
    val pts = GardenStore.SCREEN_SMART_POINTS
    val (text, color) = when (usage.keptLimits) {
        null -> "🌱 Set a limit on any app to earn +$pts growth a day" to MaterialTheme.colorScheme.onSurfaceVariant
        true -> "🌱 On track for +$pts growth today: keep every limit until midnight" to MaterialTheme.colorScheme.primary
        false -> {
            val broken = usage.overChecks.joinToString(", ") { it.label }
            "🥀 No +$pts bonus today: $broken went over" to MaterialTheme.colorScheme.error
        }
    }
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Medium)
        Text(
            "Counts every limit you set: per-app ones, and the combined one if it's on.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AppLimitRow(app: AppUsage, onClick: () -> Unit) {
    val ratio by animateFloatAsState(app.ratio.coerceIn(0f, 1f), tween(900), label = "app")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            val limit = app.limitMinutes
            Text(
                if (limit == null) "${app.minutes} min" else "${app.minutes} / $limit min",
                style = MaterialTheme.typography.labelLarge,
                color = if (app.over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (app.limitMinutes != null) {
            LinearProgressIndicator(
                progress = { ratio },
                color = healthColor(app.ratio, app.over),
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
        } else {
            Text("No own limit · tap to set", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LimitDialog(app: AppUsage, onDismiss: () -> Unit, onSave: (Int?) -> Unit) {
    var minutes by remember { mutableFloatStateOf((app.limitMinutes ?: 30).toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${app.label} limit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Used ${app.minutes} min today", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${minutes.roundToInt()} min a day",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Slider(
                    value = minutes,
                    onValueChange = { minutes = (it / 5f).roundToInt() * 5f },
                    valueRange = 5f..240f,
                    steps = 0, // smooth; values still snap to 5 min in onValueChange
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        FilterChip(
                            selected = minutes.roundToInt() == m,
                            onClick = { minutes = m.toFloat() },
                            label = { Text("${m}m", maxLines = 1) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(minutes.roundToInt()) }) { Text("Save") } },
        dismissButton = {
            Row {
                if (app.limitMinutes != null) TextButton(onClick = { onSave(null) }) { Text("Remove") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun AppPicker(selected: Set<String>, onDismiss: () -> Unit, onSave: (Set<String>) -> Unit) {
    val context = LocalContext.current
    var picked by remember { mutableStateOf(selected) }
    val installed by produceState<List<InstalledApp>?>(initialValue = null) {
        value = withContext(Dispatchers.Default) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != context.packageName }
                .map { info ->
                    InstalledApp(
                        pkg = info.packageName,
                        label = pm.getApplicationLabel(info).toString(),
                        icon = runCatching { pm.getApplicationIcon(info).toBitmap(72, 72).asImageBitmap() }.getOrNull(),
                    )
                }
                .sortedWith(compareByDescending<InstalledApp> { it.pkg in selected }.thenBy { it.label.lowercase() })
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Distracting apps") },
        text = {
            val list = installed
            if (list == null) {
                Text("Loading apps…")
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list, key = { it.pkg }) { app ->
                        val checked = app.pkg in picked
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { picked = if (checked) picked - app.pkg else picked + app.pkg }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (app.icon != null) Image(app.icon, contentDescription = null, modifier = Modifier.size(32.dp))
                            else Spacer(Modifier.size(32.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(app.label, Modifier.weight(1f), maxLines = 1)
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(picked) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Screen: distracting-app time against your daily limit. */
@Composable
fun ScreenTimeScreen(app: AppModel, padding: PaddingValues) {
    TabPage(padding, "Screen time", "Your plant wilts when scrolling wins") {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ScreenTimeCard(app.store, app.version) { app.onChanged(false) }
            }
        }
    }
}
