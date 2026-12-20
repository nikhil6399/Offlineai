package com.example.core

import java.util.Locale
import kotlin.math.min

data class CorrectionResult(
    val originalText: String,
    val correctedText: String,
    val replacements: List<Pair<String, String>>,
) {
    val wasCorrected: Boolean get() = replacements.isNotEmpty()
}

/**
 * 100% offline fuzzy + Hinglish phonetic mishearing corrector.
 * Repairs SpeechRecognizer / Vosk misrecognitions ("toch" -> "torch",
 * "alram" -> "alarm", "bightnes" -> "brightness", "youtoob" -> "youtube",
 * "hello tarah" -> "hello tara") using Damerau-Levenshtein distance and
 * Indian-accent phonetic skeleton matching.
 */
object PhoneticNormalizer {

    private val canonicalVocabulary: Set<String> = setOf(
        // Wake word & control
        "hello", "vani", "stop", "resume", "listening", "pause", "mute", "unmute",
        // Hardware & actions
        "torch", "flashlight", "brightness", "volume", "alarm", "timer", "countdown",
        "battery", "charging", "storage", "memory", "camera", "gallery", "photos",
        "wifi", "bluetooth", "hotspot", "airplane", "flight", "location", "settings",
        "display", "sound", "vibrate", "silent", "ring", "screen", "night", "study",
        // Popular apps
        "youtube", "whatsapp", "chrome", "instagram", "spotify", "telegram",
        "hotstar", "jiocinema", "prime", "reels", "dialer",
        "calculator", "calendar", "messages", "gmail", "maps", "clock", "files",
        // Hinglish verbs/nouns commonly misheard
        "kholo", "chalu", "band", "lagao", "ghatao", "badhao", "baje", "subah",
        "shaam", "raat", "minute", "second", "ghante", "saade", "dhai", "dedh",
        "search", "google", "weather", "mausam", "nearby", "rasta", "directions",
        "call", "dial", "message", "song", "gaana", "music", "video",
        "play", "next", "previous", "skip",
        "convert", "kitna", "percentage", "time", "date", "samay", "tarikh",
    )

    private val directMishearMap: Map<String, String> = mapOf(
        "toch" to "torch", "tarch" to "torch", "torce" to "torch", "torche" to "torch",
        "tosh" to "torch", "flaslight" to "flashlight", "flshlight" to "flashlight",
        "alram" to "alarm", "allam" to "alarm", "alam" to "alarm", "alrm" to "alarm",
        "brighness" to "brightness", "bightness" to "brightness", "brightnes" to "brightness",
        "braitnes" to "brightness", "rosni" to "roshni",
        "volum" to "volume", "valum" to "volume", "wolume" to "volume", "volyum" to "volume",
        "batry" to "battery", "batri" to "battery", "betry" to "battery", "bateri" to "battery",
        "blutooth" to "bluetooth", "blutut" to "bluetooth", "bluetoth" to "bluetooth",
        "wify" to "wifi", "waifai" to "wifi", "wi-fy" to "wifi",
        "youtoob" to "youtube", "utube" to "youtube", "utub" to "youtube", "yotube" to "youtube",
        "watsap" to "whatsapp", "whatsup" to "whatsapp", "whatsap" to "whatsapp", "watsapp" to "whatsapp",
        "crome" to "chrome", "krom" to "chrome", "chorm" to "chrome",
        "cemera" to "camera", "camra" to "camera", "kamera" to "camera",
        "calculater" to "calculator", "kalkulator" to "calculator", "calcu" to "calculator",
        "timar" to "timer", "taimer" to "timer", "timr" to "timer",
        "instagrm" to "instagram", "instra" to "instagram",
        "spotifi" to "spotify", "spotyfy" to "spotify",
        "calender" to "calendar", "kalendar" to "calendar",
        "setings" to "settings", "seting" to "settings", "sating" to "settings",
        "vibrat" to "vibrate", "vaibret" to "vibrate",
        "sailent" to "silent", "silnt" to "silent",
        "tarah" to "vani", "tera" to "vani", "taara" to "vani", "terra" to "vani", "vanih" to "vani", "hellow" to "hello", "helo" to "hello", "hallo" to "hello",
        "kholu" to "kholo", "kolo" to "kholo", "bje" to "baje", "minit" to "minute", "mint" to "minute",
    )

