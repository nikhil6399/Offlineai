package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VaniApplication
import com.example.core.CommandExecutionResult
import com.example.core.DeviceHardwareSnapshot
import com.example.core.DownloadLiveProgress
import com.example.core.ExecutionStatus
import com.example.core.InstalledAppItem
import com.example.core.VoiceEngine
import com.example.core.VoiceState
import com.example.data.local.CommandLogEntity
import com.example.data.local.CustomShortcutEntity
import com.example.data.local.LearnedPatternEntity
import com.example.data.local.ModelAssetEntity
import com.example.data.local.ModelCatalogDefaults
import com.example.data.prefs.VaniSettings
import com.example.ui.theme.ThemeMode
import com.example.wakeword.BatteryOptimizationHelper
import com.example.wakeword.TaraWakeWordService
import com.example.wakeword.VoskModelExtractor
import com.example.wakeword.WakeWordEvent
import com.example.wakeword.WakeWordRuntime
import com.example.wakeword.WakeWordState
import com.example.wakeword.WakeWordStatusSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VaniViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VaniApplication
    private val db = app.database
    private val prefs = app.preferences
    private val profiler = app.profiler
    private val intentEngine = app.intentEngine
    private val brainTrainer = app.brainTrainer
    private val controller = app.deviceController
    private val downloader = app.downloadManager
    private val aiRepository: com.example.core.AiRepository = com.example.core.LlamaOfflineAiRepository(downloader.modelsDir) {
        val selectedId = settings.value.selectedLlmId.ifBlank { ModelCatalogDefaults.ID_LLM_SMOLLM2 }
        ModelCatalogDefaults.defaultAssets()
            .firstOrNull { it.id == selectedId && it.componentType == "LLM" }
            ?.let { java.io.File(downloader.modelsDir, it.fileName) }
    }

    private var shouldResumeWakeWordAfterTurn = false

    private val voiceEngine = VoiceEngine(
        context = application,
        onFinalTranscript = { text -> processCommand(text, source = "HANDSFREE") },
        onErrorMessage = { msg ->
            emitSnackbar(msg)
            resumeConversationOrWakeWordIfAllowed()
        },
        shouldAutoContinue = {
            WakeWordRuntime.canAutoResumeConversation() &&
                WakeWordRuntime.status.value.engineMode == com.example.wakeword.WakeWordEngineMode.ACOUSTIC_DSP
        },
    )

    val settings: StateFlow<VaniSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, VaniSettings())

    val commandLogs: StateFlow<List<CommandLogEntity>> = db.commandLogDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val modelAssets: StateFlow<List<ModelAssetEntity>> = db.modelAssetDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shortcuts: StateFlow<List<CustomShortcutEntity>> = db.customShortcutDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val learnedPatterns: StateFlow<List<LearnedPatternEntity>> = db.learnedBrainDao().observePatterns()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _tokenWeightsCount = MutableStateFlow(0)
    val tokenWeightsCount: StateFlow<Int> = _tokenWeightsCount.asStateFlow()

    val voiceState: StateFlow<VoiceState> = voiceEngine.voiceState
    val rmsLevel: StateFlow<Float> = voiceEngine.rmsLevel
    val partialText: StateFlow<String> = voiceEngine.partialText
    val activeVoiceName: StateFlow<String> = voiceEngine.activeVoiceName
    val speechAvailable: StateFlow<Boolean> = voiceEngine.speechAvailable

    val wakeWordStatus: StateFlow<WakeWordStatusSnapshot> = WakeWordRuntime.status

    val torchEnabled: StateFlow<Boolean> = controller.torchEnabled
    val hasFlash: StateFlow<Boolean> = controller.hasFlash
    val mediaVolumePercent: StateFlow<Int> = controller.mediaVolumePercent
    val brightnessPercent: StateFlow<Int> = controller.brightnessPercent
    val windowBrightnessOverride: StateFlow<Float?> = controller.windowBrightnessOverride
    val downloadProgress: StateFlow<Map<String, DownloadLiveProgress>> = downloader.liveProgress

    private val _hardware = MutableStateFlow(profiler.snapshot())
    val hardware: StateFlow<DeviceHardwareSnapshot> = _hardware.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _lastResult = MutableStateFlow<CommandExecutionResult?>(null)
    val lastResult: StateFlow<CommandExecutionResult?> = _lastResult.asStateFlow()

    private val _lastInputText = MutableStateFlow("")
    val lastInputText: StateFlow<String> = _lastInputText.asStateFlow()

    private val _canWriteSettings = MutableStateFlow(controller.canWriteSystemSettings())
    val canWriteSettings: StateFlow<Boolean> = _canWriteSettings.asStateFlow()

    private val _batteryOptimizationIgnored = MutableStateFlow(
        BatteryOptimizationHelper.isIgnoringBatteryOptimizations(application)
    )
    val batteryOptimizationIgnored: StateFlow<Boolean> = _batteryOptimizationIgnored.asStateFlow()

    private val _wakeActivatedNavSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val wakeActivatedNavSignal: SharedFlow<Unit> = _wakeActivatedNavSignal.asSharedFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            seedDatabaseIfEmpty()
            brainTrainer.warmUp()
            _tokenWeightsCount.value = brainTrainer.tokenWeightCount()
            refreshVoskModelStatus()
            _hardware.value = profiler.snapshot()
            _installedApps.value = controller.queryLaunchableApps(24)
        }
        observeBrainUpdates()
        observeWakeWordEvents()
    }

    private fun observeBrainUpdates() {
        viewModelScope.launch(Dispatchers.IO) {
            db.learnedBrainDao().observeTokenWeights().collect { weights ->
                _tokenWeightsCount.value = weights.size
                brainTrainer.updateCache(learnedPatterns.value, weights)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            learnedPatterns.collect { patterns ->
                brainTrainer.updateCache(patterns, db.learnedBrainDao().getAllWeightsOnce())
            }
        }
    }

    private fun observeWakeWordEvents() {
        viewModelScope.launch {
            WakeWordRuntime.events.collect { event ->
                when (event) {
                    is WakeWordEvent.Detected -> handleWakeWordTriggered(event)
                    is WakeWordEvent.ConversationPartial -> {
                        voiceEngine.updateExternalPartial(event.text)
                    }
                    is WakeWordEvent.ConversationUtterance -> {
                        voiceEngine.setExternalListeningState(false)
                        processCommand(event.text, source = "HANDSFREE")
                    }
                    is WakeWordEvent.SpeechActivity -> {
                        if (event.speaking) {
                            voiceEngine.setExternalListeningState(true)
                        }
                    }
                    is WakeWordEvent.VoiceStopCommand -> {
                        shouldResumeWakeWordAfterTurn = false
                        voiceEngine.cancelAll()
                        viewModelScope.launch { prefs.setAlwaysOnVoiceMode(false) }
                        emitSnackbar("Listening stopped — auto-restart off. Tap Start to resume.")
                    }
                    is WakeWordEvent.VoiceResumeCommand -> {
                        emitSnackbar("Voice command: \"Hello VANI\" hands-free listening resumed!")
                    }
                    is WakeWordEvent.Error -> {
                        emitSnackbar(event.message)
                    }
                }
            }
        }
    }

    private suspend fun handleWakeWordTriggered(event: WakeWordEvent.Detected) {
        if (WakeWordRuntime.isExplicitlyStoppedByUser()) return
        val greeting = "जी, बताइए!"
        _lastInputText.value = event.phrase
        _wakeActivatedNavSignal.tryEmit(Unit)

        val result = CommandExecutionResult(
            parsed = intentEngine.parse("hello vani"),
            replyText = greeting,
            status = ExecutionStatus.EXECUTED,
            actionTakenLabel = "Hands-Free Active",
            latencyMs = 12L,
        )
        _lastResult.value = result
        db.commandLogDao().insert(
            CommandLogEntity(
                rawText = event.phrase,
                cmdCode = "WAKEWORD_GREET",
                jsonPayload = result.parsed.jsonPayload,
                replyText = greeting,
                status = ExecutionStatus.EXECUTED.name,
                latencyMs = 12L,
                source = "WAKEWORD",
            )
        )

        shouldResumeWakeWordAfterTurn = true
        // Speak natural Hindi greeting while echo-gated, then automatically enter continuous listening
        voiceEngine.speak(
            text = greeting,
            enabled = true,
            languageMode = "hi-IN",
            speechRate = settings.value.ttsSpeechRate,
            onDone = { resumeConversationOrWakeWordIfAllowed() },
        )
    }

    private fun resumeConversationOrWakeWordIfAllowed() {
        // Hard privacy/control invariant: NEVER restart after explicit user Stop
        if (WakeWordRuntime.isExplicitlyStoppedByUser()) return
        val snap = WakeWordRuntime.status.value
        if (!snap.isServiceRunning) return

        if (snap.isConversationActive) {
            if (snap.engineMode == com.example.wakeword.WakeWordEngineMode.VOSK_GRAMMAR) {
                // Unmute the SAME AudioRecord stream — zero mic restart, zero beep!
                TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_ENTER_CONVERSATION)
                voiceEngine.setExternalListeningState(true)
            } else {
                // Fallback mode: keep AudioRecord released and continue beep-suppressed listening
                voiceEngine.startListening(settings.value.languageMode)
            }
            return
        }

        if (!shouldResumeWakeWordAfterTurn) return
        shouldResumeWakeWordAfterTurn = false
        if (snap.state == WakeWordState.PAUSED_FOR_CONVERSATION || snap.state == WakeWordState.TRIGGERED) {
            viewModelScope.launch {
                delay(280L)
                if (!WakeWordRuntime.isExplicitlyStoppedByUser()) {
                    TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_RESUME)
                }
            }
        }
    }

    private suspend fun seedDatabaseIfEmpty() {
        val defaults = ModelCatalogDefaults.defaultAssets()
        val existingIds = db.modelAssetDao().getAllOnce().map { it.id }.toSet()
        val missing = defaults.filter { it.id !in existingIds }
        if (missing.isNotEmpty()) {
            db.modelAssetDao().upsertAll(missing)
        }

        val existingShortcuts = db.customShortcutDao().getAllOnce()
        if (existingShortcuts.isEmpty()) {
            ModelCatalogDefaults.defaultShortcuts().forEach {
                db.customShortcutDao().insert(it)
            }
        }
        if (settings.value.selectedLlmId.isBlank()) {
            val snap = profiler.snapshot()
            prefs.setSelectedLlmId(snap.recommendedTier.recommendedLlmId)
        }
    }

    private fun refreshVoskModelStatus() {
        val info = VoskModelExtractor.findActiveModel(app)
        WakeWordRuntime.updateStatus {
            it.copy(
                voskModelInstalled = info.isReady,
                voskModelName = info.displayName,
                engineMode = if (info.isReady) {
                    com.example.wakeword.WakeWordEngineMode.VOSK_GRAMMAR
                } else {
                    com.example.wakeword.WakeWordEngineMode.ACOUSTIC_DSP
                },
            )
        }
    }

    fun refreshDeviceState() {
        _hardware.value = profiler.snapshot()
        controller.refreshHardwareLevels()
        _canWriteSettings.value = controller.canWriteSystemSettings()
        _batteryOptimizationIgnored.value = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(app)
        viewModelScope.launch(Dispatchers.IO) {
            refreshVoskModelStatus()
            _installedApps.value = controller.queryLaunchableApps(24)
        }
    }

    // --- Wake-Word Foreground Service Controls ---

    fun startWakeWordListening() {
        WakeWordRuntime.markStartedByUser()
        viewModelScope.launch { prefs.setAlwaysOnVoiceMode(true) }
        TaraWakeWordService.start(app, settings.value.wakeWordSensitivity)
        emitSnackbar("Always-On Voice Mode chalu hai — app aur background dono mein sunegi!")
    }

    fun setAlwaysOnVoiceMode(enabled: Boolean) {
        if (enabled) {
            startWakeWordListening()
        } else {
            stopWakeWordListening()
        }
    }

    fun stopWakeWordListening() {
        shouldResumeWakeWordAfterTurn = false
        WakeWordRuntime.markExplicitlyStoppedByUser()
        viewModelScope.launch { prefs.setAlwaysOnVoiceMode(false) }
        voiceEngine.cancelAll()
        TaraWakeWordService.stop(app)
        emitSnackbar("Voice mode band kar diya — ab auto-restart nahi hoga.")
    }

    fun pauseWakeWordListening() {
        shouldResumeWakeWordAfterTurn = false
        voiceEngine.stopListening()
        TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_PAUSE_BY_VOICE)
        emitSnackbar("Listening paused — tap Resume or say \"resume listening\".")
    }

    fun resumeWakeWordListening() {
        WakeWordRuntime.markStartedByUser()
        if (WakeWordRuntime.status.value.isServiceRunning) {
            TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_RESUME)
        } else {
            TaraWakeWordService.start(app, settings.value.wakeWordSensitivity)
        }
        emitSnackbar("Hands-free listening resumed for \"Hello VANI\".")
    }

    fun updateWakeWordSensitivity(value: Float) {
        val clamped = value.coerceIn(0.1f, 1.0f)
        viewModelScope.launch {
            prefs.setWakeWordSensitivity(clamped)
            if (WakeWordRuntime.status.value.isServiceRunning) {
                TaraWakeWordService.sendAction(
                    app,
                    TaraWakeWordService.ACTION_UPDATE_SENSITIVITY,
                    sensitivity = clamped,
                )
            }
        }
    }

    fun setAutoResumeWakeAfterReply(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoResumeWakeAfterReply(enabled) }
    }

    fun openBatteryOptimizationSettings() {
        BatteryOptimizationHelper.openBatteryOptimizationSettings(app)
    }

    // --- Conversation & Voice Input ---

    fun startVoiceListening() {
        // Yield single-stream AudioRecord cleanly if DSP fallback needs SpeechRecognizer
        val snap = WakeWordRuntime.status.value
        if (snap.isServiceRunning && snap.engineMode == com.example.wakeword.WakeWordEngineMode.VOSK_GRAMMAR) {
            WakeWordRuntime.markStartedByUser()
            TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_ENTER_CONVERSATION)
            voiceEngine.setExternalListeningState(true)
            return
        }
        if (snap.isServiceRunning) {
            shouldResumeWakeWordAfterTurn = true
            TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_PAUSE_FOR_CONVERSATION)
        }
        voiceEngine.startListening(settings.value.languageMode)
    }

    fun stopVoiceListening() {
        voiceEngine.stopListening()
        if (WakeWordRuntime.status.value.isConversationActive) {
            TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_RESUME)
        }
    }

    fun stopSpeaking() {
        voiceEngine.stopSpeaking()
        resumeConversationOrWakeWordIfAllowed()
    }

    fun processCommand(rawText: String, source: String = "TEXT") {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        _lastInputText.value = clean
        val startMs = System.currentTimeMillis()
        val snap = profiler.snapshot()
        _hardware.value = snap

        viewModelScope.launch {
            val currentShortcuts = shortcuts.value
            val dynamicVocab = _installedApps.value
                .flatMap { it.label.lowercase().split(Regex("""\s+""")) }
                .filter { it.length >= 3 }
                .toSet()
            val predictor: (String, String, Boolean) -> com.example.core.BrainPrediction? =
                { corrected, raw, userTaughtOnly ->
                    brainTrainer.predict(corrected, raw, userTaughtOnly)
                }

            val parsedSteps = intentEngine.parseAllSteps(
                rawInput = clean,
                customShortcuts = currentShortcuts,
                batteryPercent = snap.batteryPercent,
                extraVocab = dynamicVocab,
                brainPredictor = predictor,
            )
            val parsed = parsedSteps.first()
            val extraSteps = mutableListOf<String>()

            // Handle primary step + wake-word voice control commands directly
            val primaryResult = executeSingleStep(parsed, clean, startMs)

            // Execute any additional compound steps ("torch on karo aur 7 baje alarm lagao")
            val combinedReplies = mutableListOf(primaryResult.replyText)
            if (parsedSteps.size > 1) {
                for (step in parsedSteps.drop(1)) {
                    delay(120L)
                    val stepRes = executeSingleStep(step, clean, System.currentTimeMillis())
                    extraSteps.add("${stepRes.actionTakenLabel}: ${step.cmd}")
                    combinedReplies.add(stepRes.replyText)
                    if (stepRes.status == ExecutionStatus.EXECUTED) {
                        brainTrainer.learnFromExecution(clean, clean, step.cmd, step.params)
                    }
                }
            }

            val finalActionLabel = if (extraSteps.isNotEmpty()) {
                "${parsedSteps.size} Steps Done"
            } else {
                primaryResult.actionTakenLabel
            }

            val result = primaryResult.copy(
                replyText = combinedReplies.joinToString(" • "),
                actionTakenLabel = finalActionLabel,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                correctionSummary = parsed.correctionSummary,
                secondarySteps = extraSteps,
            )

            // Auto-train the offline brain from successful real commands
            if (primaryResult.status == ExecutionStatus.EXECUTED &&
                !parsed.cmd.startsWith("WAKEWORD_") &&
                parsedSteps.size == 1
            ) {
                val correctedText = com.example.core.PhoneticNormalizer.correct(clean, dynamicVocab).correctedText
                brainTrainer.learnFromExecution(clean, correctedText, parsed.cmd, parsed.params)
                _tokenWeightsCount.value = brainTrainer.tokenWeightCount()
            }

            _lastResult.value = result
            _hardware.value = profiler.snapshot()
            _canWriteSettings.value = controller.canWriteSystemSettings()

            db.commandLogDao().insert(
                CommandLogEntity(
                    rawText = clean,
                    cmdCode = if (extraSteps.isNotEmpty()) "MULTI_STEP" else parsed.cmd,
                    jsonPayload = parsed.jsonPayload,
                    replyText = result.replyText,
                    status = result.status.name,
                    latencyMs = result.latencyMs,
                    source = source,
                )
            )

            if (result.status == ExecutionStatus.NEEDS_PERMISSION && result.requestWriteSettings) {
                emitSnackbar("Preview brightness lagayi hai — system-wide change ke liye Modify Settings allow karein.")
            }

            if (settings.value.ttsEnabled && parsed.cmd != "WAKEWORD_STOP") {
                if (WakeWordRuntime.status.value.isServiceRunning &&
                    WakeWordRuntime.status.value.engineMode == com.example.wakeword.WakeWordEngineMode.VOSK_GRAMMAR
                ) {
                    TaraWakeWordService.sendAction(app, TaraWakeWordService.ACTION_SPEAKING_MUTE, muted = true)
                }
                voiceEngine.speak(
                    text = result.replyText,
                    enabled = true,
                    languageMode = if (parsed.cmd == "WAKEWORD_GREET") "hi-IN" else settings.value.languageMode,
                    speechRate = settings.value.ttsSpeechRate,
                    onDone = { resumeConversationOrWakeWordIfAllowed() },
                )
            } else {
                voiceEngine.setIdle()
                if (parsed.cmd != "WAKEWORD_STOP") {
                    resumeConversationOrWakeWordIfAllowed()
                }
            }
        }
    }

    private suspend fun executeSingleStep(
        parsed: com.example.core.ParsedIntent,
        rawText: String,
        startMs: Long,
    ): CommandExecutionResult {
        return when (parsed.cmd) {
            "WAKEWORD_STOP" -> {
                stopWakeWordListening()
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Theek hai, hands-free listening rok di hai. Dobara start karne ke liye Start button tap karein.",
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Listening Stopped",
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                )
            }
            "WAKEWORD_RESUME" -> {
                resumeWakeWordListening()
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = parsed.replyHint,
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Wake-Word Active",
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                )
            }
            "WAKEWORD_GREET" -> {
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "जी, बताइए!",
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Hello VANI",
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                )
            }
            "AI_QUERY" -> {
                val aiReply = aiRepository.answerGeneralQuery(rawText)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = aiReply.text,
                    status = ExecutionStatus.CHAT,
                    actionTakenLabel = "Teach Me",
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    firebaseNotice = aiReply.requiresFirebaseNotice,
                )
            }
            else -> controller.execute(
                parsed = parsed,
                autoOpenApps = settings.value.autoOpenApps,
                startTimeMs = startMs,
            )
        }
    }

    // --- Offline Self-Learning Brain Controls ---

    fun teachCorrection(phrase: String, cmdCode: String, paramValue: String) {
        val cleanPhrase = phrase.trim()
        if (cleanPhrase.isEmpty()) return
        val params = buildTeachParams(cmdCode, paramValue.trim())
        viewModelScope.launch(Dispatchers.IO) {
            brainTrainer.teachCorrection(cleanPhrase, cmdCode, params)
            _tokenWeightsCount.value = brainTrainer.tokenWeightCount()
            emitSnackbar("Sikha diya! \"$cleanPhrase\" → $cmdCode")
        }
    }

    fun reinforceLastCommand() {
        val res = _lastResult.value ?: return
        val phrase = _lastInputText.value.trim()
        if (phrase.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            brainTrainer.reinforce(phrase, res.parsed.cmd, res.parsed.params)
            _tokenWeightsCount.value = brainTrainer.tokenWeightCount()
            emitSnackbar("Shukriya! Brain ne \"$phrase\" ko aur pakka yaad kar liya.")
        }
    }

    fun deleteLearnedPattern(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = brainTrainer.deletePattern(id)
            if (deleted) {
                emitSnackbar("Auto-learned pattern hata diya.")
            } else {
                emitSnackbar("Permanent user-taught training protected hai — delete nahi ki ja sakti.")
            }
        }
    }

    private fun buildTeachParams(cmdCode: String, paramValue: String): Map<String, String> = when (cmdCode) {
        "TORCH_ON" -> mapOf("state" to "on")
        "TORCH_OFF" -> mapOf("state" to "off")
        "BRIGHTNESS" -> mapOf("level" to (paramValue.toIntOrNull()?.coerceIn(5, 100)?.toString() ?: "35"))
        "VOLUME" -> mapOf("level" to (paramValue.toIntOrNull()?.coerceIn(0, 100)?.toString() ?: "60"))
        "ALARM" -> {
            val parts = paramValue.split(":")
            val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
            val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
            val fmt = String.format(java.util.Locale.ROOT, "%02d:%02d", h, m)
            mapOf("time" to fmt, "hour" to h.toString(), "minute" to m.toString())
        }
        "TIMER" -> mapOf("seconds" to (paramValue.toIntOrNull()?.coerceIn(5, 36000)?.toString() ?: "300"), "label" to "Vani Timer")
        "OPEN_APP" -> mapOf("app" to paramValue.ifBlank { "whatsapp" }.lowercase())
        "YOUTUBE_SEARCH" -> mapOf("query" to paramValue.ifBlank { "hindi songs" })
        "MAPS_SEARCH" -> mapOf("query" to paramValue.ifBlank { "nearby" })
        "CALL" -> {
            val isNum = paramValue.any { it.isDigit() }
            if (isNum) mapOf("number" to paramValue, "contact" to paramValue)
            else mapOf("contact" to paramValue.ifBlank { "Contact" })
        }
        "MACRO_NIGHT" -> mapOf("brightness" to "15", "volume" to "15", "torch" to "off")
        "MACRO_STUDY" -> mapOf("brightness" to "55", "seconds" to "1500")
        else -> emptyMap()
    }

    fun toggleTorch() {
        val ok = controller.toggleTorch()
        if (!ok) {
            emitSnackbar("Is device par camera flash available nahi hai.")
        }
    }

    fun setBrightness(percent: Int) {
        controller.setBrightnessPercent(percent)
        _canWriteSettings.value = controller.canWriteSystemSettings()
    }

    fun requestWriteSettings() {
        controller.openWriteSettingsPermission()
    }

    fun setMediaVolume(percent: Int) {
        controller.setMediaVolumePercent(percent)
    }

    fun launchInstalledApp(appItem: InstalledAppItem) {
        val ok = controller.launchAppByPackage(appItem.packageName)
        if (!ok) {
            emitSnackbar("${appItem.label} open nahi ho paya.")
        }
    }

    fun addShortcut(trigger: String, label: String, actionType: String, targetValue: String) {
        viewModelScope.launch {
            db.customShortcutDao().insert(
                CustomShortcutEntity(
                    triggerPhrase = trigger.trim().lowercase(),
                    label = label.trim(),
                    actionType = actionType,
                    targetValue = targetValue.trim(),
                )
            )
            emitSnackbar("Shortcut \"$label\" save ho gaya!")
        }
    }

    fun deleteShortcut(shortcut: CustomShortcutEntity) {
        viewModelScope.launch {
            db.customShortcutDao().delete(shortcut)
            emitSnackbar("Shortcut hata diya.")
        }
    }

    fun selectLlmModel(modelId: String) {
        viewModelScope.launch {
            prefs.setSelectedLlmId(modelId)
            emitSnackbar("Active LLM budget updated.")
        }
    }

    fun startModelDownload(asset: ModelAssetEntity) {
        viewModelScope.launch {
            val result = downloader.downloadModel(asset)
            result.onSuccess { file ->
                if (asset.componentType == "STT" && file.name.endsWith(".zip", ignoreCase = true)) {
                    emitSnackbar("Extracting ${asset.name} for offline wake-word…")
                    val extracted = VoskModelExtractor.extractZip(app, file)
                    extracted.onSuccess { info ->
                        refreshVoskModelStatus()
                        emitSnackbar("Vosk ready: ${info.displayName}! Restart listening to activate phonetic mode.")
                    }.onFailure { err ->
                        emitSnackbar("Extract warning: ${err.message}")
                    }
                } else {
                    emitSnackbar("${asset.name} download complete!")
                }
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    emitSnackbar(err.message ?: "Download failed.")
                }
            }
        }
    }

    fun cancelModelDownload(modelId: String) {
        downloader.cancelDownload(modelId)
        emitSnackbar("Download cancelled.")
    }

    fun deleteLocalModel(asset: ModelAssetEntity) {
        viewModelScope.launch {
            downloader.deleteLocalModel(asset)
            if (asset.componentType == "STT") {
                VoskModelExtractor.deleteActiveModel(app)
                refreshVoskModelStatus()
            }
            emitSnackbar("${asset.name} storage se delete kar diya.")
        }
    }

    fun updateModelUrl(modelId: String, newUrl: String) {
        val trimmed = newUrl.trim()
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
            emitSnackbar("Valid https:// URL dalein.")
            return
        }
        viewModelScope.launch {
            db.modelAssetDao().updateUrl(modelId, trimmed)
            emitSnackbar("Hugging Face URL update ho gaya.")
        }
    }

    fun deleteLog(id: Long) {
        viewModelScope.launch { db.commandLogDao().deleteById(id) }
    }

    fun clearAllLogs() {
        viewModelScope.launch {
            db.commandLogDao().clearAll()
            emitSnackbar("Command history clear ho gayi.")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setAutoListenOnOpen(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoListenOnOpen(enabled) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setTtsEnabled(enabled)
            if (!enabled) voiceEngine.stopSpeaking()
        }
    }

    fun setTtsSpeechRate(rate: Float) {
        viewModelScope.launch {
            prefs.setTtsSpeechRate(rate)
            voiceEngine.applyVoiceLocale(settings.value.languageMode, rate)
        }
    }

    fun setLanguageMode(lang: String) {
        viewModelScope.launch {
            prefs.setLanguageMode(lang)
            voiceEngine.applyVoiceLocale(lang, settings.value.ttsSpeechRate)
        }
    }

    fun setAutoOpenApps(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoOpenApps(enabled) }
    }

    fun setShowJsonPreview(enabled: Boolean) {
        viewModelScope.launch { prefs.setShowJsonPreview(enabled) }
    }

    fun notifyUser(message: String) {
        emitSnackbar(message)
    }

    private fun emitSnackbar(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    override fun onCleared() {
        voiceEngine.release()
        super.onCleared()
    }
}
