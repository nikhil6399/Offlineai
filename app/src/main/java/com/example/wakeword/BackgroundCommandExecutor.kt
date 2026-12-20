package com.example.wakeword

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.VaniApplication
import com.example.core.ExecutionStatus
import com.example.core.PhoneticNormalizer
import com.example.data.local.CommandLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Executes voice commands directly inside TaraWakeWordService when the app UI
 * is in the background or screen is off — completing tasks (torch, alarms, calls,
 * video playback in all apps, app launches, math, multi-step macros), training the
 * permanent offline brain, logging history, and speaking Hindi TTS replies before
 * seamlessly resuming continuous hands-free listening.
 */
class BackgroundCommandExecutor(
    private val context: Context,
    private val onStatusMessage: (String) -> Unit,
    private val onSetSpeakingMuted: (Boolean) -> Unit,
    private val onResumeListening: () -> Unit,
) {
    private val app = context.applicationContext as VaniApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val utteranceCallbacks = ConcurrentHashMap<String, () -> Unit>()

    private var tts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    tts?.language = Locale.forLanguageTag("hi-IN")
                    tts?.setPitch(1.03f)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.let { cb ->
                                    mainHandler.postDelayed(cb, 260L)
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.let { cb ->
                                    mainHandler.postDelayed(cb, 260L)
                                }
                            }
                        }
                    })
                }
            }
        }
    }

    fun handleWakeGreeting() {
        val greeting = "जी, बताइए!"
        onStatusMessage(greeting)
        speakAndResume(greeting, "hi-IN")
    }

    fun handleBackgroundUtterance(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) {
            onResumeListening()
            return
        }

        scope.launch {
            val startMs = System.currentTimeMillis()
            val settings = runCatching { app.preferences.settingsFlow.first() }.getOrNull()
            val shortcuts = runCatching { app.database.customShortcutDao().getAllOnce() }.getOrDefault(emptyList())
            val snap = app.profiler.snapshot()
            val brain = app.brainTrainer
            val steps = app.intentEngine.parseAllSteps(
                rawInput = clean,
                customShortcuts = shortcuts,
                batteryPercent = snap.batteryPercent,
                brainPredictor = { c, r, u -> brain.predict(c, r, u) },
            )

            val replies = mutableListOf<String>()
            var lastActionLabel = "Done"
            val primary = steps.first()

            for (step in steps) {
                val res = app.deviceController.execute(
                    parsed = step,
                    autoOpenApps = settings?.autoOpenApps ?: true,
                    startTimeMs = startMs,
                )
                lastActionLabel = res.actionTakenLabel
                replies.add(res.replyText)
                if (res.status == ExecutionStatus.EXECUTED && !step.cmd.startsWith("WAKEWORD_")) {
                    val corrected = PhoneticNormalizer.correct(clean).correctedText
                    brain.learnFromExecution(clean, corrected, step.cmd, step.params)
                }
            }

            val finalReply = replies.joinToString(" • ")
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

            runCatching {
                app.database.commandLogDao().insert(
                    CommandLogEntity(
                        rawText = clean,
                        cmdCode = if (steps.size > 1) "MULTI_STEP" else primary.cmd,
                        jsonPayload = primary.jsonPayload,
                        replyText = finalReply,
                        status = ExecutionStatus.EXECUTED.name,
                        latencyMs = latency,
                        source = "BACKGROUND",
                    )
                )
            }

            onStatusMessage("$lastActionLabel: $finalReply")

            val ttsEnabled = settings?.ttsEnabled ?: true
            if (ttsEnabled && !WakeWordRuntime.isExplicitlyStoppedByUser()) {
                speakAndResume(finalReply, settings?.languageMode ?: "hi-IN")
            } else {
                onResumeListening()
            }
        }
    }

    private fun speakAndResume(text: String, langMode: String) {
        onSetSpeakingMuted(true)
        if (!isTtsReady || text.isBlank() || WakeWordRuntime.isExplicitlyStoppedByUser()) {
            onSetSpeakingMuted(false)
            onResumeListening()
            return
        }
        val locale = if (langMode == "en-IN") Locale.forLanguageTag("en-IN") else Locale.forLanguageTag("hi-IN")
        val res = tts?.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.language = Locale.forLanguageTag("en-IN")
        }
        val id = UUID.randomUUID().toString()
        utteranceCallbacks[id] = {
            if (!WakeWordRuntime.isExplicitlyStoppedByUser()) {
                onSetSpeakingMuted(false)
                onResumeListening()
            }
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun release() {
        utteranceCallbacks.clear()
        runCatching {
            tts?.stop()
            tts?.shutdown()
            tts = null
        }
        scope.cancel()
    }
}
