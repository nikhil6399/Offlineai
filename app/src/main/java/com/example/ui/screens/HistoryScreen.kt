package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CommandLogEntity
import com.example.data.local.LearnedPatternEntity
import com.example.data.prefs.VaniSettings
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.JsonPayloadBadge
import com.example.ui.components.OfflineBrainCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.VaniCard
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.OutlinedButton
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.ThemeMode
import com.example.wakeword.WakeWordStatusSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    logs: List<CommandLogEntity>,
    settings: VaniSettings,
    wakeWordStatus: WakeWordStatusSnapshot,
    batteryOptimizationIgnored: Boolean,
    onRerunCommand: (String) -> Unit,
    onDeleteLog: (Long) -> Unit,
    onClearAllLogs: () -> Unit,
    onAutoListenChange: (Boolean) -> Unit,
    onAutoOpenAppsChange: (Boolean) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onTtsRateChange: (Float) -> Unit,
    onLanguageChange: (String) -> Unit,
    onShowJsonChange: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onWakeSensitivityChange: (Float) -> Unit,
    onAutoResumeWakeChange: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier,
    learnedPatterns: List<LearnedPatternEntity> = emptyList(),
    tokenWeightsCount: Int = 0,
    onTeachPattern: (String, String?) -> Unit = { _, _ -> },
    onDeleteLearnedPattern: (Long) -> Unit = {},
) {
    var filter by remember { mutableStateOf("ALL") }
    var showClearDialog by remember { mutableStateOf(false) }

    val filteredLogs = remember(logs, filter) {
        when (filter) {
            "EXECUTED" -> logs.filter { it.status == "EXECUTED" }
            "CHAT" -> logs.filter { it.status == "CHAT" }
            "INFO" -> logs.filter { it.status == "INFO" || it.status == "NEEDS_PERMISSION" }
            else -> logs
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Settings Section
            item {
                SectionHeader(
                    title = "Assistant Settings",
                    subtitle = "No login, no cloud tracking — sab settings phone par local save hoti hain",
                )
            }

            item {
                VaniCard {
                    SettingSwitchRow(
                        title = "Auto-listen on launch",
                        subtitle = "App khulte hi seedha microphone sunna shuru kare",
                        checked = settings.autoListenOnOpen,
                        onCheckedChange = onAutoListenChange,
                        testTag = "switch_auto_listen",
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Auto-open apps & alarms",
                        subtitle = "Command milte hi app ya alarm directly launch kare",
                        checked = settings.autoOpenApps,
                        onCheckedChange = onAutoOpenAppsChange,
                        testTag = "switch_auto_open",
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Voice replies (TTS)",
                        subtitle = "Jawab bolkar sunaye (Piper/Tuned Indian voice)",
                        checked = settings.ttsEnabled,
                        onCheckedChange = onTtsEnabledChange,
                        testTag = "switch_tts_enabled",
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Show JSON intent mode",
                        subtitle = "Har command ka parsed JSON payload dikhaye",
                        checked = settings.showJsonPreview,
                        onCheckedChange = onShowJsonChange,
                        testTag = "switch_show_json",
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Voice speed", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = String.format(Locale.ROOT, "%.2fx", settings.ttsSpeechRate),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = settings.ttsSpeechRate,
                        onValueChange = onTtsRateChange,
                        valueRange = 0.7f..1.35f,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Recognition Language", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.languageMode == "hi-IN",
                            onClick = { onLanguageChange("hi-IN") },
                            label = { Text("Hindi / Hinglish") },
                        )
                        FilterChip(
                            selected = settings.languageMode == "en-IN",
                            onClick = { onLanguageChange("en-IN") },
                            label = { Text("English (IN)") },
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = {
                                    Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Hello TARA Wake-Word",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingSwitchRow(
                        title = "Auto-resume after reply",
                        subtitle = "Jawab dene ke baad wake-word phir se chalu kare",
                        checked = settings.autoResumeWakeAfterReply,
                        onCheckedChange = onAutoResumeWakeChange,
                        testTag = "switch_wake_auto_resume",
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Detection sensitivity", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${(settings.wakeWordSensitivity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Slider(
                        value = settings.wakeWordSensitivity,
                        onValueChange = onWakeSensitivityChange,
                        valueRange = 0.1f..1.0f,
                        modifier = Modifier.testTag("wake_sensitivity_slider"),
                    )
                    Text(
                        text = "Engine: ${wakeWordStatus.engineMode.label} • Voice cmds: \"stop listening\" / \"resume listening\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("battery_optimization_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatterySaver,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (batteryOptimizationIgnored) {
                                "Battery unrestricted ✓ (Tap to manage)"
                            } else {
                                "Manage Battery Optimization for Lock-Screen"
                            }
                        )
                    }
                }
            }

            // Offline Self-Learning Brain Card
            item {
                OfflineBrainCard(
                    patterns = learnedPatterns,
                    tokenWeightsCount = tokenWeightsCount,
                    onTeachNewClick = { onTeachPattern("", null) },
                    onDeletePattern = onDeleteLearnedPattern,
                )
            }

            // History Header & Clear button
            item {
                SectionHeader(
                    title = "Command History (${filteredLogs.size})",
                    subtitle = "Tap replay to execute any past Hinglish command again",
                    trailing = {
                        if (logs.isNotEmpty()) {
                            IconButton(
                                onClick = { showClearDialog = true },
                                modifier = Modifier.testTag("clear_history_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = stringResource(R.string.cd_clear_history),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    },
                )
            }

            // Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("ALL" to "All", "EXECUTED" to "Actions", "CHAT" to "Chat", "INFO" to "Device Info").forEach { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label) },
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }
            }

            if (filteredLogs.isEmpty()) {
                item {
                    EmptyStateBanner(
                        icon = Icons.Rounded.History,
                        title = "Abhi koi command log nahi hai",
                        message = "Voice tab par mic dabakar ya text likhkar pehla Hinglish command chalayein.",
                    )
                }
            } else {
                items(filteredLogs, key = { it.id }) { log ->
                    HistoryLogCard(
                        log = log,
                        showJson = settings.showJsonPreview,
                        onRerun = { onRerunCommand(log.rawText) },
                        onTeach = {
                            onTeachPattern(
                                log.rawText,
                                log.cmdCode.takeIf { it != "AI_QUERY" && it != "CHAT" && it != "MULTI_STEP" },
                            )
                        },
                        onDelete = { onDeleteLog(log.id) },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Saari history clear karein?") },
            text = { Text("Yeh phone par saved command logs ko hata dega.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllLogs()
                        showClearDialog = false
                    },
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun HistoryLogCard(
    log: CommandLogEntity,
    showJson: Boolean,
    onRerun: () -> Unit,
    onTeach: () -> Unit,
    onDelete: () -> Unit,
) {
    val badgeColor = when (log.status) {
        "EXECUTED" -> StatusSuccess
        "NEEDS_PERMISSION" -> StatusWarning
        "ERROR" -> MaterialTheme.colorScheme.error
        "INFO" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    val timeText = remember(log.timestampMs) {
        SimpleDateFormat("hh:mm a • dd MMM", Locale.getDefault()).format(Date(log.timestampMs))
    }

    VaniCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(label = log.cmdCode, accentColor = badgeColor)
                Text(
                    text = "${log.latencyMs}ms • ${log.source}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "\"${log.rawText}\"",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = log.replyText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (showJson) {
            Spacer(modifier = Modifier.height(8.dp))
            JsonPayloadBadge(json = log.jsonPayload)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onTeach) {
                Icon(
                    imageVector = Icons.Rounded.School,
                    contentDescription = "Teach or fix this command",
                    tint = MaterialTheme.colorScheme.secondary,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onRerun) {
                Icon(
                    imageVector = Icons.Rounded.Replay,
                    contentDescription = stringResource(R.string.cd_rerun_command),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_item),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
