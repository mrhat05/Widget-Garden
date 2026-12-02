package dev.widgetgarden.ui

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.widgetgarden.data.GardenSnapshot
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.data.MOODS
import dev.widgetgarden.insights.Insight
import dev.widgetgarden.insights.Insights
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.PaddingValues

@Composable
fun InsightsCard(store: GardenStore, version: Int) {
    val context = LocalContext.current
    val report = remember(version) { Insights.compute(store) }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("🔍 Mood insights", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            if (!report.unlocked) {
                val need = Insights.MIN_MOOD_DAYS
                Text(
                    "Log your mood on $need days and I'll show you what actually makes you feel good: which habits lift you, and what drags you down.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                LinearProgressIndicator(
                    progress = { report.moodDays / need.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Text("${report.moodDays}/$need days logged", style = MaterialTheme.typography.labelMedium)
                return@Column
            }

            report.weekTrend?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            report.bestWeekday?.let {
                Text(
                    "Best days: ${Insights.weekdayName(it)} (%.1f)".format(report.bestWeekdayAvg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (report.insights.isEmpty()) {
                Text(
                    "No clear patterns yet across ${report.moodDays} days. Keep logging habits and moods; patterns usually show up after 2–3 weeks.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                report.insights.take(4).forEachIndexed { i, insight -> InsightRow(insight, i) }
            }

            TextButton(onClick = {
                if (!Insights.show(context, report)) Toast.makeText(context, "Allow notifications to get the weekly summary", Toast.LENGTH_SHORT).show()
            }) { Text("Preview Sunday summary") }
        }
    }
}

@Composable
private fun InsightRow(insight: Insight, index: Int) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(120L * index); shown = true }
    val good = insight.positive
    val accent = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    val withW by animateFloatAsState(if (shown) insight.withAvg / 5f else 0f, tween(900, easing = FastOutSlowInEasing), label = "with")
    val withoutW by animateFloatAsState(if (shown) insight.withoutAvg / 5f else 0f, tween(900, easing = FastOutSlowInEasing), label = "without")

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(insight.headline, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Bar("With", withW, insight.withAvg, accent, insight.withDays)
        Bar("Without", withoutW, insight.withoutAvg, MaterialTheme.colorScheme.outline, insight.withoutDays)
        Text(
            "%s%.1f mood".format(if (good) "+" else "−", kotlin.math.abs(insight.delta)),
            style = MaterialTheme.typography.labelMedium,
            color = accent,
        )
    }
}

@Composable
private fun Bar(label: String, fraction: Float, value: Float, color: Color, days: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(52.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            Modifier
                .weight(1f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(RoundedCornerShape(6.dp)).background(color))
        }
        Text(
            "%.1f · %dd".format(value, days),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(64.dp).padding(start = 8.dp),
        )
    }
}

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

/** Insights: what lifts your mood, and your mood history. */
@Composable
fun InsightsScreen(app: AppModel, padding: PaddingValues) {
    val snap = remember(app.version) { app.store.snapshot() }
    TabPage(padding, "Insights", "What actually makes you feel good") {
        item { InsightsCard(app.store, app.version) }
        item { MoodCalendarCard(snap) }
    }
}
