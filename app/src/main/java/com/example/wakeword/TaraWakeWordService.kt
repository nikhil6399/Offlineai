package com.example.wakeword

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Android-compliant microphone foreground service powering continuous, screen-off
 * offline hands-free voice operation for "Hello TARA".
 *
 * Guarantees:
 * - Zero auto-restart once the user explicitly stops listening.
 * - Persistent low-priority silent notification with explicit Stop Listening button.
 * - Clean mic arbitration between single-stream Vosk mode and fallback SpeechRecognizer.
 */
class TaraWakeWordService : Service() {

    private var detector: WakeWordDetector? = null
    private var backgroundExecutor: BackgroundCommandExecutor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentConfig: WakeWordConfig = WakeWordConfig()
    private var lastNotificationStatus: String? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        backgroundExecutor = BackgroundCommandExecutor(
            context = applicationContext,
            onStatusMessage = { msg ->
                lastNotificationStatus = msg
                updateNotification(WakeWordRuntime.status.value.state)
            },
            onSetSpeakingMuted = { muted ->
                detector?.setSpeakingMuted(muted)
                if (muted) {
                    updateNotification(WakeWordState.SPEAKING)
                }
            },
            onResumeListening = {
                if (!WakeWordRuntime.isExplicitlyStoppedByUser()) {
                    detector?.setExternalMicHold(false)
                    detector?.setSpeakingMuted(false)
                    detector?.setMode(DetectorMode.CONVERSATION)
                    detector?.setPaused(false)
                    WakeWordRuntime.updateStatus {
                        it.copy(
                            state = WakeWordState.CONVERSATION_LISTENING,
                            isConversationActive = true,
                            micOwner = MicOwner.WAKE_WORD_SERVICE,
                        )
                    }
                    updateNotification(WakeWordState.CONVERSATION_LISTENING)
                }
            },
        )
        initDetector()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Never restart automatically if the user explicitly stopped the session
        if (intent == null && WakeWordRuntime.isExplicitlyStoppedByUser()) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                WakeWordRuntime.markExplicitlyStoppedByUser()
                stopWakeWordAndSelf(preserveUserStop = true)
                return START_NOT_STICKY
            }
            ACTION_PAUSE_BY_VOICE -> {
                detector?.setPaused(true)
                detector?.setMode(DetectorMode.WAKE_WORD)
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = WakeWordState.PAUSED_BY_VOICE,
                        isConversationActive = false,
                        normalizedRms = 0f,
                        userSpeaking = false,
                    )
                }
                updateNotification(WakeWordState.PAUSED_BY_VOICE)
                return START_NOT_STICKY
            }
            ACTION_PAUSE_FOR_CONVERSATION -> {
                detector?.setExternalMicHold(true)
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = WakeWordState.CONVERSATION_LISTENING,
                        isConversationActive = true,
                        micOwner = MicOwner.SPEECH_RECOGNIZER,
                        normalizedRms = 0f,
                    )
                }
                updateNotification(WakeWordState.CONVERSATION_LISTENING)
                return START_NOT_STICKY
            }
            ACTION_ENTER_CONVERSATION -> {
                if (WakeWordRuntime.isExplicitlyStoppedByUser()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                detector?.setExternalMicHold(false)
                detector?.setSpeakingMuted(false)
                detector?.setMode(DetectorMode.CONVERSATION)
                detector?.setPaused(false)
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = WakeWordState.CONVERSATION_LISTENING,
                        isConversationActive = true,
                        micOwner = MicOwner.WAKE_WORD_SERVICE,
                        errorMessage = null,
                    )
                }
                updateNotification(WakeWordState.CONVERSATION_LISTENING)
                return START_NOT_STICKY
            }
            ACTION_SPEAKING_MUTE -> {
                val muted = intent.getBooleanExtra(EXTRA_MUTED, true)
                detector?.setSpeakingMuted(muted)
                val nextState = when {
                    muted -> WakeWordState.SPEAKING
                    WakeWordRuntime.status.value.isConversationActive -> WakeWordState.CONVERSATION_LISTENING
                    else -> WakeWordState.LISTENING
                }
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = nextState,
                        normalizedRms = if (muted) 0f else it.normalizedRms,
                        userSpeaking = false,
                    )
                }
                updateNotification(nextState)
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                if (WakeWordRuntime.isExplicitlyStoppedByUser()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                detector?.setExternalMicHold(false)
                detector?.setSpeakingMuted(false)
                detector?.setMode(DetectorMode.WAKE_WORD)
                detector?.setPaused(false)
                if (detector?.isActive() != true) {
                    if (!startForegroundSafe()) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    acquireWakeLock()
                    detector?.start(currentConfig, startPaused = false)
                }
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = WakeWordState.LISTENING,
                        isConversationActive = false,
                        micOwner = MicOwner.WAKE_WORD_SERVICE,
                        errorMessage = null,
                    )
                }
                updateNotification(WakeWordState.LISTENING)
                return START_NOT_STICKY
            }
            ACTION_UPDATE_SENSITIVITY -> {
                val sens = intent.getFloatExtra(EXTRA_SENSITIVITY, currentConfig.sensitivity)
                currentConfig = currentConfig.copy(sensitivity = sens.coerceIn(0.1f, 1.0f))
                detector?.updateConfig(currentConfig)
                return START_NOT_STICKY
            }
            else -> {
                WakeWordRuntime.markStartedByUser()
                val sens = intent?.getFloatExtra(EXTRA_SENSITIVITY, 0.65f) ?: 0.65f
                currentConfig = currentConfig.copy(sensitivity = sens.coerceIn(0.1f, 1.0f))
                if (!startForegroundSafe()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                acquireWakeLock()
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = WakeWordState.INITIALIZING,
                        isServiceRunning = true,
                        isConversationActive = false,
                        explicitlyStoppedByUser = false,
                        micOwner = MicOwner.WAKE_WORD_SERVICE,
                        errorMessage = null,
                    )
                }
                detector?.start(currentConfig, startPaused = false)
                return START_NOT_STICKY
            }
        }
    }

    private fun initDetector() {
        detector = WakeWordDetector(
            context = applicationContext,
            onEngineReady = { mode, modelName ->
                WakeWordRuntime.updateStatus {
                    it.copy(
                        state = if (it.isConversationActive) WakeWordState.CONVERSATION_LISTENING else WakeWordState.LISTENING,
                        engineMode = mode,
                        voskModelInstalled = mode == WakeWordEngineMode.VOSK_GRAMMAR,
                        voskModelName = modelName,
                        isServiceRunning = true,
                        micOwner = MicOwner.WAKE_WORD_SERVICE,
                        errorMessage = null,
                    )
                }
                updateNotification(WakeWordRuntime.status.value.state)
            },
            onAudioTelemetry = { db, floorDb, normRms ->
                WakeWordRuntime.updateStatus {
                    it.copy(
                        liveDbLevel = db,
                        noiseFloorDb = floorDb,
                        normalizedRms = normRms,
                    )
                }
            },
            onSuppressedFalseTrigger = {
                WakeWordRuntime.updateStatus {
                    it.copy(suppressedCount = it.suppressedCount + 1)
                }
            },
            onEvent = { event ->
                when (event) {
                    is WakeWordEvent.Detected -> {
                        if (WakeWordRuntime.isExplicitlyStoppedByUser()) return@WakeWordDetector
                        if (event.engineMode == WakeWordEngineMode.VOSK_GRAMMAR) {
                            // Keep SINGLE AudioRecord alive; just mute while TARA greets!
                            detector?.setSpeakingMuted(true)
                        } else {
                            // Fallback mode: release AudioRecord before SpeechRecognizer opens mic
                            detector?.setExternalMicHold(true)
                        }
                        WakeWordRuntime.updateStatus {
                            it.copy(
                                state = WakeWordState.TRIGGERED,
                                isConversationActive = true,
                                triggerCount = it.triggerCount + 1,
                                lastDetectedPhrase = event.phrase,
                                lastTriggeredAtMs = event.timestampMs,
                                micOwner = if (event.engineMode == WakeWordEngineMode.VOSK_GRAMMAR) {
                                    MicOwner.WAKE_WORD_SERVICE
                                } else {
                                    MicOwner.SPEECH_RECOGNIZER
                                },
                            )
                        }
                        updateNotification(WakeWordState.CONVERSATION_LISTENING)
                        if (WakeWordRuntime.isUiActive()) {
                            WakeWordRuntime.emitEvent(event)
                        } else if (event.engineMode == WakeWordEngineMode.VOSK_GRAMMAR) {
                            // Headless background / screen-off greeting + auto-conversation!
                            backgroundExecutor?.handleWakeGreeting()
                        } else {
                            WakeWordRuntime.emitEvent(event)
                        }
                    }
                    is WakeWordEvent.ConversationPartial -> {
                        WakeWordRuntime.emitEvent(event)
                    }
                    is WakeWordEvent.ConversationUtterance -> {
                        if (WakeWordRuntime.isExplicitlyStoppedByUser()) return@WakeWordDetector
                        // Mute during processing + TTS reply without stopping AudioRecord
                        detector?.setSpeakingMuted(true)
                        if (WakeWordRuntime.isUiActive()) {
                            WakeWordRuntime.emitEvent(event)
                        } else {
                            // Execute task directly in background even while user is inside another app!
                            backgroundExecutor?.handleBackgroundUtterance(event.text)
                        }
                    }
                    is WakeWordEvent.SpeechActivity -> {
                        WakeWordRuntime.updateStatus { it.copy(userSpeaking = event.speaking) }
                        WakeWordRuntime.emitEvent(event)
                    }
                    is WakeWordEvent.VoiceStopCommand -> {
                        // Explicit stop by voice: never auto-restart!
                        WakeWordRuntime.markExplicitlyStoppedByUser()
                        WakeWordRuntime.emitEvent(event)
                        stopWakeWordAndSelf(preserveUserStop = true)
                    }
                    is WakeWordEvent.VoiceResumeCommand -> {
                        if (!WakeWordRuntime.isExplicitlyStoppedByUser()) {
                            detector?.setPaused(false)
                            WakeWordRuntime.updateStatus {
                                it.copy(state = WakeWordState.LISTENING, errorMessage = null)
                            }
                            updateNotification(WakeWordState.LISTENING)
                            WakeWordRuntime.emitEvent(event)
                        }
                    }
                    is WakeWordEvent.Error -> {
                        WakeWordRuntime.emitEvent(event)
                        WakeWordRuntime.markStopped(event.message)
                        stopWakeWordAndSelf(preserveError = true)
                    }
                }
            },
        )
    }

    private fun startForegroundSafe(): Boolean {
        val notification = buildNotification(WakeWordState.INITIALIZING)
        return runCatching {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            true
        }.getOrElse { ex ->
            WakeWordRuntime.markStopped("Background mic start blocked by Android: ${ex.message}")
            false
        }
    }

    private fun updateNotification(state: WakeWordState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(state)) }
    }

    private fun buildNotification(state: WakeWordState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopPending = PendingIntent.getService(
            this,
            101,
            Intent(this, TaraWakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val isPaused = state == WakeWordState.PAUSED_BY_VOICE
        val toggleActionIntent = Intent(this, TaraWakeWordService::class.java).setAction(
            if (isPaused) ACTION_RESUME else ACTION_PAUSE_BY_VOICE
        )
        val togglePending = PendingIntent.getService(
            this,
            102,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snap = WakeWordRuntime.status.value
        val contentText = when (state) {
            WakeWordState.PAUSED_BY_VOICE -> getString(R.string.wake_word_notif_paused)
            WakeWordState.CONVERSATION_LISTENING, WakeWordState.PAUSED_FOR_CONVERSATION, WakeWordState.TRIGGERED ->
                lastNotificationStatus ?: getString(R.string.wake_word_notif_conversation)
            WakeWordState.SPEAKING -> lastNotificationStatus ?: getString(R.string.wake_word_notif_speaking)
            else -> if (snap.engineMode == WakeWordEngineMode.VOSK_GRAMMAR) {
                getString(R.string.wake_word_notif_text_vosk)
            } else {
                getString(R.string.wake_word_notif_text_dsp)
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.wake_word_notif_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPending)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(if (isPaused) R.string.wake_word_action_resume else R.string.wake_word_action_pause),
                togglePending,
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.wake_word_action_stop),
                stopPending,
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wake_word_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.wake_word_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tara:wakeword_lock").apply {
            setReferenceCounted(false)
            acquire(60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun stopWakeWordAndSelf(
        preserveError: Boolean = false,
        preserveUserStop: Boolean = false,
    ) {
        detector?.stop()
        releaseWakeLock()
        if (!preserveError && !preserveUserStop) {
            WakeWordRuntime.markStopped(null)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        detector?.stop()
        detector = null
        backgroundExecutor?.release()
        backgroundExecutor = null
        releaseWakeLock()
        if (WakeWordRuntime.status.value.state != WakeWordState.ERROR &&
            !WakeWordRuntime.isExplicitlyStoppedByUser()
        ) {
            WakeWordRuntime.markStopped(null)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "tara_wake_word_channel"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_START = "com.example.wakeword.ACTION_START"
        const val ACTION_STOP = "com.example.wakeword.ACTION_STOP"
        const val ACTION_PAUSE_BY_VOICE = "com.example.wakeword.ACTION_PAUSE_BY_VOICE"
        const val ACTION_PAUSE_FOR_CONVERSATION = "com.example.wakeword.ACTION_PAUSE_FOR_CONVERSATION"
        const val ACTION_ENTER_CONVERSATION = "com.example.wakeword.ACTION_ENTER_CONVERSATION"
        const val ACTION_SPEAKING_MUTE = "com.example.wakeword.ACTION_SPEAKING_MUTE"
        const val ACTION_RESUME = "com.example.wakeword.ACTION_RESUME"
        const val ACTION_UPDATE_SENSITIVITY = "com.example.wakeword.ACTION_UPDATE_SENSITIVITY"
        const val EXTRA_SENSITIVITY = "extra_sensitivity"
        const val EXTRA_MUTED = "extra_muted"

        fun start(context: Context, sensitivity: Float) {
            WakeWordRuntime.markStartedByUser()
            val intent = Intent(context, TaraWakeWordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SENSITIVITY, sensitivity)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun sendAction(
            context: Context,
            action: String,
            sensitivity: Float? = null,
            muted: Boolean? = null,
        ) {
            val intent = Intent(context, TaraWakeWordService::class.java).apply {
                this.action = action
                if (sensitivity != null) putExtra(EXTRA_SENSITIVITY, sensitivity)
                if (muted != null) putExtra(EXTRA_MUTED, muted)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TaraWakeWordService::class.java).setAction(ACTION_STOP)
            runCatching { context.stopService(intent) }
        }
    }
}
