package com.example.wakeword

/**
 * Pure on-device Voice Activity & Speech Endpoint Detector (VAD).
 * Distinguishes real spoken sentences from brief clicks, ticks, pops, or background hum,
 * and signals clean end-of-speech after a natural trailing silence window.
 */
sealed interface EndpointEvent {
    data object None : EndpointEvent
    data object SpeechStarted : EndpointEvent
    data class SpeechEnded(val durationMs: Long) : EndpointEvent
    data object FalseNoiseRejected : EndpointEvent
}

class SpeechEndpointDetector(
    private val onsetHoldMs: Long = 120L,
    private val silenceTimeoutMs: Long = 1150L,
    private val minSpeechDurationMs: Long = 260L,
    private val maxUtteranceMs: Long = 12_000L,
) {
    private var inSpeech = false
    private var candidateStartMs = 0L
    private var speechStartMs = 0L
    private var lastVoiceMs = 0L
    private var peakDb = -75f
    private var muted = false
    private var unmuteAfterMs = 0L

    fun setMuted(isMuted: Boolean, nowMs: Long = System.currentTimeMillis(), tailGuardMs: Long = 220L) {
        if (isMuted) {
            muted = true
            resetUtterance()
        } else {
            muted = false
            unmuteAfterMs = nowMs + tailGuardMs
        }
    }

    fun isInSpeech(): Boolean = inSpeech

    fun resetUtterance() {
        inSpeech = false
        candidateStartMs = 0L
        speechStartMs = 0L
        lastVoiceMs = 0L
        peakDb = -75f
    }

    fun processFrame(
        db: Float,
        noiseFloorDb: Float,
        zcr: Float,
        sensitivity: Float,
        nowMs: Long,
    ): EndpointEvent {
        if (muted || nowMs < unmuteAfterMs) {
            return EndpointEvent.None
        }

        val clampedSens = sensitivity.coerceIn(0.1f, 1.0f)
        // Adaptive threshold above ambient noise floor: ~14 dB (strict) .. ~8.5 dB (sensitive)
        val marginDb = 14.5f - (clampedSens * 6f)
        val startThresholdDb = (noiseFloorDb + marginDb).coerceAtLeast(-42f)
        val holdThresholdDb = startThresholdDb - 3.5f // hysteresis avoids mid-word chopping
        val voicedZcr = zcr in 0.015f..0.34f

        val isVoiceFrame = if (inSpeech) {
            db > holdThresholdDb && zcr in 0.01f..0.38f
        } else {
            db > startThresholdDb && voicedZcr
        }

        if (!inSpeech) {
            if (isVoiceFrame) {
                if (candidateStartMs == 0L) {
                    candidateStartMs = nowMs
                    peakDb = db
                } else {
                    peakDb = maxOf(peakDb, db)
                    if (nowMs - candidateStartMs >= onsetHoldMs) {
                        inSpeech = true
                        speechStartMs = candidateStartMs
                        lastVoiceMs = nowMs
                        return EndpointEvent.SpeechStarted
                    }
                }
            } else if (candidateStartMs != 0L) {
                // Short click/pop/tick rejected cleanly
                val hadBriefSpike = (nowMs - candidateStartMs) >= 20L
                candidateStartMs = 0L
                peakDb = -75f
                if (hadBriefSpike) return EndpointEvent.FalseNoiseRejected
            }
            return EndpointEvent.None
        }

        // Currently in an active spoken utterance
        if (isVoiceFrame) {
            lastVoiceMs = nowMs
            peakDb = maxOf(peakDb, db)
        }

        val totalDuration = nowMs - speechStartMs
        val trailingSilence = nowMs - lastVoiceMs

        if (totalDuration >= maxUtteranceMs || trailingSilence >= silenceTimeoutMs) {
            val spokenMs = (lastVoiceMs - speechStartMs).coerceAtLeast(0L)
            resetUtterance()
            return if (spokenMs >= minSpeechDurationMs) {
                EndpointEvent.SpeechEnded(spokenMs)
            } else {
                EndpointEvent.FalseNoiseRejected
            }
        }
        return EndpointEvent.None
    }
}
