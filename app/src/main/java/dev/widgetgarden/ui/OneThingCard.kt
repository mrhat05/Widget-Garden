package dev.widgetgarden.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.onething.OneThing
import dev.widgetgarden.onething.OneThingActivity
import dev.widgetgarden.time.Progress
import java.time.LocalDate

@Composable
fun OneThingCard(store: GardenStore, version: Int, onChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val today = LocalDate.now()
    val saved = remember(version) { store.oneThing(today) }
    val done = remember(version) { store.oneThingDone(today) }
    var editing by remember(version) { mutableStateOf(saved == null) }
    var draft by remember(version) { mutableStateOf(saved.orEmpty()) }
    var promptOn by remember { mutableStateOf(store.oneThingPromptEnabled) }
    var promptAt by remember { mutableIntStateOf(store.oneThingPromptMinutes) }

    fun save() {
        OneThing.set(context, draft)
        focusManager.clearFocus()
        editing = false
        onChanged(false)
    }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("☀️ Today's one thing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "The one task that matters most · +${GardenStore.ONE_THING_POINTS} growth",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedContent(editing || saved == null, label = "one") { edit ->
                if (edit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(OneThingActivity.MAX_LEN) },
                            placeholder = { Text("What matters most today?") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (draft.isNotBlank()) save() }),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { save() }, enabled = draft.isNotBlank()) { Text("Lock in") }
                    }
                } else {
                    val check by animateFloatAsState(
                        if (done) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 400f), label = "check",
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .graphicsLayer { val s = 1f + 0.25f * check * (1f - check) * 4f; scaleX = s; scaleY = s }
                                .clip(CircleShape)
                                .background(if (done) MaterialTheme.colorScheme.primary else Color.Transparent)
                                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .clickable {
                                    val nowDone = OneThing.toggle(context)
                                    onChanged(nowDone)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (done) Text("✓", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                saved.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                textDecoration = if (done) TextDecoration.LineThrough else null,
                                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                if (done) "Done! Your plant got +${GardenStore.ONE_THING_POINTS} 🌱" else "Tap the circle when it's done",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { draft = saved.orEmpty(); editing = true }) { Text("Edit") }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Morning prompt", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (promptOn) {
                    TextButton(onClick = {
                        pickTime(context, promptAt) {
                            promptAt = it; store.oneThingPromptMinutes = it; OneThing.schedule(context.applicationContext)
                        }
                    }) { Text("⏰ ${Progress.formatMinutes(promptAt)}") }
                }
                Switch(checked = promptOn, onCheckedChange = {
                    promptOn = it; store.oneThingPromptEnabled = it; OneThing.schedule(context.applicationContext)
                })
            }
        }
    }
}
