package com.example

import com.example.core.HinglishIntentEngine
import com.example.data.local.CustomShortcutEntity
import com.example.wakeword.PhraseMatchType
import com.example.wakeword.WakeWordPhraseMatcher
import com.example.wakeword.WakeWordRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaCallAndBackgroundTest {
    private val engine = HinglishIntentEngine()
    private val matcher = WakeWordPhraseMatcher()

    @After
    fun tearDown() {
        WakeWordRuntime.setUiActive(false)
    }

    @Test
    fun parsesPlayVideoAcrossAllSupportedApps() {
        val spotify = engine.parse("Spotify par arijit singh play karo")
        assertEquals("PLAY_VIDEO", spotify.cmd)
        assertEquals("spotify", spotify.params["app"])
        assertTrue(spotify.params["query"].orEmpty().contains("arijit singh"))

        val vlc = engine.parse("VLC mein video chalao")
        assertEquals("PLAY_VIDEO", vlc.cmd)
        assertEquals("vlc", vlc.params["app"])

        val mx = engine.parse("MX Player par movie chalao")
        assertEquals("PLAY_VIDEO", mx.cmd)
        assertEquals("mx player", mx.params["app"])

        val jio = engine.parse("JioCinema par cricket match lagao")
        assertEquals("PLAY_VIDEO", jio.cmd)
        assertEquals("jiocinema", jio.params["app"])

        val hotstar = engine.parse("Hotstar pe movie dekho")
        assertEquals("PLAY_VIDEO", hotstar.cmd)
        assertEquals("hotstar", hotstar.params["app"])

        val prime = engine.parse("Prime Video par Mirzapur play karo")
        assertEquals("PLAY_VIDEO", prime.cmd)
        assertEquals("prime video", prime.params["app"])

        val insta = engine.parse("Instagram reels chalao")
        assertEquals("PLAY_VIDEO", insta.cmd)
        assertEquals("instagram", insta.params["app"])

        val gallery = engine.parse("Gallery mein mera video chalao")
        assertEquals("PLAY_VIDEO", gallery.cmd)
        assertEquals("gallery", gallery.params["app"])
    }

    @Test
    fun parsesUniversalMediaPlaybackControls() {
        assertEquals("MEDIA_PLAY", engine.parse("resume video").cmd)
        assertEquals("MEDIA_PAUSE", engine.parse("pause video").cmd)
        assertEquals("MEDIA_PAUSE", engine.parse("gaana roko").cmd)
        assertEquals("MEDIA_NEXT", engine.parse("next video").cmd)
        assertEquals("MEDIA_NEXT", engine.parse("agla gaana").cmd)
        assertEquals("MEDIA_PREVIOUS", engine.parse("previous video").cmd)
        assertEquals("MEDIA_PREVIOUS", engine.parse("pichla gaana").cmd)
    }

    @Test
    fun parsesEmergencyDirectDialerAndShortcutCalls() {
        val emergency = engine.parse("dial 100")
        assertEquals("CALL", emergency.cmd)
        assertEquals("100", emergency.params["number"])

        val direct = engine.parse("call +91 98765 43210")
        assertEquals("CALL", direct.cmd)
        assertTrue(direct.params["number"].orEmpty().contains("9876543210"))

        val dialer = engine.parse("dialer kholo")
        assertEquals("OPEN_APP", dialer.cmd)
        assertEquals("phone", dialer.params["app"])

        val shortcut = CustomShortcutEntity(
            id = 2,
            triggerPhrase = "papa",
            label = "Papa",
            actionType = "CONTACT_CALL",
            targetValue = "+919123456789",
        )
        val contact = engine.parse("Papa ko call karo", customShortcuts = listOf(shortcut))
        assertEquals("CALL", contact.cmd)
        assertEquals("+919123456789", contact.params["number"])
    }

    @Test
    fun classifiesVoiceModeStartAndStopPhrases() {
        assertEquals(PhraseMatchType.STOP_LISTENING, matcher.classify("voice mode band karo"))
        assertEquals(PhraseMatchType.STOP_LISTENING, matcher.classify("voice mode off"))
        assertEquals(PhraseMatchType.STOP_LISTENING, matcher.classify("always on band karo"))
        assertEquals(PhraseMatchType.STOP_LISTENING, matcher.classify("वॉइस मोड बंद करो"))

        assertEquals(PhraseMatchType.RESUME_LISTENING, matcher.classify("voice mode on"))
        assertEquals(PhraseMatchType.RESUME_LISTENING, matcher.classify("voice mode chalu karo"))
        assertEquals(PhraseMatchType.RESUME_LISTENING, matcher.classify("वॉइस मोड चालू करो"))
    }

    @Test
    fun tracksUiActiveFlagForBackgroundRouting() {
        WakeWordRuntime.setUiActive(true)
        assertTrue(WakeWordRuntime.isUiActive())

        WakeWordRuntime.setUiActive(false)
        assertFalse(WakeWordRuntime.isUiActive())
    }
}
