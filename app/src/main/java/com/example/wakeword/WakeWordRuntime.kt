package com.example.wakeword

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide reactive bridge connecting TaraWakeWordService (background microphone
 * foreground service) with VaniViewModel and Compose UI.
 *
 * Enforces explicit user stop semantics: once the user stops listening (via button,
 * notification, or voice command), no automatic resume or callback may restart the mic.
 */
object WakeWordRuntime {
    private val _status = MutableStateFlow(WakeWordStatusSnapshot())
    val status: StateFlow<WakeWordStatusSnapshot> = _status.asStateFlow()

    private val _events = MutableSharedFlow<WakeWordEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<WakeWordEvent> = _events.asSharedFlow()

    private val userStoppedFlag = AtomicBoolean(false)
    private val uiActiveFlag = AtomicBoolean(false)
    private var activeSessionId: Long = 0L

    fun setUiActive(active: Boolean) {
        uiActiveFlag.set(active)
    }

    fun isUiActive(): Boolean = uiActiveFlag.get()

    fun startNewAppSession(): Long {
        activeSessionId = System.currentTimeMillis()
        userStoppedFlag.set(false)
        _status.update {
            it.copy(
                sessionActive = true,
                isConversationActive = false,
                explicitlyStoppedByUser = false,
                micOwner = MicOwner.NONE,
                userSpeaking = false,
            )
        }
        return activeSessionId
    }

    fun markStartedByUser() {
        userStoppedFlag.set(false)
        _status.update {
            it.copy(
                explicitlyStoppedByUser = false,
                errorMessage = null,
            )
        }
    }

    fun markExplicitlyStoppedByUser() {
        userStoppedFlag.set(true)
        _status.update {
            it.copy(
                state = WakeWordState.STOPPED,
                isServiceRunning = false,
                isConversationActive = false,
                explicitlyStoppedByUser = true,
                micOwner = MicOwner.NONE,
                normalizedRms = 0f,
                liveDbLevel = -75f,
                userSpeaking = false,
                errorMessage = null,
            )
        }
    }

    fun isExplicitlyStoppedByUser(): Boolean = userStoppedFlag.get()

    fun canAutoResumeConversation(): Boolean {
        val s = _status.value
        return !userStoppedFlag.get() && s.isConversationActive && s.isServiceRunning
    }

    fun updateStatus(transform: (WakeWordStatusSnapshot) -> WakeWordStatusSnapshot) {
        _status.update(transform)
    }

    fun emitEvent(event: WakeWordEvent) {
        _events.tryEmit(event)
    }

    fun markStopped(error: String? = null) {
        _status.update {
            it.copy(
                state = if (error != null) WakeWordState.ERROR else WakeWordState.STOPPED,
                isServiceRunning = false,
                isConversationActive = false,
                micOwner = MicOwner.NONE,
                normalizedRms = 0f,
                liveDbLevel = -75f,
                userSpeaking = false,
                errorMessage = error,
            )
        }
    }
}
