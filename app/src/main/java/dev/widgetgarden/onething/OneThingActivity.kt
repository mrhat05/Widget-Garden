package dev.widgetgarden.onething

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import dev.widgetgarden.data.GardenStore
import dev.widgetgarden.ui.GardenTheme
import dev.widgetgarden.widget.WidgetUpdater
import java.time.LocalDate

/** Floating quick-entry dialog, opened from the widget or the morning notification. */
class OneThingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = GardenStore(this)
        val current = store.oneThing(LocalDate.now()).orEmpty()

        setContent {
            GardenTheme {
                var value by remember { mutableStateOf(TextFieldValue(current, TextRange(current.length))) }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                fun save() {
                    OneThing.set(this, value.text)
                    WidgetUpdater.updateAll(applicationContext)
                    finish()
                }
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("☀️ Today's one thing") },
                    text = {
                        Column {
                            Text(
                                "If you only got one thing done today, what should it be?",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it.copy(text = it.text.take(MAX_LEN)) },
                                placeholder = { Text("e.g. Finish the chapter 3 notes") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { save() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                        }
                    },
                    confirmButton = { TextButton(onClick = { save() }) { Text("Save") } },
                    dismissButton = { TextButton(onClick = { finish() }) { Text("Cancel") } },
                )
            }
        }
    }

    companion object {
        const val MAX_LEN = 60
    }
}
