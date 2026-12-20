package com.example

import com.example.wakeword.EndpointEvent
import com.example.wakeword.SpeechEndpointDetector
import com.example.wakeword.WakeWordRuntime
import com.example.wakeword.WakeWordState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreePipelineTest {

    @Test
    fun endpointDetector_rejectsClickAndDetectsFullUtterance() {
        val vad = SpeechEndpointDetector(
            onsetHoldMs = 120L,
            silenceTimeoutMs = 1000L,
            minSpeechDurationMs = 250L,
            maxUtteranceMs = 10_000L,
        )

        // Short click spike (40 ms) should be rejected
        assertEquals(EndpointEvent.None, vad.processFrame(db = -20f, noiseFloorDb = -52f, zcr = 0.12f, sensitivity = 0.7f, nowMs = 100L))
        assertEquals(EndpointEvent.FalseNoiseRejected, vad.processFrame(db = -55f, noiseFloorDb = -52f, zcr = 0.05f, sensitivity = 0.7f, nowMs = 140L))

        // Real speech sustained past onsetHoldMs
        vad.processFrame(db = -18f, noiseFloorDb = -52f, zcr = 0.11f, sensitivity = 0.7f, nowMs = 500L)
        assertEquals(EndpointEvent.SpeechStarted, vad.processFrame(db = -16f, noiseFloorDb = -52f, zcr = 0.12f, sensitivity = 0.7f, nowMs = 640L))
        assertTrue(vad.isInSpeech())

        // Continue speaking
        assertEquals(EndpointEvent.None, vad.processFrame(db = -19f, noiseFloorDb = -52f, zcr = 0.10f, sensitivity = 0.7f, nowMs = 1100L))

        // Short mid-sentence pause (500ms) must NOT cut off utterance
        assertEquals(EndpointEvent.None, vad.processFrame(db = -55f, noiseFloorDb = -52f, zcr = 0.04f, sensitivity = 0.7f, nowMs = 1600L))

        // Trailing silence >= 1000ms cleanly emits SpeechEnded
        val endEvent = vad.processFrame(db = -56f, noiseFloorDb = -52f, zcr = 0.04f, sensitivity = 0.7f, nowMs = 2150L)
        assertTrue(endEvent is EndpointEvent.SpeechEnded)
        assertFalse(vad.isInSpeech())
    }

    @Test
    fun endpointDetector_mutesDuringTtsAndTailGuard() {
        val vad = SpeechEndpointDetector()
        vad.setMuted(true, nowMs = 1000L)
        assertEquals(EndpointEvent.None, vad.processFrame(db = -10f, noiseFloorDb = -52f, zcr = 0.10f, sensitivity = 0.9f, nowMs = 1200L))
        assertEquals(EndpointEvent.None, vad.processFrame(db = -10f, noiseFloorDb = -52f, zcr = 0.10f, sensitivity = 0.9f, nowMs = 1400L))

        // Unmute with 220ms echo tail guard
        vad.setMuted(false, nowMs = 2000L, tailGuardMs = 220L)
        assertEquals(EndpointEvent.None, vad.processFrame(db = -10f, noiseFloorDb = -52f, zcr = 0.10f, sensitivity = 0.9f, nowMs = 2150L))
        // After tail guard expires, speech is detected again
        assertEquals(EndpointEvent.None, vad.processFrame(db = -12f, noiseFloorDb = -52f, zcr = 0.10f, sensitivity = 0.9f, nowMs = 2300L))
        assertEquals(EndpointEvent.SpeechStarted, vad.processFrame(db = -12f, noiseFloorDb = -52f, zcr = 0.10f, sensitivity = 0.9f, nowMs = 2460L))
    }

    @Test
    fun wakeWordRuntime_neverAutoResumesAfterExplicitUserStop() {
        WakeWordRuntime.startNewAppSession()
        WakeWordRuntime.updateStatus {
            it.copy(
                state = WakeWordState.CONVERSATION_LISTENING,
                isServiceRunning = true,
                isConversationActive = true,
            )
        }
        assertTrue(WakeWordRuntime.canAutoResumeConversation())

        // Explicit user Stop permanently blocks auto-resume until user starts again
        WakeWordRuntime.markExplicitlyStoppedByUser()
        assertTrue(WakeWordRuntime.isExplicitlyStoppedByUser())
        assertFalse(WakeWordRuntime.canAutoResumeConversation())

        // Explicit user Start clears flag cleanly
        WakeWordRuntime.markStartedByUser()
        assertFalse(WakeWordRuntime.isExplicitlyStoppedByUser())
    }
}
