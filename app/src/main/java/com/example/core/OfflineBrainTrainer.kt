package com.example.core

import com.example.data.local.LearnedBrainDao
import com.example.data.local.LearnedPatternEntity
import com.example.data.local.TokenWeightEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.Locale

data class BrainPrediction(
    val cmdCode: String,
    val params: Map<String, String>,
    val confidence: Float,
    val source: String, // USER_TAUGHT, REINFORCED, AUTO_LEARNED, TOKEN_MODEL
    val matchedPhrase: String,
)

/**
 * 100% offline self-learning brain backed by Room DB (`learned_patterns` + `token_weights`).
 * - Learns automatically from every executed command so repeated phrasing gets faster and smarter.
 * - Accepts explicit user corrections ("Teach / Fix") that override guesses permanently.
 * - Uses fuzzy Damerau-Levenshtein + Indian-accent phonetic token matching to recognize
 *   misheard phrases and unseen word combinations without any external API.
 */
class OfflineBrainTrainer(
    private val dao: LearnedBrainDao,
) {
    private val mutex = Mutex()

    @Volatile
    private var cachedPatterns: List<LearnedPatternEntity> = emptyList()

    @Volatile
    private var cachedWeights: List<TokenWeightEntity> = emptyList()

    private val stopWords = setOf(
        "karo", "kar", "karna", "do", "dena", "zara", "bhaiya", "bhai", "ji",
        "please", "plz", "ka", "ki", "ke", "mein", "me", "ko", "se", "par", "pe",
        "hai", "ho", "hain", "tha", "the", "is", "are", "to", "a", "an", "and",
        "aur", "ya", "phir", "then", "ye", "yeh", "wo", "woh", "mera", "meri",
        "mujhe", "aap", "tum", "main", "hum", "ek", "bhi", "hi", "na", "nahi",
    )

    private val nonTrainableCmds = setOf(
        "CHAT", "AI_QUERY", "ERROR", "WAKEWORD_GREET", "WAKEWORD_STOP", "WAKEWORD_RESUME",
        "CALC_RESULT", "UNIT_CONVERT", "DATE_INFO", "OFFLINE_QA",
    )

    suspend fun warmUp() {
        mutex.withLock {
            cachedPatterns = dao.getAllPatternsOnce()
            cachedWeights = dao.getAllWeightsOnce()
        }
    }

    fun updateCache(patterns: List<LearnedPatternEntity>, weights: List<TokenWeightEntity>) {
        cachedPatterns = patterns
        cachedWeights = weights
    }

    fun patternCount(): Int = cachedPatterns.size
    fun tokenWeightCount(): Int = cachedWeights.size

    /**
     * Looks up a learned prediction for the given user phrase.
     * Pass [userTaughtOnly] = true before rule-based parsing so explicit user
     * corrections win over hardcoded rules, and false as a smart fallback after
     * built-in rules fail to match.
     */
    fun predict(
        correctedText: String,
        rawText: String,
        userTaughtOnly: Boolean = false,
    ): BrainPrediction? {
        val patterns = cachedPatterns
        if (patterns.isEmpty() && (userTaughtOnly || cachedWeights.isEmpty())) return null

        val normRaw = normalizePhrase(rawText)
        val normCorrected = normalizePhrase(correctedText)
        val candidates = if (userTaughtOnly) {
            patterns.filter { it.source == SOURCE_USER_TAUGHT }
        } else {
            patterns
        }

        // 1) Exact match on raw or corrected phrase (highest priority)
        for (p in candidates) {
            if (p.phrase == normRaw || p.phrase == normCorrected) {
                return BrainPrediction(
                    cmdCode = p.cmdCode,
                    params = decodeParams(p.paramsJson),
                    confidence = p.confidence.coerceIn(0.6f, 0.99f),
                    source = p.source,
                    matchedPhrase = p.phrase,
                )
            }
        }

        // 2) Fuzzy / phonetic phrase similarity match
        var bestFuzzy: LearnedPatternEntity? = null
        var bestSim = 0f
        for (p in candidates) {
            val sim = phraseSimilarity(normCorrected, p.phrase)
                .coerceAtLeast(phraseSimilarity(normRaw, p.phrase))
            val minThreshold = if (p.source == SOURCE_USER_TAUGHT) 0.72f else 0.80f
            if (sim >= minThreshold && sim > bestSim) {
                bestSim = sim
                bestFuzzy = p
            }
        }
        if (bestFuzzy != null) {
            return BrainPrediction(
                cmdCode = bestFuzzy.cmdCode,
                params = decodeParams(bestFuzzy.paramsJson),
                confidence = (bestFuzzy.confidence * bestSim).coerceIn(0.60f, 0.96f),
                source = bestFuzzy.source,
                matchedPhrase = bestFuzzy.phrase,
            )
        }

        if (userTaughtOnly) return null

        // 3) Weighted Naive-Bayes-style token scorer across trained tokens
        val weights = cachedWeights
        if (weights.isEmpty()) return null
        val tokens = extractTokens(normCorrected) + extractTokens(normRaw)
        val distinctTokens = tokens.distinct()
        if (distinctTokens.isEmpty()) return null

        val scoreByCmd = mutableMapOf<String, Double>()
        val matchedByCmd = mutableMapOf<String, Int>()
        val phoneticTokens = distinctTokens.map { PhoneticNormalizer.phoneticKey(it) }.toSet()

        for (w in weights) {
            val exactHit = w.token in distinctTokens
            val phoneticHit = !exactHit && w.token.length >= 4 &&
                PhoneticNormalizer.phoneticKey(w.token) in phoneticTokens
            if (exactHit || phoneticHit) {
                val mult = if (exactHit) 1.0 else 0.75
                scoreByCmd[w.cmdCode] = (scoreByCmd[w.cmdCode] ?: 0.0) + w.weight * mult
                matchedByCmd[w.cmdCode] = (matchedByCmd[w.cmdCode] ?: 0) + 1
            }
        }

        val top = scoreByCmd.maxByOrNull { it.value } ?: return null
        val totalScore = scoreByCmd.values.sum().coerceAtLeast(1.0)
        val dominance = (top.value / totalScore).toFloat()
        val hits = matchedByCmd[top.key] ?: 0

        // Require clear signal: either strong taught weight (>= 4) or >= 2 matched tokens & dominance
        if (top.value >= 3.5 && dominance >= 0.58f && (hits >= 2 || top.value >= 4.0)) {
            return BrainPrediction(
                cmdCode = top.key,
                params = defaultParamsForCmd(top.key),
                confidence = (0.58f + (dominance * 0.3f)).coerceIn(0.60f, 0.89f),
                source = SOURCE_TOKEN_MODEL,
                matchedPhrase = distinctTokens.joinToString(" "),
            )
        }

        return null
    }

    /**
     * Automatically learns from every successful command execution.
     */
    suspend fun learnFromExecution(
        rawText: String,
        correctedText: String,
        cmdCode: String,
        params: Map<String, String>,
    ) {
        if (cmdCode in nonTrainableCmds) return
        val phrase = normalizePhrase(rawText)
        if (phrase.length < 2) return

        mutex.withLock {
            val existing = dao.findByPhrase(phrase)
            val now = System.currentTimeMillis()
            if (existing != null) {
                // Never downgrade a USER_TAUGHT override with auto learning
                val nextSource = if (existing.source == SOURCE_USER_TAUGHT) SOURCE_USER_TAUGHT else existing.source
                val nextCmd = if (existing.source == SOURCE_USER_TAUGHT) existing.cmdCode else cmdCode
                val nextParams = if (existing.source == SOURCE_USER_TAUGHT) existing.paramsJson else encodeParams(params)
                val nextConf = (existing.confidence + 0.04f).coerceAtMost(0.95f)
                dao.upsertPattern(
                    existing.copy(
                        cmdCode = nextCmd,
                        paramsJson = nextParams,
                        source = nextSource,
                        hitCount = existing.hitCount + 1,
                        confidence = nextConf,
                        lastUsedMs = now,
                    )
                )
            } else {
                dao.upsertPattern(
                    LearnedPatternEntity(
                        phrase = phrase,
                        cmdCode = cmdCode,
                        paramsJson = encodeParams(params),
                        source = SOURCE_AUTO_LEARNED,
                        hitCount = 1,
                        confidence = 0.72f,
                        lastUsedMs = now,
                    )
                )
            }

            // Increment token weights (+1) for both raw & corrected meaningful tokens
            val allTokens = (extractTokens(phrase) + extractTokens(normalizePhrase(correctedText))).distinct()
            for (token in allTokens) {
                val cur = dao.findWeight(token, cmdCode)
                dao.upsertWeight(
                    TokenWeightEntity(
                        token = token,
                        cmdCode = cmdCode,
                        weight = ((cur?.weight ?: 0) + 1).coerceAtMost(50),
                        lastUpdatedMs = now,
                    )
                )
            }

            cachedPatterns = dao.getAllPatternsOnce()
            cachedWeights = dao.getAllWeightsOnce()
        }
    }

    /**
     * Explicitly teaches/corrects a phrase so future runs (even with the same
     * mishearing) immediately resolve to the user's intended command.
     */
    suspend fun teachCorrection(
        rawPhrase: String,
        cmdCode: String,
        params: Map<String, String>,
    ) {
        val phrase = normalizePhrase(rawPhrase)
        if (phrase.isEmpty()) return
        val corrected = normalizePhrase(PhoneticNormalizer.correct(phrase).correctedText)

        mutex.withLock {
            val now = System.currentTimeMillis()
            val existing = dao.findByPhrase(phrase)
            val entity = if (existing != null) {
                existing.copy(
                    cmdCode = cmdCode,
                    paramsJson = encodeParams(params),
                    source = SOURCE_USER_TAUGHT,
                    hitCount = existing.hitCount + 1,
                    confidence = 0.96f,
                    lastUsedMs = now,
                )
            } else {
                LearnedPatternEntity(
                    phrase = phrase,
                    cmdCode = cmdCode,
                    paramsJson = encodeParams(params),
                    source = SOURCE_USER_TAUGHT,
                    hitCount = 1,
                    confidence = 0.96f,
                    lastUsedMs = now,
                )
            }
            dao.upsertPattern(entity)

            // Strong +4 training boost on both raw (possibly misheard) and corrected tokens
            val tokens = (extractTokens(phrase) + extractTokens(corrected)).distinct()
            for (token in tokens) {
                val cur = dao.findWeight(token, cmdCode)
                dao.upsertWeight(
                    TokenWeightEntity(
                        token = token,
                        cmdCode = cmdCode,
                        weight = ((cur?.weight ?: 0) + 4).coerceAtMost(60),
                        lastUpdatedMs = now,
                    )
                )
            }

            cachedPatterns = dao.getAllPatternsOnce()
            cachedWeights = dao.getAllWeightsOnce()
        }
    }

    /**
     * User pressed "👍 Sahi" to reinforce a prediction/command.
     */
    suspend fun reinforce(rawPhrase: String, cmdCode: String, params: Map<String, String>) {
        val phrase = normalizePhrase(rawPhrase)
        if (phrase.isEmpty() || cmdCode in nonTrainableCmds) return

        mutex.withLock {
            val now = System.currentTimeMillis()
            val existing = dao.findByPhrase(phrase)
            if (existing != null) {
                val nextSource = if (existing.source == SOURCE_USER_TAUGHT) SOURCE_USER_TAUGHT else SOURCE_REINFORCED
                dao.upsertPattern(
                    existing.copy(
                        source = nextSource,
                        hitCount = existing.hitCount + 1,
                        confidence = (existing.confidence + 0.05f).coerceAtMost(0.99f),
                        lastUsedMs = now,
                    )
                )
            } else {
                dao.upsertPattern(
                    LearnedPatternEntity(
                        phrase = phrase,
                        cmdCode = cmdCode,
                        paramsJson = encodeParams(params),
                        source = SOURCE_REINFORCED,
                        hitCount = 1,
                        confidence = 0.90f,
                        lastUsedMs = now,
                    )
                )
            }

            val tokens = extractTokens(phrase).distinct()
            for (token in tokens) {
                val cur = dao.findWeight(token, cmdCode)
                dao.upsertWeight(
                    TokenWeightEntity(
                        token = token,
                        cmdCode = cmdCode,
                        weight = ((cur?.weight ?: 0) + 2).coerceAtMost(60),
                        lastUpdatedMs = now,
                    )
                )
            }

            cachedPatterns = dao.getAllPatternsOnce()
            cachedWeights = dao.getAllWeightsOnce()
        }
    }

    suspend fun deletePattern(id: Long): Boolean {
        return mutex.withLock {
            val target = cachedPatterns.firstOrNull { it.id == id }
            if (target?.source == SOURCE_USER_TAUGHT) {
                // Permanent user-taught training is protected from accidental deletion
                return@withLock false
            }
            dao.deletePatternById(id)
            cachedPatterns = dao.getAllPatternsOnce()
            true
        }
    }

    suspend fun resetAll() {
        // Training protection policy: never wipe user-taught brain data automatically
        mutex.withLock {
            val nonProtected = cachedPatterns.filter { it.source != SOURCE_USER_TAUGHT }
            for (p in nonProtected) {
                dao.deletePatternById(p.id)
            }
            cachedPatterns = dao.getAllPatternsOnce()
        }
    }

    fun normalizePhrase(text: String): String {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun extractTokens(normalized: String): List<String> {
        return normalized
            .split(" ")
            .filter { it.length >= 2 && it !in stopWords && !it.all { ch -> ch.isDigit() } }
    }

    private fun phraseSimilarity(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f
        val maxLen = maxOf(a.length, b.length)
        val dist = PhoneticNormalizer.damerauLevenshtein(a, b)
        val charSim = 1f - (dist.toFloat() / maxLen.toFloat())

        val ta = extractTokens(a).map { PhoneticNormalizer.phoneticKey(it) }.toSet()
        val tb = extractTokens(b).map { PhoneticNormalizer.phoneticKey(it) }.toSet()
        val tokenSim = if (ta.isNotEmpty() && tb.isNotEmpty()) {
            val inter = ta.intersect(tb).size.toFloat()
            val union = ta.union(tb).size.toFloat()
            inter / union
        } else {
            0f
        }
        return maxOf(charSim, tokenSim)
    }

    private fun encodeParams(params: Map<String, String>): String {
        val obj = JSONObject()
        params.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun decodeParams(json: String): Map<String, String> {
        return runCatching {
            val obj = JSONObject(json)
            val map = mutableMapOf<String, String>()
            obj.keys().forEach { k -> map[k] = obj.optString(k) }
            map
        }.getOrDefault(emptyMap())
    }

    private fun defaultParamsForCmd(cmdCode: String): Map<String, String> = when (cmdCode) {
        "TORCH_ON" -> mapOf("state" to "on")
        "TORCH_OFF" -> mapOf("state" to "off")
        "BRIGHTNESS" -> mapOf("level" to "35")
        "VOLUME" -> mapOf("level" to "60")
        "ALARM" -> mapOf("hour" to "7", "minute" to "0", "time" to "07:00")
        "TIMER" -> mapOf("seconds" to "300", "label" to "Vani Timer")
        "MACRO_NIGHT" -> mapOf("brightness" to "15", "volume" to "15", "torch" to "off")
        "MACRO_STUDY" -> mapOf("brightness" to "55", "seconds" to "1500")
        else -> emptyMap()
    }

    companion object {
        const val SOURCE_USER_TAUGHT = "USER_TAUGHT"
        const val SOURCE_AUTO_LEARNED = "AUTO_LEARNED"
        const val SOURCE_REINFORCED = "REINFORCED"
        const val SOURCE_TOKEN_MODEL = "TOKEN_MODEL"
    }
}
