package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.CommandExecutionResult
import com.example.core.DeviceHardwareSnapshot
import com.example.core.ExecutionStatus
import com.example.core.VoiceState
import com.example.data.prefs.VaniSettings
import com.example.ui.components.AudioWaveformBars
import com.example.ui.components.JsonPayloadBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.VaniCard
import com.example.ui.components.VoiceOrbButton
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.wakeword.WakeWordEngineMode
import com.example.wakeword.WakeWordState
import com.example.wakeword.WakeWordStatusSnapshot
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import java.util.Locale

private data class QuickChip(
    val label: String,
    val command: String,
    val icon: ImageVector,
)

@Composable
fun VoiceHomeScreen(
    hardware: DeviceHardwareSnapshot,
    settings: VaniSettings,
    voiceState: VoiceState,
    rmsLevel: Float,
    partialText: String,
    activeVoiceName: String,
    lastInputText: String,
    lastResult: CommandExecutionResult?,
    torchEnabled: Boolean,
    hasAudioPermission: Boolean,
    wakeWordStatus: WakeWordStatusSnapshot,
    onMicClick: () -> Unit,
    onSubmitCommand: (String, String) -> Unit,
    onToggleTts: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenModelsTab: () -> Unit,
    onStartWakeWord: () -> Unit,
    onPauseWakeWord: () -> Unit,
    onResumeWakeWord: () -> Unit,
    onStopWakeWord: () -> Unit,
    modifier: Modifier = Modifier,
    learnedPatternsCount: Int = 0,
    onOpenBrainTab: () -> Unit = {},
    onReinforceLast: () -> Unit = {},
    onTeachCommand: (String, String?) -> Unit = { _, _ -> },
    onAlwaysOnVoiceModeChange: (Boolean) -> Unit = {},
) {
    var inputText by remember { mutableStateOf("") }
    val quickChips = remember {
        listOf(
            QuickChip("Spotify Play", "Spotify par arijit singh play karo", Icons.Rounded.MusicNote),
            QuickChip("Pause Video", "pause video", Icons.Rounded.Pause),
            QuickChip("Dial 100", "dial 100", Icons.Rounded.Call),
            QuickChip("Torch + Alarm", "toch on karo aur 7 baje alram lagao", Icons.Rounded.AutoFixHigh),
            QuickChip("5 km → miles", "5 km in miles", Icons.Rounded.Psychology),
            QuickChip("Torch on", "Bhaiya zara torch on karna", Icons.Rounded.FlashlightOn),
            QuickChip("7 AM Alarm", "Neend aa rahi hai subah 7 baje alarm lagao", Icons.Rounded.Alarm),
            QuickChip("Dim 20%", "Battery kam hai brightness ghatao", Icons.Rounded.BrightnessMedium),
            QuickChip("YouTube", "YouTube kholo", Icons.Rounded.PlayArrow),
            QuickChip("Timer 5m", "5 minute ka timer lagao", Icons.Rounded.Timer),
            QuickChip("Night Mode", "Night mode on karo", Icons.Rounded.DarkMode),
            QuickChip("Battery?", "Battery kitni hai?", Icons.Rounded.BatteryChargingFull),
            QuickChip("RAM Check", "Phone mein kitni RAM hai?", Icons.Rounded.Memory),
            QuickChip("Stop Listen", "stop listening", Icons.Rounded.Pause),
            QuickChip("Resume Listen", "resume listening", Icons.Rounded.PlayArrow),
        )
    }

    val sendInput = {
        val cmd = inputText.trim()
        if (cmd.isNotEmpty()) {
            onSubmitCommand(cmd, "TEXT")
            inputText = ""
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                    )
                )
            ),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Brand Header Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_vani_launcher_fg_1797785917745),
                            contentDescription = stringResource(R.string.cd_app_logo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = stringResource(R.string.tagline_offline),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleTts,
                        modifier = Modifier.testTag("toggle_tts_button"),
                    ) {
                        Icon(
                            imageVector = if (settings.ttsEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = stringResource(R.string.cd_toggle_tts),
                            tint = if (settings.ttsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Live Status Pills Row (Offline + RAM Tier + Torch indicator)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val ramText = String.format(Locale.ROOT, "%.1f GB RAM", hardware.totalRamGb)
                    Surface(
                        onClick = onOpenModelsTab,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.34f)),
                        modifier = Modifier.testTag("ram_status_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$ramText • ${hardware.recommendedTier.estimatedTotalMb} MB Pack",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    StatusPill(
                        label = "Offline Ready",
                        accentColor = StatusSuccess,
                        showDot = true,
                    )

                    Surface(
                        onClick = onOpenBrainTab,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)),
                        modifier = Modifier.testTag("brain_status_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Brain: $learnedPatternsCount learned",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (torchEnabled) {
                        StatusPill(
                            label = "Torch ON",
                            accentColor = MaterialTheme.colorScheme.primary,
                            icon = Icons.Rounded.FlashlightOn,
                        )
                    }
                }
            }

            // Hello TARA Offline Wake-Word Control Card
            item {
                val badgeColor = when (wakeWordStatus.state) {
                    WakeWordState.LISTENING -> StatusSuccess
                    WakeWordState.CONVERSATION_LISTENING -> MaterialTheme.colorScheme.primary
                    WakeWordState.SPEAKING, WakeWordState.TRIGGERED, WakeWordState.PAUSED_FOR_CONVERSATION -> MaterialTheme.colorScheme.secondary
                    WakeWordState.PAUSED_BY_VOICE -> StatusWarning
                    WakeWordState.ERROR -> StatusError
                    WakeWordState.INITIALIZING -> MaterialTheme.colorScheme.secondary
                    WakeWordState.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val badgeLabel = when (wakeWordStatus.state) {
                    WakeWordState.LISTENING -> "Standby • Offline"
                    WakeWordState.CONVERSATION_LISTENING -> if (wakeWordStatus.userSpeaking) "Hearing You…" else "Hands-Free Open"
                    WakeWordState.SPEAKING -> "Speaking • Muted"
                    WakeWordState.INITIALIZING -> "Starting…"
                    WakeWordState.PAUSED_BY_VOICE -> "Paused"
                    WakeWordState.PAUSED_FOR_CONVERSATION -> "In Conversation"
                    WakeWordState.TRIGGERED -> "Triggered!"
                    WakeWordState.ERROR -> "Error"
                    WakeWordState.STOPPED -> "Stopped"
                }

                VaniCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    borderColor = badgeColor.copy(alpha = if (wakeWordStatus.isServiceRunning) 0.5f else 0.25f),
                    modifier = Modifier.testTag("wake_word_control_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text(
                                    text = "Hands-Free: \"Hello TARA\"",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (wakeWordStatus.engineMode == WakeWordEngineMode.VOSK_GRAMMAR) {
                                        "Single-stream Vosk • Zero beep, continuous talk"
                                    } else {
                                        "Acoustic DSP + beep-suppressed continuous fallback"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        StatusPill(
                            label = badgeLabel,
                            accentColor = badgeColor,
                            showDot = wakeWordStatus.state == WakeWordState.LISTENING ||
                                wakeWordStatus.state == WakeWordState.CONVERSATION_LISTENING,
                        )
                    }

                    if (wakeWordStatus.isServiceRunning) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { wakeWordStatus.normalizedRms.coerceIn(0.03f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = badgeColor,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = String.format(
                                    Locale.ROOT,
                                    "Mic %.0f dB (floor %.0f dB) • local only",
                                    wakeWordStatus.liveDbLevel,
                                    wakeWordStatus.noiseFloorDb,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Hits ${wakeWordStatus.triggerCount} • Guard ${wakeWordStatus.suppressedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    if (!wakeWordStatus.errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = wakeWordStatus.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusError,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Always-On Voice Mode",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "App aur background dono mein sunta rahe jab tak aap band na karein",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.alwaysOnVoiceMode || wakeWordStatus.isServiceRunning,
                                onCheckedChange = onAlwaysOnVoiceModeChange,
                                modifier = Modifier.testTag("always_on_voice_switch"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when {
                            !wakeWordStatus.isServiceRunning -> {
                                Button(
                                    onClick = onStartWakeWord,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("start_wake_word_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_wake_word_toggle),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Start \"Hello TARA\"")
                                }
                            }
                            wakeWordStatus.state == WakeWordState.PAUSED_BY_VOICE -> {
                                Button(
                                    onClick = onResumeWakeWord,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("resume_wake_word_button"),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resume")
                                }
                                OutlinedButton(
                                    onClick = onStopWakeWord,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("stop_wake_word_button"),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                            else -> {
                                OutlinedButton(
                                    onClick = onPauseWakeWord,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pause_wake_word_button"),
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pause")
                                }
                                Button(
                                    onClick = onStopWakeWord,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("stop_wake_word_button"),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop")
                                }
                            }
                        }
                    }
                }
            }

            // Hero Audio Orb & Waveform Cockpit
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    VoiceOrbButton(
                        voiceState = voiceState,
                        rmsLevel = rmsLevel,
                        onClick = onMicClick,
                        orbSize = 204.dp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AudioWaveformBars(
                        voiceState = voiceState,
                        rmsLevel = rmsLevel,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val stateLabel = when (voiceState) {
                        VoiceState.IDLE -> stringResource(R.string.mic_hint_idle)
                        VoiceState.LISTENING -> stringResource(R.string.mic_hint_listening)
                        VoiceState.THINKING -> stringResource(R.string.mic_hint_thinking)
                        VoiceState.SPEAKING -> stringResource(R.string.mic_hint_speaking)
                    }
                    Text(
                        text = if (voiceState == VoiceState.LISTENING && partialText.isNotBlank()) {
                            "\"$partialText\""
                        } else {
                            stateLabel
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = when (voiceState) {
                            VoiceState.LISTENING -> MaterialTheme.colorScheme.secondary
                            VoiceState.SPEAKING, VoiceState.THINKING -> MaterialTheme.colorScheme.primary
                            VoiceState.IDLE -> MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (!hasAudioPermission) {
                            "Mic permission dene ke liye orb tap karein • Voice: $activeVoiceName"
                        } else {
                            "Voice: $activeVoiceName • ${settings.languageMode}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Latest Command Result & JSON Intent Card
            item {
                AnimatedVisibility(
                    visible = lastResult != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val res = lastResult ?: return@AnimatedVisibility
                    val statusColor = when (res.status) {
                        ExecutionStatus.EXECUTED -> StatusSuccess
                        ExecutionStatus.NEEDS_PERMISSION -> StatusWarning
                        ExecutionStatus.INFO -> MaterialTheme.colorScheme.secondary
                        ExecutionStatus.CHAT -> MaterialTheme.colorScheme.primary
                        ExecutionStatus.ERROR -> MaterialTheme.colorScheme.error
                    }
                    VaniCard(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        borderColor = statusColor.copy(alpha = 0.45f),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                label = res.actionTakenLabel,
                                accentColor = statusColor,
                                icon = if (res.status == ExecutionStatus.EXECUTED) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.OpenInNew,
                            )
                            Text(
                                text = "${res.latencyMs} ms • local",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (lastInputText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Aapne kaha: \"$lastInputText\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = res.replyText,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!res.correctionSummary.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            StatusPill(
                                label = "Auto-fixed: ${res.correctionSummary}",
                                accentColor = MaterialTheme.colorScheme.secondary,
                                icon = Icons.Rounded.AutoFixHigh,
                            )
                        }
                        if (res.parsed.isLearnedPrediction) {
                            Spacer(modifier = Modifier.height(6.dp))
                            StatusPill(
                                label = "Offline Brain (${res.parsed.learnedSource ?: "LEARNED"})",
                                accentColor = StatusSuccess,
                                icon = Icons.Rounded.Psychology,
                            )
                        }
                        if (res.secondarySteps.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Extra steps: ${res.secondarySteps.joinToString(" • ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        if (!res.firebaseNotice.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = res.firebaseNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (settings.showJsonPreview) {
                            Spacer(modifier = Modifier.height(10.dp))
                            JsonPayloadBadge(json = res.parsed.jsonPayload)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (res.status == ExecutionStatus.EXECUTED && !res.parsed.cmd.startsWith("WAKEWORD_")) {
                                OutlinedButton(
                                    onClick = onReinforceLast,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("reinforce_last_button"),
                                ) {
                                    Icon(Icons.Rounded.ThumbUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sahi")
                                }
                            }
                            TextButton(
                                onClick = {
                                    onTeachCommand(
                                        lastInputText,
                                        res.parsed.cmd.takeIf { it != "AI_QUERY" && it != "CHAT" },
                                    )
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("teach_last_button"),
                            ) {
                                Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Teach / Fix")
                            }
                        }
                        if (res.requestWriteSettings) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = onOpenWriteSettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("grant_write_settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("System Brightness Permission Allow Karein")
                            }
                        }
                    }
                }
            }

            // Starter hint card when no command yet
            if (lastResult == null) {
                item {
                    VaniCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text(
                            text = "Try natural Hinglish commands",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "• \"Bhaiya zara torch on karna\"\n• \"Battery kam hai brightness ghatao\"\n• \"Neend aa rahi hai 7 baje alarm lagao\"\n• \"YouTube kholo\"  •  \"5 minute ka timer\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        JsonPayloadBadge(json = """{"cmd":"ALARM","time":"07:00"}""")
                    }
                }
            }

            // Quick Hinglish Command Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Instant Commands",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickChips.forEach { chip ->
                            AssistChip(
                                onClick = { onSubmitCommand(chip.command, "CHIP") },
                                label = { Text(chip.label, style = MaterialTheme.typography.labelLarge) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = chip.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("quick_chip_${chip.label.lowercase().replace(" ", "_")}"),
                            )
                        }
                    }
                }
            }

            // Command Input Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.input_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendInput() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input_field"),
                    )
                    FilledIconButton(
                        onClick = sendInput,
                        enabled = inputText.isNotBlank(),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("send_command_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.cd_send_command),
                        )
                    }
                }
            }
        }
    }
}
