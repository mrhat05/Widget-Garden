package dev.widgetgarden

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.widgetgarden.ui.GardenApp
import dev.widgetgarden.ui.GardenTheme
import dev.widgetgarden.ui.Tab

class MainActivity : ComponentActivity() {
    /** Tab a notification or widget asked us to open; cleared once shown. */
    private var requestedTab by mutableStateOf<Tab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedTab = tabFrom(intent)
        setContent {
            GardenTheme {
                GardenApp(requestedTab) {
                    requestedTab = null
                    intent.removeExtra(EXTRA_TAB) // don't jump again after rotation
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTab = tabFrom(intent)
    }

    private fun tabFrom(intent: Intent?): Tab? =
        intent?.getStringExtra(EXTRA_TAB)?.let { name -> Tab.entries.firstOrNull { it.name == name } }

    companion object {
        private const val EXTRA_TAB = "tab"

        /** Opens the app on [tab]. Used by notifications and widgets. */
        fun intent(context: Context, tab: Tab = Tab.Today): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_TAB, tab.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
