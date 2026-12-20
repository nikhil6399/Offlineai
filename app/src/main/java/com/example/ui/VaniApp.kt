package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.VoiceState
import com.example.ui.components.TeachDialog
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.VoiceHomeScreen
import com.example.ui.theme.VaniTheme

private enum class VaniTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    VOICE(R.string.tab_voice, Icons.Rounded.Mic, Icons.Outlined.Mic, "nav_tab_voice"),
    ACTIONS(R.string.tab_actions, Icons.Rounded.Bolt, Icons.Outlined.Bolt, "nav_tab_actions"),
    MODELS(R.string.tab_models, Icons.Rounded.Memory, Icons.Outlined.Memory, "nav_tab_models"),
    HISTORY(R.string.tab_history, Icons.Rounded.History, Icons.Outlined.History, "nav_tab_history"),
}

@Composable
fun VaniApp(
    viewModel: VaniViewModel,
    launchedFromVoiceIntent: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hardware by viewModel.hardware.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val partialText by viewModel.partialText.collectAsStateWithLifecycle()
    val activeVoiceName by viewModel.activeVoiceName.collectAsStateWithLifecycle()
    val lastInputText by viewModel.lastInputText.collectAsStateWithLifecycle()
    val lastResult by viewModel.lastResult.collectAsStateWithLifecycle()
    val torchEnabled by viewModel.torchEnabled.collectAsStateWithLifecycle()
    val hasFlash by viewModel.hasFlash.collectAsStateWithLifecycle()
    val brightnessPercent by viewModel.brightnessPercent.collectAsStateWithLifecycle()
    val mediaVolumePercent by viewModel.mediaVolumePercent.collectAsStateWithLifecycle()
    val windowBrightness by viewModel.windowBrightnessOverride.collectAsStateWithLifecycle()
    val canWriteSettings by viewModel.canWriteSettings.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val modelAssets by viewModel.modelAssets.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()
    val wakeWordStatus by viewModel.wakeWordStatus.collectAsStateWithLifecycle()
    val batteryOptimizationIgnored by viewModel.batteryOptimizationIgnored.collectAsStateWithLifecycle()
    val learnedPatterns by viewModel.learnedPatterns.collectAsStateWithLifecycle()
    val tokenWeightsCount by viewModel.tokenWeightsCount.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(VaniTab.VOICE) }
    var teachTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            viewModel.startVoiceListening()
        }
    }

    val wakePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true || hasAudioPermission
        hasAudioPermission = micGranted
        if (micGranted) {
            viewModel.startWakeWordListening()
        } else {
            viewModel.notifyUser("Wake-word listening ke liye microphone permission zaruri hai.")
        }
    }

    val handleStartWakeWord: () -> Unit = {
        val needed = mutableListOf<String>()
        if (!hasAudioPermission) needed.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) {
            viewModel.startWakeWordListening()
        } else {
            wakePermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    val handleMicClick: () -> Unit = {
        when (voiceState) {
            VoiceState.LISTENING -> viewModel.stopVoiceListening()
            VoiceState.SPEAKING -> viewModel.stopSpeaking()
            else -> {
                if (hasAudioPermission) {
                    viewModel.startVoiceListening()
                } else {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    // Apply live window brightness preview whenever Vani adjusts brightness
    LaunchedEffect(windowBrightness) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val override = windowBrightness ?: return@LaunchedEffect
        val lp = activity.window.attributes
        lp.screenBrightness = override.coerceIn(0.05f, 1.0f)
        activity.window.attributes = lp
    }

    // Refresh hardware levels on resume (e.g. returning from Write Settings)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDeviceState()
                hasAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Auto-listen when launched from voice assistant intent or toggle
    var didAutoListen by remember { mutableStateOf(false) }
    LaunchedEffect(launchedFromVoiceIntent, settings.autoListenOnOpen, hasAudioPermission) {
        if (!didAutoListen && (launchedFromVoiceIntent || settings.autoListenOnOpen)) {
            didAutoListen = true
            currentTab = VaniTab.VOICE
            if (hasAudioPermission) {
                viewModel.startVoiceListening()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    // Snackbar messages stream
    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Bring user to Voice cockpit whenever "Hello TARA" wakes up
    LaunchedEffect(Unit) {
        viewModel.wakeActivatedNavSignal.collect {
            currentTab = VaniTab.VOICE
        }
    }

    // Back press returns to Voice home tab from secondary tabs
    BackHandler(enabled = currentTab != VaniTab.VOICE) {
        currentTab = VaniTab.VOICE
    }

    VaniTheme(themeMode = settings.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                        ) {
                            VaniTab.entries.forEach { tab ->
                                val selected = tab == currentTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            VaniTab.entries.forEach { tab ->
                                val selected = tab == currentTab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (currentTab) {
                            VaniTab.VOICE -> VoiceHomeScreen(
                                hardware = hardware,
                                settings = settings,
                                voiceState = voiceState,
                                rmsLevel = rmsLevel,
                                partialText = partialText,
                                activeVoiceName = activeVoiceName,
                                lastInputText = lastInputText,
                                lastResult = lastResult,
                                torchEnabled = torchEnabled,
                                hasAudioPermission = hasAudioPermission,
                                wakeWordStatus = wakeWordStatus,
                                onMicClick = handleMicClick,
                                onSubmitCommand = { cmd, src -> viewModel.processCommand(cmd, src) },
                                onToggleTts = { viewModel.setTtsEnabled(!settings.ttsEnabled) },
                                onOpenWriteSettings = { viewModel.requestWriteSettings() },
                                onOpenModelsTab = { currentTab = VaniTab.MODELS },
                                onStartWakeWord = handleStartWakeWord,
                                onPauseWakeWord = { viewModel.pauseWakeWordListening() },
                                onResumeWakeWord = { viewModel.resumeWakeWordListening() },
                                onStopWakeWord = { viewModel.stopWakeWordListening() },
                                learnedPatternsCount = learnedPatterns.size,
                                onOpenBrainTab = { currentTab = VaniTab.HISTORY },
                                onReinforceLast = { viewModel.reinforceLastCommand() },
                                onTeachCommand = { phrase, cmd -> teachTarget = phrase to cmd },
                                onAlwaysOnVoiceModeChange = { enabled ->
                                    if (enabled) {
                                        handleStartWakeWord()
                                    } else {
                                        viewModel.setAlwaysOnVoiceMode(false)
                                    }
                                },
                            )

                            VaniTab.ACTIONS -> ActionsScreen(
                                hardware = hardware,
                                torchEnabled = torchEnabled,
                                hasFlash = hasFlash,
                                brightnessPercent = brightnessPercent,
                                mediaVolumePercent = mediaVolumePercent,
                                canWriteSettings = canWriteSettings,
                                installedApps = installedApps,
                                shortcuts = shortcuts,
                                onToggleTorch = { viewModel.toggleTorch() },
                                onBrightnessChange = { viewModel.setBrightness(it) },
                                onVolumeChange = { viewModel.setMediaVolume(it) },
                                onRequestWriteSettings = { viewModel.requestWriteSettings() },
                                onRunQuickCommand = { cmd, src ->
                                    viewModel.processCommand(cmd, src)
                                    currentTab = VaniTab.VOICE
                                },
                                onLaunchApp = { viewModel.launchInstalledApp(it) },
                                onAddShortcut = { trigger, label, type, target ->
                                    viewModel.addShortcut(trigger, label, type, target)
                                },
                                onDeleteShortcut = { viewModel.deleteShortcut(it) },
                            )

                            VaniTab.MODELS -> ModelsScreen(
                                hardware = hardware,
                                selectedLlmId = settings.selectedLlmId,
                                modelAssets = modelAssets,
                                downloadProgress = downloadProgress,
                                onSelectLlm = { viewModel.selectLlmModel(it) },
                                onDownloadModel = { viewModel.startModelDownload(it) },
                                onCancelDownload = { viewModel.cancelModelDownload(it) },
                                onDeleteModel = { viewModel.deleteLocalModel(it) },
                                onUpdateUrl = { id, url -> viewModel.updateModelUrl(id, url) },
                                onCodeCopied = { msg -> viewModel.notifyUser(msg) },
                            )

                            VaniTab.HISTORY -> HistoryScreen(
                                logs = commandLogs,
                                settings = settings,
                                wakeWordStatus = wakeWordStatus,
                                batteryOptimizationIgnored = batteryOptimizationIgnored,
                                onRerunCommand = { cmd ->
                                    viewModel.processCommand(cmd, "VOICE")
                                    currentTab = VaniTab.VOICE
                                },
                                onDeleteLog = { viewModel.deleteLog(it) },
                                onClearAllLogs = { viewModel.clearAllLogs() },
                                onAutoListenChange = { viewModel.setAutoListenOnOpen(it) },
                                onAutoOpenAppsChange = { viewModel.setAutoOpenApps(it) },
                                onTtsEnabledChange = { viewModel.setTtsEnabled(it) },
                                onTtsRateChange = { viewModel.setTtsSpeechRate(it) },
                                onLanguageChange = { viewModel.setLanguageMode(it) },
                                onShowJsonChange = { viewModel.setShowJsonPreview(it) },
                                onThemeModeChange = { viewModel.setThemeMode(it) },
                                onWakeSensitivityChange = { viewModel.updateWakeWordSensitivity(it) },
                                onAutoResumeWakeChange = { viewModel.setAutoResumeWakeAfterReply(it) },
                                onOpenBatterySettings = { viewModel.openBatteryOptimizationSettings() },
                                learnedPatterns = learnedPatterns,
                                tokenWeightsCount = tokenWeightsCount,
                                onTeachPattern = { phrase, cmd -> teachTarget = phrase to cmd },
                                onDeleteLearnedPattern = { viewModel.deleteLearnedPattern(it) },
                            )
                        }
                    }
                }
            }

            teachTarget?.let { (phrase, cmd) ->
                TeachDialog(
                    initialPhrase = phrase,
                    initialCmdCode = cmd,
                    onDismiss = { teachTarget = null },
                    onSave = { taughtPhrase, taughtCmd, param ->
                        viewModel.teachCorrection(taughtPhrase, taughtCmd, param)
                        teachTarget = null
                    },
                )
            }
        }
    }
}