    fun correct(
        rawText: String,
        extraVocab: Set<String> = emptySet(),
    ): CorrectionResult {
        val tokens = rawText.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return CorrectionResult(rawText, rawText, emptyList())

        val vocab = if (extraVocab.isEmpty()) canonicalVocabulary else canonicalVocabulary + extraVocab
        val replacements = mutableListOf<Pair<String, String>>()

        val fixedTokens = tokens.map { original ->
            val lower = original.lowercase(Locale.ROOT)
            // Keep short tokens, digits, Devanagari, known vocab, and common names untouched
            if (lower.length <= 2 || lower.any { it.isDigit() } || lower.any { it in 'ऀ'..'ॿ' } || lower in vocab || lower in safeIgnoreWords) {
                original
            } else {
                val direct = directMishearMap[lower]
                if (direct != null) {
                    replacements.add(original to direct)
                    direct
                } else {
                    val best = findClosestMatch(lower, vocab)
                    if (best != null && best != lower) {
                        replacements.add(original to best)
                        best
                    } else {
                        original
                    }
                }
            }
        }

        val corrected = fixedTokens.joinToString(" ")
        return CorrectionResult(rawText.trim(), corrected, replacements)
    }

    private val safeIgnoreWords: Set<String> = setOf(
        "singh", "kumar", "sharma", "verma", "patel", "gupta", "khan", "ali",
        "arijit", "shreya", "neha", "rahul", "rohit", "virat", "sachin", "modi",
        "mummy", "papa", "didi", "bhai", "dost", "yaar", "chalao", "chala",
        "hindi", "english", "punjabi", "tamil", "bhojpuri", "movie", "movies",
        "songs", "cricket", "match", "today", "tomorrow", "parso", "mahine",
        "kitne", "kaise", "bachaye", "bachane", "hang", "slow", "fast", "lag",
        "hospital", "doctor", "school", "college", "office", "home", "ghar",
        "miles", "meters", "grams", "hours", "minutes", "seconds", "celsius",
        "fahrenheit", "kilogram", "kilometer", "pound", "pounds",
    )

    /**
     * Builds an Indian-accent phonetic skeleton so words sounding alike
     * ("phlash/flash", "toch/torch", "baje/baze", "watsap/whatsapp") collapse together.
     */
    fun phoneticKey(word: String): String {
        val w = word.lowercase(Locale.ROOT).filter { it.isLetter() }
        if (w.isEmpty()) return ""
        return w
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("sh", "s")
            .replace("ch", "c")
            .replace("oo", "u")
            .replace("ee", "i")
            .replace("aa", "a")
            .replace("w", "v")
            .replace("z", "j")
            .replace("q", "k")
            .replace("x", "ks")
            .replace(Regex("""([a-z])\1+"""), "$1")
    }

    fun damerauLevenshtein(a: String, b: String): Int {
        val lenA = a.length
        val lenB = b.length
        if (lenA == 0) return lenB
        if (lenB == 0) return lenA

        val dp = Array(lenA + 1) { IntArray(lenB + 1) }
        for (i in 0..lenA) dp[i][0] = i
        for (j in 0..lenB) dp[0][j] = j

        for (i in 1..lenA) {
            for (j in 1..lenB) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    dp[i][j] = min(dp[i][j], dp[i - 2][j - 2] + 1)
                }
            }
        }
        return dp[lenA][lenB]
    }

    private fun findClosestMatch(word: String, vocab: Set<String>): String? {
        if (word.length < 4) return null
        val wordKey = phoneticKey(word)
        var bestWord: String? = null
        var bestDist = Int.MAX_VALUE
        val maxAllowed = when {
            word.length <= 6 -> 1
            else -> 2
        }

        for (candidate in vocab) {
            if (kotlin.math.abs(candidate.length - word.length) > maxAllowed) continue
            // Exact phonetic match wins immediately for length >= 4
            if (word.length >= 4 && phoneticKey(candidate) == wordKey) {
                return candidate
            }
            val dist = damerauLevenshtein(word, candidate)
            if (dist < bestDist && dist <= maxAllowed) {
                // Guard against unrelated word collisions (require same first letter when length <= 6)
                if (word.length <= 6 && word.first() != candidate.first()) continue
                bestDist = dist
                bestWord = candidate
            }
        }
        return bestWord
    }
}
