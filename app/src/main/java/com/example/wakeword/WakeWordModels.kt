package com.example.wakeword

enum class WakeWordState {
    STOPPED,
    INITIALIZING,
    LISTENING,
    CONVERSATION_LISTENING,
    SPEAKING,
    PAUSED_BY_VOICE,
    PAUSED_FOR_CONVERSATION,
    TRIGGERED,
    ERROR,
}

enum class DetectorMode {
    WAKE_WORD,
    CONVERSATION,
}

enum class MicOwner {
    NONE,
    WAKE_WORD_SERVICE,
    SPEECH_RECOGNIZER,
}

enum class WakeWordEngineMode(val label: String, val detail: String) {
    VOSK_GRAMMAR(
        label = "Vosk Offline Single-Stream",
        detail = "Continuous on-device wake-word + conversation • Zero beep, zero cloud upload",
    ),
    ACOUSTIC_DSP(
        label = "Acoustic DSP Spotter",
        detail = "Local PCM cadence detector + beep-suppressed hands-free handoff",
    ),
}

data class WakeWordConfig(
    val wakePhrase: String = "Hello TARA",
    val greetingHindi: String = "जी, बताइए!",
    val sensitivity: Float = 0.65f, // 0.1 (strict) .. 1.0 (sensitive)
    val cooldownMs: Long = 3500L,
    val resumeAfterConversation: Boolean = true,
)

data class WakeWordStatusSnapshot(
    val state: WakeWordState = WakeWordState.STOPPED,
    val engineMode: WakeWordEngineMode = WakeWordEngineMode.ACOUSTIC_DSP,
    val voskModelInstalled: Boolean = false,
    val voskModelName: String = "None extracted",
    val isServiceRunning: Boolean = false,
    val isConversationActive: Boolean = false,
    val explicitlyStoppedByUser: Boolean = false,
    val micOwner: MicOwner = MicOwner.NONE,
    val liveDbLevel: Float = -60f,
    val noiseFloorDb: Float = -52f,
    val normalizedRms: Float = 0f,
    val triggerCount: Int = 0,
    val suppressedCount: Int = 0,
    val lastDetectedPhrase: String = "",
    val lastTriggeredAtMs: Long = 0L,
    val errorMessage: String? = null,
    val sessionActive: Boolean = false,
    val userSpeaking: Boolean = false,
)

sealed interface WakeWordEvent {
    data class Detected(
        val phrase: String,
        val confidence: Float,
        val engineMode: WakeWordEngineMode,
        val timestampMs: Long = System.currentTimeMillis(),
    ) : WakeWordEvent

    data class ConversationPartial(val text: String) : WakeWordEvent
    data class ConversationUtterance(val text: String, val durationMs: Long) : WakeWordEvent
    data class SpeechActivity(val speaking: Boolean) : WakeWordEvent
    data class VoiceStopCommand(val phrase: String) : WakeWordEvent
    data class VoiceResumeCommand(val phrase: String) : WakeWordEvent
    data class Error(val message: String) : WakeWordEvent
}
