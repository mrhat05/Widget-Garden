@file:OptIn(ExperimentalLayoutApi::class)

package dev.widgetgarden.ui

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.widgetgarden.data.GardenSnapshot
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.data.MOODS
import dev.widgetgarden.data.STAGE_NAMES
import dev.widgetgarden.render.PlantLook
import dev.widgetgarden.render.PlantRenderer
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalContext
import dev.widgetgarden.screen.ScreenTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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
        Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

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

/** Today: the daily loop. Pick your one thing, check in, watch the plant grow. */
@Composable
fun TodayScreen(app: AppModel, padding: PaddingValues) {
    val context = LocalContext.current
    val snap = remember(app.version) { app.store.snapshot() }
    // The plant droops for screen time too, just like the widget.
    val screenNow = remember(snap) { ScreenTime.today(context, app.store) }
    val plantSnap = remember(snap, screenNow) { snap.copy(health = maxOf(snap.health, screenNow.health)) }
    // When screen time is the reason the plant looks sad, say so instead of "check in".
    val plantMessage = when {
        screenNow.health > snap.health && screenNow.over -> "Too much scrolling 📱 ${screenNow.minutes}/${screenNow.limitMinutes} min"
        screenNow.health > snap.health -> "Getting close 📱 ${screenNow.minutes}/${screenNow.limitMinutes} min"
        else -> snap.healthMessage
    }
    TabPage(padding) {
        item { Header() }
        item { OneThingCard(app.store, app.version, app.onChanged) }
        item { PlantCard(plantSnap, plantMessage, app.celebrateKey) }
        item { CheckInCard(app.store, snap, app.onChanged) }
    }
}
