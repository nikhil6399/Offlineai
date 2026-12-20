package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private data class TeachCmdOption(
    val code: String,
    val label: String,
    val paramHint: String? = null,
    val defaultParam: String = "",
)

private val teachOptions = listOf(
    TeachCmdOption("TORCH_ON", "Torch ON"),
    TeachCmdOption("TORCH_OFF", "Torch OFF"),
    TeachCmdOption("BRIGHTNESS", "Brightness", "Level % (e.g. 25)", "30"),
    TeachCmdOption("VOLUME", "Volume", "Level % (e.g. 70)", "60"),
    TeachCmdOption("ALARM", "Alarm", "Time HH:MM (e.g. 07:00)", "07:00"),
    TeachCmdOption("TIMER", "Timer", "Seconds (e.g. 300)", "300"),
    TeachCmdOption("OPEN_APP", "Open App", "App name (e.g. whatsapp)", "whatsapp"),
    TeachCmdOption("YOUTUBE_SEARCH", "YouTube", "Search / Song", "hindi songs"),
    TeachCmdOption("MAPS_SEARCH", "Maps", "Place / Route", "hospital"),
    TeachCmdOption("CALL", "Call / Dial", "Number or Name", ""),
    TeachCmdOption("WIFI_SETTINGS", "Wi-Fi Panel"),
    TeachCmdOption("BLUETOOTH_SETTINGS", "Bluetooth"),
    TeachCmdOption("MACRO_NIGHT", "Night Mode"),
    TeachCmdOption("MACRO_STUDY", "Study Mode"),
    TeachCmdOption("BATTERY_STATUS", "Battery Info"),
)

@Composable
fun TeachDialog(
    initialPhrase: String,
    onDismiss: () -> Unit,
    onSave: (phrase: String, cmdCode: String, paramValue: String) -> Unit,
    modifier: Modifier = Modifier,
    initialCmdCode: String? = null,
) {
    var phrase by remember(initialPhrase) { mutableStateOf(initialPhrase) }
    var selectedCmd by remember(initialCmdCode) {
        mutableStateOf(
            teachOptions.firstOrNull { it.code == initialCmdCode }?.code ?: "TORCH_ON"
        )
    }
    val selectedOption = remember(selectedCmd) {
        teachOptions.firstOrNull { it.code == selectedCmd } ?: teachOptions.first()
    }
    var paramValue by remember(selectedCmd) { mutableStateOf(selectedOption.defaultParam) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag("teach_dialog"),
        title = {
            Text(
                text = "Teach Offline Brain",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Galat sune gaye word ya apne custom phrase ka sahi kaam sikhayein — phone hamesha bina internet ke yaad rakhega.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text("Jab main bolun / suna jaye") },
                    placeholder = { Text("e.g. \"batti jala do\"") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teach_phrase_input"),
                )
                Text(
                    text = "Toh yeh action karein:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                teachOptions.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowItems.forEach { option ->
                            FilterChip(
                                selected = selectedCmd == option.code,
                                onClick = { selectedCmd = option.code },
                                label = {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("teach_cmd_${option.code.lowercase()}"),
                            )
                        }
                        if (rowItems.size < 3) {
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (selectedOption.paramHint != null) {
                    OutlinedTextField(
                        value = paramValue,
                        onValueChange = { paramValue = it },
                        label = { Text(selectedOption.paramHint) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("teach_param_input"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = phrase.trim().length >= 2,
                onClick = { onSave(phrase.trim(), selectedCmd, paramValue.trim()) },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("teach_save_button"),
            ) {
                Text("Save & Train")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp),
            ) {
                Text("Cancel")
            }
        },
    )
}
