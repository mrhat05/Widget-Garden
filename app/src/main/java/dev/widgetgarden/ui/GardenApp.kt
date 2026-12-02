@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package dev.widgetgarden.ui

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.core.content.ContextCompat
import dev.widgetgarden.reminder.Reminder
import dev.widgetgarden.screen.ScreenTime
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.widgetgarden.data.GardenSnapshot
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.data.MOODS
import dev.widgetgarden.data.RingTheme
import dev.widgetgarden.data.STAGE_NAMES
import dev.widgetgarden.render.PlantLook
import dev.widgetgarden.render.PlantRenderer
import dev.widgetgarden.render.RingRenderer
import dev.widgetgarden.render.ringColors
import dev.widgetgarden.time.LifeWeeks
import dev.widgetgarden.time.Progress
import dev.widgetgarden.widget.LifeWidgetProvider
import dev.widgetgarden.widget.PlantWidgetProvider
import dev.widgetgarden.widget.RingWidgetProvider
import dev.widgetgarden.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.ZonedDateTime
import kotlin.random.Random

@Composable
fun GardenApp() {
    val context = LocalContext.current
    val store = remember { GardenStore(context) }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var celebrateKey by remember { mutableIntStateOf(0) }

    // Widgets can change data while we're away; refresh whenever the app comes back.
    LifecycleResumeEffect(Unit) {
        version++
        onPauseOrDispose { }
    }

    val snap = remember(version) { store.snapshot() }
    // The plant in the app droops for screen time too, just like the widget.
    val screenNow = remember(snap) { ScreenTime.today(context, store) }
    val plantSnap = remember(snap, screenNow) { snap.copy(health = maxOf(snap.health, screenNow.health)) }
    // When screen time is the reason the plant looks sad, say so instead of "check in".
    val plantMessage = when {
        screenNow.health > snap.health && screenNow.over -> "Too much scrolling 📱 ${screenNow.minutes}/${screenNow.limitMinutes} min"
        screenNow.health > snap.health -> "Getting close 📱 ${screenNow.minutes}/${screenNow.limitMinutes} min"
        else -> snap.healthMessage
    }
    val onChanged: (Boolean) -> Unit = { celebrate ->
        if (celebrate) celebrateKey++
        version++
        scope.launch(Dispatchers.Default) {
            val app = context.applicationContext
            WidgetUpdater.updateAll(app)
            val now = store.snapshot()
            if (now.todayMood != 0 || now.todayHabits != 0) Reminder.cancel(app)
        }
    }

    // Keep the evening reminder scheduled, and ask for notification permission once.
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        Reminder.schedule(context.applicationContext)
        if (store.reminderEnabled && !hasNotifyPermission(context)) {
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.surface) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header() }
            item { RingCard(store, snap, version) }
            item { PlantCard(plantSnap, plantMessage, celebrateKey) }
            item { ScreenTimeCard(store, version) { onChanged(false) } }
            item { CheckInCard(store, snap, onChanged) }
            item { MoodCalendarCard(snap) }
            item { SettingsCard(store) { onChanged(false) } }
            item { AddWidgetsCard() }
        }
    }
}

@Composable
private fun Header() {
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
    }
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(greeting, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Your day at a glance", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------ rings

@Composable
private fun RingCard(store: GardenStore, snap: GardenSnapshot, version: Int) {
    val context = LocalContext.current
    val now by produceState(ZonedDateTime.now()) {
        while (true) {
            withFrameMillis { }
            value = ZonedDateTime.now()
        }
    }
    val start = remember(version) { store.dayStartMinutes }
    val end = remember(version) { store.dayEndMinutes }
    val theme = remember(version) { store.ringTheme }
    val colors = remember(version, theme) { ringColors(context, theme, snap.flowerColor) }
    val progress = Progress.compute(now, start, end)

    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1600, easing = FastOutSlowInEasing)) }
    val accent = MaterialTheme.colorScheme.primary.toArgb()

    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val k = intro.value
                    val fr = FloatArray(4) { progress.fractions[it] * k }
                    val t = now.toLocalTime()
                    val sec = (t.second + t.nano / 1e9f) * 6f
                    val min = (t.minute + t.second / 60f) * 6f
                    drawIntoCanvas {
                        RingRenderer.draw(it.nativeCanvas, size.minDimension, fr, colors, colors[0][1], min, sec, accent)
                    }
                }
                Text(
                    "${(progress.day * 100 * intro.value).toInt()}%",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    Progress.formatRemaining(progress.countdownTarget - System.currentTimeMillis(), withSeconds = true),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (progress.inWindow) "left today" else "until your day starts",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                val labels = listOf("Today", "Week", progress.monthLabel, progress.yearLabel)
                labels.forEachIndexed { i, label ->
                    LegendRow(Color(colors[i][0]), Color(colors[i][1]), label, progress.fractions[i], decimals = if (i == 3) 3 else 1)
                }
            }
        }
    }
}

