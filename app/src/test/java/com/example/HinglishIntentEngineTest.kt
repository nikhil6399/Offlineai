package com.example

import com.example.core.HinglishIntentEngine
import com.example.data.local.CustomShortcutEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HinglishIntentEngineTest {
    private val engine = HinglishIntentEngine()

    @Test
    fun parsesTorchHinglishCommand() {
        val result = engine.parse("Bhaiya zara torch on karna")
        assertEquals("TORCH_ON", result.cmd)
        assertTrue(result.jsonPayload.contains("\"cmd\":\"TORCH_ON\""))
    }

    @Test
    fun parsesBatteryLowBrightnessCommand() {
        val result = engine.parse("battery kam hai brightness ghatao")
        assertEquals("BRIGHTNESS", result.cmd)
        assertEquals("20", result.params["level"])
    }

    @Test
    fun parsesSleepAlarmCommand() {
        val result = engine.parse("neend aa rahi hai subah 7 baje alarm lagao")
        assertEquals("ALARM", result.cmd)
        assertEquals("07:00", result.params["time"])
    }

    @Test
    fun parsesOpenAppCommand() {
        val result = engine.parse("YouTube kholo")
        assertEquals("OPEN_APP", result.cmd)
        assertEquals("youtube", result.params["app"])
    }

    @Test
    fun parsesCustomContactShortcut() {
        val shortcut = CustomShortcutEntity(
            id = 1,
            triggerPhrase = "mummy",
            label = "Mummy",
            actionType = "CONTACT_CALL",
            targetValue = "+919876543210",
        )
        val result = engine.parse("Mummy ko call laga do", customShortcuts = listOf(shortcut))
        assertEquals("CALL", result.cmd)
        assertEquals("+919876543210", result.params["number"])
    }

    @Test
    fun parsesTimerCommand() {
        val result = engine.parse("5 minute ka timer lagao")
        assertEquals("TIMER", result.cmd)
        assertEquals("300", result.params["seconds"])
    }

    @Test
    fun solvesHinglishMathAndPercentage() {
        val sum = engine.parse("25 + 48 kitna hota hai")
        assertEquals("CALC_RESULT", sum.cmd)
        assertEquals("73", sum.params["result"])

        val pct = engine.parse("1200 ka 18% kitna hai")
        assertEquals("CALC_RESULT", pct.cmd)
        assertEquals("216", pct.params["result"])
    }

    @Test
    fun parsesYoutubeMapsAndHindiHalfHourAlarm() {
        val yt = engine.parse("YouTube par arijit singh chalao")
        assertEquals("YOUTUBE_SEARCH", yt.cmd)
        assertTrue(yt.params["query"].orEmpty().contains("arijit singh"))

        val maps = engine.parse("nearby hospital dikhao")
        assertEquals("MAPS_SEARCH", maps.cmd)
        assertTrue(maps.params["query"].orEmpty().contains("hospital"))

        val alarm = engine.parse("subah saade paanch baje alarm lagao")
        assertEquals("ALARM", alarm.cmd)
        assertEquals("05:30", alarm.params["time"])
    }

    @Test
    fun routesOpenEndedQuestionToAiQuery() {
        val q = engine.parse("Explain quantum entanglement simply")
        assertEquals("AI_QUERY", q.cmd)
    }
}
