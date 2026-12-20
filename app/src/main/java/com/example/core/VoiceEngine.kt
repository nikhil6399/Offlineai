package com.example.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles TTS synthesis (hi-IN / en-IN tuned natural voice) and beep-suppressed
 * fallback Android SpeechRecognizer for devices that have not yet downloaded a
 * Vosk offline pack.
 *
 * Supports continuous hands-free conversation without repeated button presses,
 * natural silence endpoint extras, and clean resource teardown on explicit stop.
 */
class VoiceEngine(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
    private val onErrorMessage: (String) -> Unit,
    private val shouldAutoContinue: () -> Boolean = { false },
) {
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val utteranceCallbacks = ConcurrentHashMap<String, () -> Unit>()
    private val beepSuppressor = SystemBeepSuppressor(context)
    private var lastLanguageMode = "hi-IN"
    private var consecutiveSilentErrors = 0
    private var pendingRetryRunnable: Runnable? = null

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _activeVoiceName = MutableStateFlow("Preparing voice…")
    val activeVoiceName: StateFlow<String> = _activeVoiceName.asStateFlow()

    private val _speechAvailable = MutableStateFlow(SpeechRecognizer.isRecognitionAvailable(context))
    val speechAvailable: StateFlow<Boolean> = _speechAvailable.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    applyVoiceLocale("hi-IN", 1.0f)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _voiceState.value = VoiceState.SPEAKING
                        }

                        override fun onDone(utteranceId: String?) {
                            if (_voiceState.value == VoiceState.SPEAKING) {
                                _voiceState.value = VoiceState.IDLE
                            }
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.let { cb ->
                                    // Brief acoustic tail guard so speaker output never feeds back
                                    mainHandler.postDelayed(cb, 260L)
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (_voiceState.value == VoiceState.SPEAKING) {
                                _voiceState.value = VoiceState.IDLE
                            }
                            utteranceId?.let { id ->
                                utteranceCallbacks.remove(id)?.let { cb ->
                                    mainHandler.postDelayed(cb, 260L)
                                }
                            }
                        }
                    })
                } else {
                    _activeVoiceName.value = "TTS unavailable"
                }
            }
        }
    }

    fun applyVoiceLocale(languageMode: String, speechRate: Float) {
        val engine = tts ?: return
        if (!isTtsReady) return
        val targetLocale = when (languageMode) {
            "en-IN" -> Locale.forLanguageTag("en-IN")
            else -> Locale.forLanguageTag("hi-IN")
        }
        val res = engine.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.forLanguageTag("en-IN"))
        }
        engine.setPitch(1.03f)
        engine.setSpeechRate(speechRate.coerceIn(0.7f, 1.4f))
        _activeVoiceName.value = runCatching {
            val v = engine.voice
            if (v != null) "${v.locale.displayLanguage} • Natural Tuned" else targetLocale.displayName
        }.getOrDefault(targetLocale.displayName)
    }

    fun startListening(languageMode: String = "hi-IN") {
        lastLanguageMode = languageMode
        cancelPendingRetry()
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _speechAvailable.value = false
            onErrorMessage("Is device/emulator par SpeechRecognizer available nahi hai. Neeche type karke try karein!")
            return
        }
        _speechAvailable.value = true
        destroyRecognizer()
        // Suppress Android's activation chime briefly while SpeechRecognizer opens
        beepSuppressor.suppressForActivation(isTtsSpeaking = false, maxHoldMs = 600L)
        runCatching {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        beepSuppressor.restore()
                        _voiceState.value = VoiceState.LISTENING
                        _partialText.value = ""
                    }

                    override fun onBeginningOfSpeech() {
                        consecutiveSilentErrors = 0
                        _voiceState.value = VoiceState.LISTENING
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _rmsLevel.value = norm
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _voiceState.value = VoiceState.THINKING
                        _rmsLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        beepSuppressor.restore()
                        _rmsLevel.value = 0f
                        _voiceState.value = VoiceState.IDLE

                        val isSilentMiss = error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        if (isSilentMiss && shouldAutoContinue() && consecutiveSilentErrors < 6) {
                            consecutiveSilentErrors++
                            scheduleSilentContinue()
                            return
                        }
                        consecutiveSilentErrors = 0

                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Aawaz clear nahi aayi, dobara boliye ya type karein."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission zaruri hai."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Kuch sunai nahi diya — boliye ya mic tap karein."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "System recognizer offline nahi hai. Vosk pack download karein ya text command bhejein."
                            else -> "Voice input ruk gaya (code $error)."
                        }
                        onErrorMessage(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        beepSuppressor.restore()
                        consecutiveSilentErrors = 0
                        _rmsLevel.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull().orEmpty().trim()
                        _partialText.value = text
                        if (text.isNotEmpty()) {
                            onFinalTranscript(text)
                        } else if (shouldAutoContinue()) {
                            scheduleSilentContinue()
                        } else {
                            _voiceState.value = VoiceState.IDLE
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        _partialText.value = matches?.firstOrNull().orEmpty()
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val langTag = if (languageMode == "auto") "hi-IN" else languageMode
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                // Natural silence endpoint windows so mid-sentence pauses don't cut off speech
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1250L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
            }
            speechRecognizer?.startListening(intent)
            _voiceState.value = VoiceState.LISTENING
        }.onFailure {
            beepSuppressor.restore()
            _voiceState.value = VoiceState.IDLE
            onErrorMessage("Voice recognizer start nahi ho paya. Text se command bhejein.")
        }
    }

    private fun scheduleSilentContinue() {
        cancelPendingRetry()
        val retry = Runnable {
            if (shouldAutoContinue()) {
                startListening(lastLanguageMode)
            }
        }
        pendingRetryRunnable = retry
        mainHandler.postDelayed(retry, 320L)
    }

    private fun cancelPendingRetry() {
        pendingRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRetryRunnable = null
    }

    fun setExternalListeningState(listening: Boolean, partial: String = "") {
        if (listening) {
            _voiceState.value = VoiceState.LISTENING
            _partialText.value = partial
        } else if (_voiceState.value == VoiceState.LISTENING) {
            _voiceState.value = VoiceState.IDLE
            _partialText.value = ""
        }
    }

    fun updateExternalPartial(partial: String) {
        _partialText.value = partial
    }

    fun stopListening() {
        cancelPendingRetry()
        consecutiveSilentErrors = 0
        beepSuppressor.restore()
        runCatching { speechRecognizer?.stopListening() }
        destroyRecognizer()
        _rmsLevel.value = 0f
        if (_voiceState.value == VoiceState.LISTENING) {
            _voiceState.value = VoiceState.IDLE
        }
    }

    fun speak(
        text: String,
        enabled: Boolean,
        languageMode: String,
        speechRate: Float,
        onDone: (() -> Unit)? = null,
    ) {
        if (!enabled || !isTtsReady || text.isBlank()) {
            _voiceState.value = VoiceState.IDLE
            onDone?.invoke()
            return
        }
        applyVoiceLocale(languageMode, speechRate)
        val utteranceId = UUID.randomUUID().toString()
        if (onDone != null) {
            utteranceCallbacks[utteranceId] = onDone
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() {
        utteranceCallbacks.clear()
        runCatching { tts?.stop() }
        if (_voiceState.value == VoiceState.SPEAKING) {
            _voiceState.value = VoiceState.IDLE
        }
    }

    fun cancelAll() {
        cancelPendingRetry()
        stopSpeaking()
        stopListening()
        beepSuppressor.restore()
    }

    fun setIdle() {
        if (_voiceState.value == VoiceState.THINKING) {
            _voiceState.value = VoiceState.IDLE
        }
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
    }

    fun release() {
        cancelAll()
        runCatching {
            tts?.stop()
            tts?.shutdown()
            tts = null
        }
    }
}
