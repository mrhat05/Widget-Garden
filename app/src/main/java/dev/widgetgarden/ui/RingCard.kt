package dev.widgetgarden.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.widgetgarden.data.GardenSnapshot
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.render.RingRenderer
import dev.widgetgarden.render.ringColors
import dev.widgetgarden.time.Progress
import java.time.ZonedDateTime

@Composable
internal fun RingCard(store: GardenStore, snap: GardenSnapshot, version: Int) {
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
