package com.example

import com.example.core.HinglishIntentEngine
import com.example.wakeword.PhraseMatchType
import com.example.wakeword.WakeWordPhraseMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WakeWordPhraseMatcherTest {

    @Test
    fun matchesHelloTaraAndVariants() {
        val matcher = WakeWordPhraseMatcher(cooldownMs = 3500L)
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("Hello TARA"))
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("hello tara ji"))
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("hey tara"))
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("हेलो तारा"))
        assertEquals(PhraseMatchType.NONE, matcher.classify("[unk]"))
        assertEquals(PhraseMatchType.NONE, matcher.classify("good morning friend"))
    }

    @Test
    fun matchesStopAndResumeCommands() {
        val matcher = WakeWordPhraseMatcher()
        assertEquals(PhraseMatchType.STOP_LISTENING, matcher.classify("stop listening"))
        assertEquals(PhraseMatchType.STOP_LISTENING, matcher.classify("suno band karo"))
        assertEquals(PhraseMatchType.RESUME_LISTENING, matcher.classify("resume listening"))
        assertEquals(PhraseMatchType.RESUME_LISTENING, matcher.classify("suno chalu karo"))
    }

    @Test
    fun preventsRepeatedTriggersWithinCooldown() {
        val matcher = WakeWordPhraseMatcher(cooldownMs = 3500L)
        assertTrue(matcher.tryAcquireWakeTrigger(nowMs = 10_000L))
        assertFalse(matcher.tryAcquireWakeTrigger(nowMs = 11_000L))
        assertFalse(matcher.tryAcquireWakeTrigger(nowMs = 13_499L))
        assertTrue(matcher.tryAcquireWakeTrigger(nowMs = 13_500L))
    }

    @Test
    fun intentEngineReturnsHindiGreetingForHelloTara() {
        val engine = HinglishIntentEngine()
        val parsed = engine.parse("Hello TARA")
        assertEquals("WAKEWORD_GREET", parsed.cmd)
        assertEquals("जी, बताइए!", parsed.replyHint)
    }

    @Test
    fun intentEngineParsesStopAndResumeWakeWordCommands() {
        val engine = HinglishIntentEngine()
        assertEquals("WAKEWORD_STOP", engine.parse("stop listening").cmd)
        assertEquals("WAKEWORD_RESUME", engine.parse("resume listening").cmd)
    }
}
