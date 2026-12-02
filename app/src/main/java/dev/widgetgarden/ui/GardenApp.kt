package dev.widgetgarden.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.onething.OneThing
import dev.widgetgarden.reminder.Reminder
import dev.widgetgarden.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The app's sections. Add a new feature by adding a tab here and a screen in its own file. */
enum class Tab(val label: String, val emoji: String) {
    Today("Today", "☀️"),
    Focus("Focus", "🎯"),
    Insights("Insights", "🔍"),
    Screen("Screen", "📱"),
    Settings("Settings", "⚙️"),
}

/** Shared state every screen gets: the store, a refresh counter, and a change callback. */
class AppModel(
    val store: GardenStore,
    /** Bumps whenever data changes; screens `remember(version)` what they read. */
    val version: Int,
    /** Bumps when the plant should celebrate. */
    val celebrateKey: Int,
    /** Call after changing data; `true` makes the plant celebrate. Refreshes the widgets too. */
    val onChanged: (Boolean) -> Unit,
)

@Composable
fun GardenApp(requestedTab: Tab?, onTabHandled: () -> Unit) {
    val context = LocalContext.current
    val store = remember { GardenStore(context) }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var celebrateKey by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableStateOf(Tab.Today) }

    // Widgets can change data while we're away; refresh whenever the app comes back.
    LifecycleResumeEffect(Unit) {
        version++
        onPauseOrDispose { }
    }

    // A notification can ask for a specific tab (e.g. the focus timer opens Focus).
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) { tab = requestedTab; onTabHandled() }
    }
    BackHandler(enabled = tab != Tab.Today) { tab = Tab.Today }

    val onChanged: (Boolean) -> Unit = { celebrate ->
        if (celebrate) celebrateKey++
        version++
        scope.launch(Dispatchers.Default) {
            val app = context.applicationContext
            WidgetUpdater.updateAll(app)
            val now = store.snapshot()
            if (now.todayMood != 0 || now.todayHabits != 0 || now.todayFocus > 0 || now.todayOneThingDone) Reminder.cancel(app)
        }
    }

    // Keep the daily alarms scheduled, and ask for notification permission once.
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        Reminder.schedule(context.applicationContext)
        OneThing.schedule(context.applicationContext)
        if (store.reminderEnabled && !hasNotifyPermission(context)) {
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val app = AppModel(store, version, celebrateKey, onChanged)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = { BottomTabs(tab) { tab = it } },
    ) { padding ->
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 * dir }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { -it / 12 * dir })
            },
            label = "tab",
        ) { current ->
            when (current) {
                Tab.Today -> TodayScreen(app, padding)
                Tab.Focus -> FocusScreen(app, padding)
                Tab.Insights -> InsightsScreen(app, padding)
                Tab.Screen -> ScreenTimeScreen(app, padding)
                Tab.Settings -> SettingsScreen(app, padding)
            }
        }
    }
}

@Composable
private fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar {
        Tab.entries.forEach { t ->
            val on = t == selected
            val scale by animateFloatAsState(if (on) 1.18f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "tabIcon")
            NavigationBarItem(
                selected = on,
                onClick = { onSelect(t) },
                icon = {
                    Text(
                        t.emoji,
                        fontSize = 20.sp,
                        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (on) 1f else 0.7f },
                    )
                },
                label = { Text(t.label, maxLines = 1) },
            )
        }
    }
}

/** A scrolling page of cards with an optional big title: the layout every tab uses. */
@Composable
fun TabPage(
    padding: PaddingValues,
    title: String? = null,
    subtitle: String? = null,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = padding.calculateTopPadding() + 12.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (title != null) item { PageTitle(title, subtitle) }
        content()
    }
}

@Composable
fun PageTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
