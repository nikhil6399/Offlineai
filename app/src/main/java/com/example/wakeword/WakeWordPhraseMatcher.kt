package com.example.wakeword

import java.util.Locale

enum class PhraseMatchType {
    NONE,
    WAKE_WORD,
    STOP_LISTENING,
    RESUME_LISTENING,
}

/**
 * Deterministic phrase matcher + cooldown debounce gate shared between
 * the Vosk grammar spotter and the HinglishIntentEngine so false activations
 * and repeated triggers are prevented cleanly.
 */
class WakeWordPhraseMatcher(
    private val cooldownMs: Long = 3500L,
) {
    private var lastWakeTriggerMs: Long = 0L
    private var lastControlTriggerMs: Long = 0L

    private val wakePhrases = listOf(
        "hello tara",
        "hello tara ji",
        "helo tara",
        "hallo tara",
        "hey tara",
        "hi tara",
        "hello tarah",
        "hello terra",
        "हेलो तारा",
        "हेल्लो तारा",
        "हैलो तारा",
        "तारा सुनो",
    )

    private val stopPhrases = listOf(
        "stop listening",
        "pause listening",
        "mute wake word",
        "wake word band karo",
        "wake word off",
        "listening band karo",
        "suno band karo",
        "sunna band karo",
        "hello tara band karo",
        "voice mode band karo",
        "voice mode off",
        "stop voice mode",
        "always on band karo",
        "tara chup ho jao",
        "सुनना बंद करो",
        "लिसनिंग बंद करो",
        "वॉइस मोड बंद करो",
    )

    private val resumePhrases = listOf(
        "resume listening",
        "start listening",
        "wake word chalu karo",
        "wake word on",
        "listening chalu karo",
        "voice mode on",
        "voice mode chalu karo",
        "suno chalu karo",
        "sunna chalu karo",
        "hello tara chalu karo",
        "सुनना चालू करो",
        "लिसनिंग चालू करो",
        "वॉइस मोड चालू करो",
    )

    fun classify(rawText: String): PhraseMatchType {
        val normalized = rawText
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (normalized.isEmpty() || normalized == "[unk]") return PhraseMatchType.NONE

        if (stopPhrases.any { normalized.contains(it) }) return PhraseMatchType.STOP_LISTENING
        if (resumePhrases.any { normalized.contains(it) }) return PhraseMatchType.RESUME_LISTENING
        if (wakePhrases.any { normalized.contains(it) }) return PhraseMatchType.WAKE_WORD

        // Phonetic/fuzzy fallback for STT mishearings like "helo tarah", "hellow tera", "halo tara"
        val corrected = com.example.core.PhoneticNormalizer.correct(normalized).correctedText
            .lowercase(Locale.ROOT)
        if (corrected != normalized) {
            if (stopPhrases.any { corrected.contains(it) }) return PhraseMatchType.STOP_LISTENING
            if (resumePhrases.any { corrected.contains(it) }) return PhraseMatchType.RESUME_LISTENING
            if (wakePhrases.any { corrected.contains(it) }) return PhraseMatchType.WAKE_WORD
        }
        return PhraseMatchType.NONE
    }

    /**
     * Returns true only when outside the refractory cooldown window.
     */
    fun tryAcquireWakeTrigger(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs - lastWakeTriggerMs < cooldownMs) return false
        lastWakeTriggerMs = nowMs
        return true
    }

    fun tryAcquireControlTrigger(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs - lastControlTriggerMs < 2000L) return false
        lastControlTriggerMs = nowMs
        return true
    }

    fun resetCooldown() {
        lastWakeTriggerMs = 0L
        lastControlTriggerMs = 0L
    }

    companion object {
        const val VOSK_GRAMMAR_JSON = """[
            "hello tara",
            "hello tara ji",
            "hey tara",
            "hi tara",
            "hello terra",
            "stop listening",
            "pause listening",
            "resume listening",
            "start listening",
            "suno band karo",
            "suno chalu karo",
            "[unk]"
        ]"""
    }
}
