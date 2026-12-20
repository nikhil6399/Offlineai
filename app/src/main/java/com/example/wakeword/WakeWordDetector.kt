package com.example.wakeword

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Single-stream 100% local offline audio engine for seamless hands-free "Hello VANI".
 *
 * - Keeps ONE AudioRecord open across wake-word detection AND continuous conversation
 *   when Vosk is installed: zero mic ON/OFF toggling, zero beeps, zero mic conflicts.
 * - Uses SpeechEndpointDetector (VAD) for real onset debounce, click rejection, and
 *   trailing-silence end-of-speech detection.
 * - Uses an echo gate while VANI speaks so her own TTS voice never triggers commands.
 * - When Vosk is not downloaded (Acoustic DSP fallback), cleanly stops & releases
 *   AudioRecord during external SpeechRecognizer handoff so two mic holders never clash.
 */
class WakeWordDetector(
    private val context: Context,
    private val onEvent: (WakeWordEvent) -> Unit,
    private val onAudioTelemetry: (db: Float, noiseFloorDb: Float, normRms: Float) -> Unit,
    private val onEngineReady: (mode: WakeWordEngineMode, modelName: String) -> Unit,
    private val onSuppressedFalseTrigger: () -> Unit,
) {
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val isSpeakingMuted = AtomicBoolean(false)
    private val externalMicHold = AtomicBoolean(false)
    private val detectorMode = AtomicReference(DetectorMode.WAKE_WORD)
    private val resetConversationPending = AtomicBoolean(false)
    private val endpointDetector = SpeechEndpointDetector()

    private var workerThread: Thread? = null
    @Volatile
    private var config: WakeWordConfig = WakeWordConfig()
    private val matcher = WakeWordPhraseMatcher(cooldownMs = 3500L)

    fun updateConfig(newConfig: WakeWordConfig) {
        config = newConfig
    }

    fun setPaused(paused: Boolean) {
        isPaused.set(paused)
        if (paused) {
            endpointDetector.setMuted(true)
        } else if (!isSpeakingMuted.get()) {
            endpointDetector.setMuted(false, tailGuardMs = 150L)
        }
    }

    fun setMode(mode: DetectorMode) {
        detectorMode.set(mode)
        if (mode == DetectorMode.CONVERSATION) {
            resetConversationPending.set(true)
            isPaused.set(false)
            endpointDetector.setMuted(isSpeakingMuted.get(), tailGuardMs = 240L)
        } else {
            endpointDetector.resetUtterance()
        }
    }

    fun currentMode(): DetectorMode = detectorMode.get()

    fun setSpeakingMuted(muted: Boolean) {
        isSpeakingMuted.set(muted)
        endpointDetector.setMuted(muted, tailGuardMs = if (muted) 0L else 280L)
        if (!muted && detectorMode.get() == DetectorMode.CONVERSATION) {
            resetConversationPending.set(true)
        }
    }

    /**
     * Releases AudioRecord completely while fallback SpeechRecognizer owns the mic,
     * eliminating microphone resource conflicts across all Android devices.
     */
    fun setExternalMicHold(hold: Boolean) {
        externalMicHold.set(hold)
        if (hold) {
            endpointDetector.setMuted(true)
        }
    }

    fun isActive(): Boolean = isRunning.get()

    fun start(initialConfig: WakeWordConfig, startPaused: Boolean = false) {
        if (isRunning.getAndSet(true)) return
        config = initialConfig
        isPaused.set(startPaused)
        isSpeakingMuted.set(false)
        externalMicHold.set(false)
        detectorMode.set(DetectorMode.WAKE_WORD)
        endpointDetector.setMuted(startPaused, tailGuardMs = 100L)

        workerThread = Thread({
            runLoop()
        }, "vani-single-stream-audio").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    fun stop() {
        isRunning.set(false)
        isPaused.set(false)
        isSpeakingMuted.set(false)
        externalMicHold.set(false)
        endpointDetector.resetUtterance()
        workerThread?.let { t ->
            t.interrupt()
            runCatching { t.join(800L) }
        }
        workerThread = null
    }

    @SuppressLint("MissingPermission")
    private fun createAndStartAudioRecord(sampleRate: Int): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            onEvent(WakeWordEvent.Error("Is device par 16kHz AudioRecord buffer initialize nahi ho paya."))
            return null
        }

        val bufferSize = (minBuf * 2).coerceAtLeast(4096)
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        }.getOrElse {
            onEvent(WakeWordEvent.Error("Microphone access fail hua: ${it.message}"))
            return null
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            onEvent(WakeWordEvent.Error("AudioRecord initialize nahi hua. Mic permission check karein."))
            return null
        }

        return runCatching {
            record.startRecording()
            record
        }.getOrElse {
            runCatching { record.release() }
            onEvent(WakeWordEvent.Error("AudioRecord start nahi ho paya: ${it.message}"))
            null
        }
    }

    private fun releaseAudioRecord(record: AudioRecord?) {
        record ?: return
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        }
        runCatching { record.release() }
    }

    private fun runLoop() {
        val sampleRate = 16000
        var audioRecord: AudioRecord? = null
        var voskModel: Model? = null
        var wakeRecognizer: Recognizer? = null
        var conversationRecognizer: Recognizer? = null

        try {
            val activeModel = VoskModelExtractor.findActiveModel(context)
            val engineMode = if (activeModel.isReady && activeModel.directory != null) {
                runCatching {
                    voskModel = Model(activeModel.directory.absolutePath)
                    wakeRecognizer = Recognizer(
                        voskModel,
                        sampleRate.toFloat(),
                        WakeWordPhraseMatcher.VOSK_GRAMMAR_JSON,
                    ).apply { setWords(true) }
                    // Free-form recognizer shares the loaded Vosk model in memory (zero extra RAM spike)
                    conversationRecognizer = Recognizer(voskModel, sampleRate.toFloat())
                    onEngineReady(WakeWordEngineMode.VOSK_GRAMMAR, activeModel.displayName)
                    WakeWordEngineMode.VOSK_GRAMMAR
                }.getOrElse {
                    wakeRecognizer?.close()
                    conversationRecognizer?.close()
                    voskModel?.close()
                    wakeRecognizer = null
                    conversationRecognizer = null
                    voskModel = null
                    onEngineReady(WakeWordEngineMode.ACOUSTIC_DSP, "DSP Fallback")
                    WakeWordEngineMode.ACOUSTIC_DSP
                }
            } else {
                onEngineReady(WakeWordEngineMode.ACOUSTIC_DSP, "No Vosk model extracted")
                WakeWordEngineMode.ACOUSTIC_DSP
            }

            audioRecord = createAndStartAudioRecord(sampleRate) ?: run {
                isRunning.set(false)
                return
            }

            val pcmBuffer = ShortArray(1024) // ~64ms frame @ 16kHz
            var noiseFloorDb = -52f
            var lastTelemetryEmitMs = 0L
            var lastPartialEmitted = ""

            // Dual-syllable DSP state for zero-download fallback mode
            var firstBurstEndMs = 0L
            var inVoicedBurst = false
            var burstStartMs = 0L
            var burstPeakDb = -60f
            var burstAvgZcr = 0f
            var burstFrames = 0
            var burstCountInWindow = 0

            while (isRunning.get() && !Thread.currentThread().isInterrupted) {
                // Strictly yield hardware mic when external SpeechRecognizer holds ownership
                if (externalMicHold.get()) {
                    if (audioRecord != null) {
                        releaseAudioRecord(audioRecord)
                        audioRecord = null
                        onAudioTelemetry(-75f, noiseFloorDb, 0f)
                    }
                    try {
                        Thread.sleep(60L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                } else if (audioRecord == null) {
                    audioRecord = createAndStartAudioRecord(sampleRate) ?: break
                }

                val read = audioRecord.read(pcmBuffer, 0, pcmBuffer.size)
                if (read <= 0) {
                    if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                        onEvent(WakeWordEvent.Error("Microphone stream ruk gaya (code $read)."))
                        break
                    }
                    continue
                }

                // Real RMS, dB & Zero-Crossing Rate (ZCR)
                var sumSq = 0.0
                var zeroCrossings = 0
                var prev = pcmBuffer[0].toInt()
                for (i in 0 until read) {
                    val s = pcmBuffer[i].toInt()
                    sumSq += s * s
                    if ((s >= 0 && prev < 0) || (s < 0 && prev >= 0)) zeroCrossings++
                    prev = s
                }
                val rms = sqrt(sumSq / read).toFloat()
                val normRms = (rms / 9000f).coerceIn(0f, 1f)
                val db = if (rms > 1f) (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-75f, 0f) else -75f
                val zcr = zeroCrossings.toFloat() / read.toFloat()

                if (db < noiseFloorDb + 6f && !endpointDetector.isInSpeech()) {
                    noiseFloorDb = (noiseFloorDb * 0.96f + db * 0.04f).coerceIn(-68f, -28f)
                }

                val now = System.currentTimeMillis()
                val paused = isPaused.get()
                val speakingMuted = isSpeakingMuted.get()
                if (now - lastTelemetryEmitMs >= 100L) {
                    onAudioTelemetry(db, noiseFloorDb, if (paused || speakingMuted) 0f else normRms)
                    lastTelemetryEmitMs = now
                }

                if (paused || speakingMuted) {
                    if (resetConversationPending.compareAndSet(true, false)) {
                        runCatching { conversationRecognizer?.reset() }
                        lastPartialEmitted = ""
                    }
                    continue
                }

                val mode = detectorMode.get()
                val wakeRec = wakeRecognizer
                val convRec = conversationRecognizer

                if (engineMode == WakeWordEngineMode.VOSK_GRAMMAR &&
                    mode == DetectorMode.CONVERSATION &&
                    convRec != null
                ) {
                    if (resetConversationPending.compareAndSet(true, false)) {
                        runCatching { convRec.reset() }
                        lastPartialEmitted = ""
                    }

                    val vadEvent = endpointDetector.processFrame(
                        db = db,
                        noiseFloorDb = noiseFloorDb,
                        zcr = zcr,
                        sensitivity = config.sensitivity,
                        nowMs = now,
                    )
                    when (vadEvent) {
                        EndpointEvent.SpeechStarted -> onEvent(WakeWordEvent.SpeechActivity(true))
                        EndpointEvent.FalseNoiseRejected -> onSuppressedFalseTrigger()
                        else -> Unit
                    }

                    val accepted = convRec.acceptWaveForm(pcmBuffer, read)
                    if (accepted) {
                        val finalText = parseJsonField(convRec.result, "text")
                        if (finalText.isNotBlank() && finalText != "[unk]") {
                            lastPartialEmitted = ""
                            endpointDetector.resetUtterance()
                            onEvent(WakeWordEvent.SpeechActivity(false))
                            handleConversationTranscript(finalText, 0L, now)
                        }
                    } else {
                        val partial = parseJsonField(convRec.partialResult, "partial")
                        if (partial.isNotBlank() && partial != lastPartialEmitted) {
                            lastPartialEmitted = partial
                            onEvent(WakeWordEvent.ConversationPartial(partial))
                        }
                        if (vadEvent is EndpointEvent.SpeechEnded) {
                            val flushedText = parseJsonField(convRec.finalResult, "text")
                                .ifBlank { lastPartialEmitted }
                            runCatching { convRec.reset() }
                            lastPartialEmitted = ""
                            onEvent(WakeWordEvent.SpeechActivity(false))
                            if (flushedText.isNotBlank() && flushedText != "[unk]") {
                                handleConversationTranscript(flushedText, vadEvent.durationMs, now)
                            }
                        }
                    }
                } else if (engineMode == WakeWordEngineMode.VOSK_GRAMMAR && wakeRec != null) {
                    val accepted = wakeRec.acceptWaveForm(pcmBuffer, read)
                    val jsonStr = if (accepted) wakeRec.result else wakeRec.partialResult
                    val field = if (accepted) "text" else "partial"
                    val phrase = parseJsonField(jsonStr, field)
                    if (phrase.isNotBlank() && phrase != "[unk]") {
                        when (matcher.classify(phrase)) {
                            PhraseMatchType.STOP_LISTENING -> {
                                if (matcher.tryAcquireControlTrigger(now)) {
                                    onEvent(WakeWordEvent.VoiceStopCommand(phrase))
                                }
                            }
                            PhraseMatchType.RESUME_LISTENING -> {
                                if (matcher.tryAcquireControlTrigger(now)) {
                                    onEvent(WakeWordEvent.VoiceResumeCommand(phrase))
                                }
                            }
                            PhraseMatchType.WAKE_WORD -> {
                                val conf = if (accepted) 0.94f else 0.85f
                                if (matcher.tryAcquireWakeTrigger(now)) {
                                    onEvent(WakeWordEvent.Detected(phrase, conf, engineMode, now))
                                } else {
                                    onSuppressedFalseTrigger()
                                }
                            }
                            PhraseMatchType.NONE -> Unit
                        }
                    }
                } else if (mode == DetectorMode.WAKE_WORD) {
                    // Acoustic DSP Dual-Syllable Cadence Detector ("He-llo" + "Ta-ra")
                    val sensitivity = config.sensitivity.coerceIn(0.1f, 1.0f)
                    val snrThresholdDb = 17f - (sensitivity * 7f)
                    val voiceThresholdDb = (noiseFloorDb + snrThresholdDb).coerceAtLeast(-40f)
                    val isSpeechFrame = db > voiceThresholdDb && zcr in 0.02f..0.28f

                    if (isSpeechFrame) {
                        if (!inVoicedBurst) {
                            inVoicedBurst = true
                            burstStartMs = now
                            burstPeakDb = db
                            burstAvgZcr = zcr
                            burstFrames = 1
                        } else {
                            burstPeakDb = maxOf(burstPeakDb, db)
                            burstAvgZcr = (burstAvgZcr * burstFrames + zcr) / (burstFrames + 1)
                            burstFrames++
                        }
                    } else if (inVoicedBurst) {
                        val durationMs = now - burstStartMs
                        inVoicedBurst = false
                        val strongEnough = burstPeakDb > (voiceThresholdDb + 2.5f)
                        val validSyllable = durationMs in 130L..750L && strongEnough && abs(burstAvgZcr - 0.11f) < 0.16f

                        if (validSyllable) {
                            if (burstCountInWindow == 0 || (now - firstBurstEndMs) > 1700L) {
                                burstCountInWindow = 1
                                firstBurstEndMs = now
                            } else {
                                val gapMs = now - firstBurstEndMs
                                if (gapMs in 180L..1650L) {
                                    burstCountInWindow = 0
                                    if (matcher.tryAcquireWakeTrigger(now)) {
                                        onEvent(
                                            WakeWordEvent.Detected(
                                                phrase = config.wakePhrase,
                                                confidence = (0.68f + (burstPeakDb - voiceThresholdDb) / 40f).coerceIn(0.65f, 0.89f),
                                                engineMode = engineMode,
                                                timestampMs = now,
                                            )
                                        )
                                    } else {
                                        onSuppressedFalseTrigger()
                                    }
                                }
                            }
                        } else if (durationMs > 900L) {
                            burstCountInWindow = 0
                            onSuppressedFalseTrigger()
                        }
                    }

                    if (burstCountInWindow > 0 && (now - firstBurstEndMs) > 1800L) {
                        burstCountInWindow = 0
                    }
                }
            }
        } catch (_: SecurityException) {
            onEvent(WakeWordEvent.Error("Microphone permission revoke ho gayi."))
        } catch (e: Exception) {
            if (isRunning.get()) {
                onEvent(WakeWordEvent.Error(e.message ?: "Wake-word engine mein error aaya."))
            }
        } finally {
            runCatching { wakeRecognizer?.close() }
            runCatching { conversationRecognizer?.close() }
            runCatching { voskModel?.close() }
            releaseAudioRecord(audioRecord)
            isRunning.set(false)
            onAudioTelemetry(-75f, -52f, 0f)
        }
    }

    private fun handleConversationTranscript(text: String, durationMs: Long, now: Long) {
        when (matcher.classify(text)) {
            PhraseMatchType.STOP_LISTENING -> {
                if (matcher.tryAcquireControlTrigger(now)) {
                    onEvent(WakeWordEvent.VoiceStopCommand(text))
                }
            }
            else -> onEvent(WakeWordEvent.ConversationUtterance(text, durationMs))
        }
    }

    private fun parseJsonField(jsonStr: String?, key: String): String {
        if (jsonStr.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(jsonStr).optString(key, "").trim()
        }.getOrDefault("")
    }
}
