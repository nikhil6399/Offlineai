package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.HinglishIntentEngine
import com.example.core.OfflineBrainTrainer
import com.example.core.OfflineUnitAndDateSolver
import com.example.core.PhoneticNormalizer
import com.example.data.local.VaniDatabase
import com.example.wakeword.PhraseMatchType
import com.example.wakeword.WakeWordPhraseMatcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineBrainAndPhoneticTest {

    private lateinit var db: VaniDatabase
    private lateinit var trainer: OfflineBrainTrainer
    private val engine = HinglishIntentEngine()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, VaniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        trainer = OfflineBrainTrainer(db.learnedBrainDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun phoneticNormalizer_fixesCommonMishearings() {
        val r1 = PhoneticNormalizer.correct("toch on karo aur 7 baje alram lagao")
        assertTrue(r1.wasCorrected)
        assertTrue(r1.correctedText.contains("torch", ignoreCase = true))
        assertTrue(r1.correctedText.contains("alarm", ignoreCase = true))

        val r2 = PhoneticNormalizer.correct("youtoob kholo bightness kam karo")
        assertTrue(r2.correctedText.contains("youtube", ignoreCase = true))
        assertTrue(r2.correctedText.contains("brightness", ignoreCase = true))

        val r3 = PhoneticNormalizer.correct("hello tarah")
        assertEquals("hello tara", r3.correctedText.lowercase())
    }

    @Test
    fun wakeWordMatcher_acceptsMisheardPhrases() {
        val matcher = WakeWordPhraseMatcher()
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("hello tarah"))
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("helo tera"))
        assertEquals(PhraseMatchType.WAKE_WORD, matcher.classify("hellow taara"))
    }

    @Test
    fun unitAndDateSolver_solvesOfflineQueries() {
        val kmToMile = OfflineUnitAndDateSolver.trySolve("5 km in miles")
        assertNotNull(kmToMile)
        assertEquals("UNIT_CONVERT", kmToMile?.cmdCode)
        assertTrue(kmToMile?.answerText?.contains("3.11") == true)

        val fToC = OfflineUnitAndDateSolver.trySolve("212 f to c")
        assertNotNull(fToC)
        assertTrue(fToC?.answerText?.contains("100") == true)

        val kgToG = OfflineUnitAndDateSolver.trySolve("2 kg to g")
        assertNotNull(kgToG)
        assertTrue(kgToG?.answerText?.contains("2000") == true)

        val tomorrow = OfflineUnitAndDateSolver.trySolve("kal kaun sa din hai")
        assertNotNull(tomorrow)
        assertEquals("DATE_INFO", tomorrow?.cmdCode)

        val daysInMonth = OfflineUnitAndDateSolver.trySolve("is mahine kitne din hain")
        assertNotNull(daysInMonth)
        assertEquals("DATE_INFO", daysInMonth?.cmdCode)

        val tip = OfflineUnitAndDateSolver.trySolve("battery kaise bachaye")
        assertNotNull(tip)
        assertEquals("OFFLINE_QA", tip?.cmdCode)
    }

    @Test
    fun intentEngine_splitsCompoundAndFixesMisheardWords() {
        val steps = engine.parseAllSteps("toch on karo aur 7 baje alram lagao")
        assertEquals(2, steps.size)
        assertEquals("TORCH_ON", steps[0].cmd)
        assertEquals("ALARM", steps[1].cmd)
        assertNotNull(steps[0].correctionSummary)
        assertNotNull(steps[1].correctionSummary)
    }

    @Test
    fun offlineBrain_learnsOverridesReinforcesAndResets() = runBlocking {
        // 1) Teach an unfamiliar custom Hinglish phrase
        trainer.teachCorrection("batti jala de", "TORCH_ON", mapOf("state" to "on"))
        val taughtParsed = engine.parse(
            rawInput = "batti jala de",
            brainPredictor = { c, r, u -> trainer.predict(c, r, u) },
        )
        assertEquals("TORCH_ON", taughtParsed.cmd)
        assertTrue(taughtParsed.isLearnedPrediction)
        assertEquals(OfflineBrainTrainer.SOURCE_USER_TAUGHT, taughtParsed.learnedSource)

        // 2) Fuzzy/unseen phrasing using taught tokens resolves via token model
        val fuzzyPred = trainer.predict("batti jala", "batti jala", userTaughtOnly = false)
        assertNotNull(fuzzyPred)
        assertEquals("TORCH_ON", fuzzyPred?.cmdCode)

        // 3) Auto-learn from execution + reinforce upgrades source
        trainer.learnFromExecution("padhai shuru", "padhai shuru", "MACRO_STUDY", mapOf("seconds" to "1500"))
        trainer.reinforce("padhai shuru", "MACRO_STUDY", mapOf("seconds" to "1500"))
        val patterns = db.learnedBrainDao().getAllPatternsOnce()
        val studyPattern = patterns.first { it.phrase == "padhai shuru" }
        assertEquals(OfflineBrainTrainer.SOURCE_REINFORCED, studyPattern.source)
        assertEquals(2, studyPattern.hitCount)

        // 4) Training protection: USER_TAUGHT entry survives deletePattern and resetAll
        val taughtEntity = db.learnedBrainDao().findByPhrase("batti jala de")
        assertNotNull(taughtEntity)
        assertEquals(false, trainer.deletePattern(taughtEntity!!.id))
        trainer.resetAll()
        assertEquals(1, trainer.patternCount())
        assertEquals(OfflineBrainTrainer.SOURCE_USER_TAUGHT, db.learnedBrainDao().getAllPatternsOnce().first().source)
    }
}
