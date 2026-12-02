@file:OptIn(ExperimentalMaterial3Api::class)

package dev.widgetgarden.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.data.RingTheme
import dev.widgetgarden.focus.Focus
import dev.widgetgarden.reminder.Reminder
import dev.widgetgarden.time.LifeWeeks
import dev.widgetgarden.time.Progress
import dev.widgetgarden.widget.FocusWidgetProvider
import dev.widgetgarden.widget.LifeWidgetProvider
import dev.widgetgarden.widget.OneThingWidgetProvider
import dev.widgetgarden.widget.PlantWidgetProvider
import dev.widgetgarden.widget.RingWidgetProvider
import dev.widgetgarden.widget.WidgetUpdater
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues

@Composable
private fun SettingsCard(store: GardenStore, onChanged: () -> Unit) {
    val context = LocalContext.current
    var start by remember { mutableIntStateOf(store.dayStartMinutes) }
    var end by remember { mutableIntStateOf(store.dayEndMinutes) }
    var theme by remember { mutableStateOf(store.ringTheme) }
    var habits by remember { mutableStateOf(store.habitNames()) }
    var birth by remember { mutableStateOf(store.birthDate) }
    var reminderOn by remember { mutableStateOf(store.reminderEnabled) }
    var reminderAt by remember { mutableIntStateOf(store.reminderMinutes) }
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(context, "Allow notifications in Settings to get reminders", Toast.LENGTH_LONG).show()
    }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Preferences", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Text("Your day (for the Today ring)", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    pickTime(context, start) { start = it; store.dayStartMinutes = it; onChanged() }
                }, modifier = Modifier.weight(1f)) { Text("Starts ${Progress.formatMinutes(start)}") }
                OutlinedButton(onClick = {
                    pickTime(context, end) { end = it; store.dayEndMinutes = it; onChanged() }
                }, modifier = Modifier.weight(1f)) { Text("Ends ${Progress.formatMinutes(end)}") }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Evening watering reminder", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Only if you haven't checked in that day",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = reminderOn, onCheckedChange = { on ->
                    reminderOn = on; store.reminderEnabled = on
                    Reminder.schedule(context.applicationContext)
                    if (on && !hasNotifyPermission(context)) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
            if (reminderOn) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        pickTime(context, reminderAt) {
                            reminderAt = it; store.reminderMinutes = it
                            Reminder.schedule(context.applicationContext)
                        }
                    }, modifier = Modifier.weight(1f)) { Text("🔔 At ${Progress.formatMinutes(reminderAt)}") }
                    TextButton(onClick = {
                        if (hasNotifyPermission(context)) Reminder.show(context.applicationContext)
                        else notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }) { Text("Send a test") }
                }
            }

            Text("Birthday (for Life Weeks)", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = {
                val initial = birth ?: LocalDate.of(2000, 1, 1)
                DatePickerDialog(context, { _, y, m, d ->
                    val picked = LocalDate.of(y, m + 1, d)
                    birth = picked; store.birthDate = picked; onChanged()
                }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
                    datePicker.maxDate = System.currentTimeMillis()
                }.show()
            }, modifier = Modifier.fillMaxWidth()) {
                Text(birth?.let { "🎂 ${it.format(DateTimeFormatter.ofPattern("d MMM yyyy"))} · ${"%,d".format(LifeWeeks.of(it).weeks)} weeks lived" } ?: "Set your birthday")
            }

            Text("Ring colors", style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                RingTheme.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = theme == t,
                        onClick = { theme = t; store.ringTheme = t; onChanged() },
                        shape = SegmentedButtonDefaults.itemShape(i, RingTheme.entries.size),
                        icon = {},
                    ) { Text(t.label, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                }
            }

            Text("Habits", style = MaterialTheme.typography.titleSmall)
            habits.forEachIndexed { i, h ->
                OutlinedTextField(
                    value = h,
                    onValueChange = { v -> habits = habits.toMutableList().also { it[i] = v.take(16) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(onClick = {
                store.setHabitNames(habits); onChanged()
                Toast.makeText(context, "Habits saved", Toast.LENGTH_SHORT).show()
            }) { Text("Save habits") }
        }
    }
}

internal fun hasNotifyPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

internal fun pickTime(context: Context, minutes: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(
        context,
        { _, h, m -> onPicked(h * 60 + m) },
        (minutes / 60) % 24, minutes % 60,
        DateFormat.is24HourFormat(context),
    ).show()
}

@Composable
private fun AddWidgetsCard() {
    val context = LocalContext.current
    fun pin(cls: Class<*>) {
        if (!WidgetUpdater.requestPin(context, cls)) {
            Toast.makeText(context, "Long-press your home screen → Widgets → Widget Garden", Toast.LENGTH_LONG).show()
        }
    }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add to home screen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { pin(RingWidgetProvider::class.java) }, modifier = Modifier.weight(1f)) { Text("Day Rings") }
                FilledTonalButton(onClick = { pin(PlantWidgetProvider::class.java) }, modifier = Modifier.weight(1f)) { Text("Mood Plant") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { pin(FocusWidgetProvider::class.java) }, modifier = Modifier.weight(1f)) { Text("Focus Bloom") }
                FilledTonalButton(onClick = { pin(OneThingWidgetProvider::class.java) }, modifier = Modifier.weight(1f)) { Text("One Thing") }
            }
            FilledTonalButton(onClick = { pin(LifeWidgetProvider::class.java) }, modifier = Modifier.fillMaxWidth()) { Text("Life Weeks (2×1)") }
        }
    }
}

/** Settings: reminders, your day, birthday, ring colours, habits, and widgets. */
@Composable
fun SettingsScreen(app: AppModel, padding: PaddingValues) {
    TabPage(padding, "Settings") {
        item { AddWidgetsCard() }
        item { SettingsCard(app.store) { app.onChanged(false) } }
    }
}
