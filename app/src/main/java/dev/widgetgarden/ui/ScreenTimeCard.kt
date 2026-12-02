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

private data class InstalledApp(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun ScreenTimeCard(store: GardenStore, version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(store.screenEnabled) }
    var granted by remember { mutableStateOf(ScreenTime.hasAccess(context)) }
    var limit by remember { mutableFloatStateOf(store.screenLimit.toFloat()) }
    var apps by remember { mutableStateOf(store.screenApps) }
    var showPicker by remember { mutableStateOf(false) }

    // Coming back from the Usage access screen: re-check, and turn tracking on if just granted.
    LifecycleResumeEffect(Unit) {
        val now = ScreenTime.hasAccess(context)
        if (now && !granted && enabled) onChanged()
        granted = now
        onPauseOrDispose { }
    }

    val usage by produceState(
        initialValue = ScreenUsage(enabled, granted, limit.roundToInt(), emptyList()),
        enabled, granted, apps, version,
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
                    Text("📱 Screen time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Your plant wilts if distracting apps go over your limit",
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

            if (enabled && granted) {
                UsageSummary(usage)

                Text("Daily limit: ${limit.roundToInt()} min", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = limit,
                    onValueChange = { limit = (it / 15f).roundToInt() * 15f },
                    valueRange = 15f..180f,
                    steps = 10,
                    onValueChangeFinished = { store.screenLimit = limit.roundToInt(); onChanged() },
                )
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Choose apps (${apps.size})")
                }
                Text(
                    "🌱 +${GardenStore.SCREEN_SMART_POINTS} growth for every day you stay under your limit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
private fun UsageSummary(usage: ScreenUsage) {
    val ratio by animateFloatAsState(usage.ratio.coerceIn(0f, 1f), tween(900), label = "screen")
    val barColor = when (usage.health) {
        2 -> MaterialTheme.colorScheme.error
        1 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${usage.minutes}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(" / ${usage.limitMinutes} min today", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            Text(
                when (usage.health) { 2 -> "🥀 Wilting"; 1 -> "😰 Getting close"; else -> "🌿 Doing great" },
                style = MaterialTheme.typography.labelLarge,
            )
        }
        LinearProgressIndicator(
            progress = { ratio },
            color = barColor,
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
        )
        usage.apps.forEach { app ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text("${app.minutes} min", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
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
        item { ScreenTimeCard(app.store, app.version) { app.onChanged(false) } }
    }
}