@Composable
private fun LegendRow(c0: Color, c1: Color, label: String, fraction: Float, decimals: Int) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(Brush.linearGradient(listOf(c0, c1)), CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Text("%.${decimals}f%%".format(fraction * 100), style = MaterialTheme.typography.labelLarge)
    }
}

// ------------------------------------------------------------------ plant

@Composable
private fun PlantCard(snap: GardenSnapshot, message: String, celebrateKey: Int) {
    val sway by rememberInfiniteTransition(label = "sway").animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sway",
    )
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200)); blink = true; delay(140); blink = false
        }
    }

    val party = remember { Animatable(0f) }
    var celebrating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun party(loops: Float) {
        celebrating = true
        party.snapTo(0f)
        party.animateTo(loops, tween((loops * 800).toInt(), easing = LinearEasing))
        celebrating = false
    }
    LaunchedEffect(celebrateKey) { if (celebrateKey > 0) party(3f) }

    val growth by animateFloatAsState(snap.stageProgress, tween(900), label = "growth")

    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(
                Modifier
                    .size(150.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        scope.launch { party(2f) }
                    }
            ) {
                val look = PlantLook(
                    stage = snap.stage, health = snap.health, mood = snap.todayMood, flowerColor = snap.flowerColor,
                    sway = if (snap.health == 2) sway * 0.4f else sway,
                    blink = blink, celebrating = celebrating, phase = party.value % 1f,
                )
                drawIntoCanvas { PlantRenderer.draw(it.nativeCanvas, size.minDimension, look) }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(snap.stageName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { growth },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (snap.pointsToNext > 0) "${snap.pointsToNext} pts to ${STAGE_NAMES[snap.stage + 1]}" else "Fully grown 🌸",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (snap.streak > 0) "🔥 ${snap.streak}-day streak" else "Check in to start a streak",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text("Tap me!", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// ------------------------------------------------------------------ check-in

@Composable
private fun CheckInCard(store: GardenStore, snap: GardenSnapshot, onChanged: (Boolean) -> Unit) {
    val names = remember(snap) { store.habitNames() }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("How are you feeling?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MOODS.forEach { mood ->
                    val selected = snap.todayMood == mood.value
                    val scale by animateFloatAsState(
                        if (selected) 1.25f else 1f, spring(dampingRatio = 0.4f, stiffness = 380f), label = "mood",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                store.setMood(snap.today, if (selected) 0 else mood.value)
                                onChanged(!selected)
                            }
                            .padding(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(46.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .background(if (selected) Color(mood.color).copy(alpha = 0.35f) else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text(mood.emoji, fontSize = 26.sp) }
                        Text(mood.label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Today's habits", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEachIndexed { i, name ->
                    val done = snap.todayHabits and (1 shl i) != 0
                    FilterChip(
                        selected = done,
                        onClick = { onChanged(store.toggleHabit(snap.today, i)) },
                        label = { Text(name) },
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ calendar

@Composable
private fun MoodCalendarCard(snap: GardenSnapshot) {
    val days = remember(snap) { (34 downTo 0).map { snap.today.minusDays(it.toLong()) } }
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val todayBorder = MaterialTheme.colorScheme.primary
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Last 5 weeks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            days.chunked(7).forEachIndexed { row, week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEachIndexed { col, date ->
                        val index = row * 7 + col
                        val appear = remember { Animatable(0f) }
                        LaunchedEffect(Unit) {
                            delay(index * 18L)
                            appear.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f))
                        }
                        val mood = snap.moodHistory[date] ?: 0
                        val color = MOODS.firstOrNull { it.value == mood }?.let { Color(it.color) } ?: empty
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .padding(3.dp)
                                .graphicsLayer { scaleX = appear.value; scaleY = appear.value }
                                .clip(RoundedCornerShape(8.dp))
                                .background(color)
                                .then(if (date == snap.today) Modifier.border(2.dp, todayBorder, RoundedCornerShape(8.dp)) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mood == 0) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                MOODS.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(Color(m.color), CircleShape))
                        Spacer(Modifier.width(3.dp))
                        Text(m.emoji, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ settings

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
            Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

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

private fun hasNotifyPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun pickTime(context: Context, minutes: Int, onPicked: (Int) -> Unit) {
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
            FilledTonalButton(onClick = { pin(LifeWidgetProvider::class.java) }, modifier = Modifier.fillMaxWidth()) { Text("Life Weeks (2×1)") }
        }
    }
}
