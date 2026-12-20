package com.example.core

import com.example.data.local.CustomShortcutEntity
import com.example.wakeword.PhraseMatchType
import com.example.wakeword.WakeWordPhraseMatcher
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * 100% Offline Self-Learning Hinglish / Hindi / English Smart Intent Engine.
 * Layer 1: PhoneticNormalizer fixes misheard words ("toch" -> "torch", "alram" -> "alarm").
 * Layer 2: User-taught Room DB overrides + multi-step splitting ("aur"/"and"/"phir")
 *          + math/percentage + unit conversion + date math + offline Q&A + device rules
 *          + trained token-weight fallback. Zero external APIs.
 */
class HinglishIntentEngine {

    private val wakeMatcher = WakeWordPhraseMatcher()

    private val appAliases: List<Pair<String, List<String>>> = listOf(
        "youtube" to listOf("youtube", "yt", "you tube", "यूट्यूब"),
        "whatsapp" to listOf("whatsapp", "whats app", "watsap", "whatsap", "व्हाट्सएप", "व्हाट्सऐप"),
        "chrome" to listOf("chrome", "browser", "क्रोम", "ब्राउज़र"),
        "maps" to listOf("maps", "google maps", "map", "मैप्स", "मैप"),
        "instagram" to listOf("instagram", "insta", "इंस्टाग्राम", "इंस्टा"),
        "spotify" to listOf("spotify", "music", "gaana", "गाना", "स्पॉटिफाई"),
        "calculator" to listOf("calculator", "calc", "hisab", "कैलकुलेटर"),
        "calendar" to listOf("calendar", "calender", "कैलेंडर"),
        "settings" to listOf("settings", "setting", "सेटिंग", "सेटिंग्स"),
        "messages" to listOf("messages", "sms app", "message", "मैसेज"),
        "phone" to listOf("phone", "dialer", "फ़ोन", "फोन"),
        "camera" to listOf("camera", "cam", "selfie", "कैमरा"),
        "clock" to listOf("clock", "alarm app", "घड़ी"),
        "gallery" to listOf("gallery", "photos", "गैलरी", "फोटो"),
        "files" to listOf("files", "file manager", "फाइल"),
        "gmail" to listOf("gmail", "email", "mail", "ईमेल"),
        "telegram" to listOf("telegram", "टेलीग्राम"),
        "play store" to listOf("play store", "playstore", "प्ले स्टोर"),
    )

    private val hindiNumbers = mapOf(
        "ek" to 1, "one" to 1, "एक" to 1,
        "do" to 2, "two" to 2, "दो" to 2,
        "teen" to 3, "three" to 3, "तीन" to 3,
        "char" to 4, "chaar" to 4, "four" to 4, "चार" to 4,
        "paanch" to 5, "panch" to 5, "five" to 5, "पांच" to 5, "पाँच" to 5,
        "chhe" to 6, "che" to 6, "six" to 6, "छह" to 6,
        "saat" to 7, "sat" to 7, "seven" to 7, "सात" to 7,
        "aath" to 8, "ath" to 8, "eight" to 8, "आठ" to 8,
        "nau" to 9, "nine" to 9, "नौ" to 9,
        "das" to 10, "ten" to 10, "दस" to 10,
        "gyarah" to 11, "eleven" to 11, "ग्यारह" to 11,
        "barah" to 12, "twelve" to 12, "बारह" to 12,
        "pandrah" to 15, "fifteen" to 15, "पंद्रह" to 15,
        "bees" to 20, "twenty" to 20, "बीस" to 20,
        "tees" to 30, "thirty" to 30, "तीस" to 30,
        "pachas" to 50, "fifty" to 50, "पचास" to 50,
    )

    fun parseAllSteps(
        rawInput: String,
        customShortcuts: List<CustomShortcutEntity> = emptyList(),
        batteryPercent: Int = 100,
        extraVocab: Set<String> = emptySet(),
        brainPredictor: ((correctedText: String, rawText: String, userTaughtOnly: Boolean) -> BrainPrediction?)? = null,
    ): List<ParsedIntent> {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return listOf(parse(cleaned, customShortcuts, batteryPercent, extraVocab, brainPredictor))

        // Don't split exact learned phrases or shortcuts
        val wholeUserTaught = brainPredictor?.invoke(
            PhoneticNormalizer.correct(cleaned, extraVocab).correctedText,
            cleaned,
            true,
        )
        if (wholeUserTaught != null) {
            return listOf(parse(cleaned, customShortcuts, batteryPercent, extraVocab, brainPredictor))
        }

        val parts = cleaned
            .split(Regex("""\s+(?:aur|and|phir|then|uske baad)\s+|,\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.length >= 3 }

        if (parts.size >= 2) {
            val parsedParts = parts.take(4).map { part ->
                parse(part, customShortcuts, batteryPercent, extraVocab, brainPredictor)
            }
            val actionableCount = parsedParts.count {
                it.isActionable && !it.cmd.startsWith("WAKEWORD_")
            }
            if (actionableCount >= 2) {
                return parsedParts.filter { it.isActionable }
            }
        }
        return listOf(parse(cleaned, customShortcuts, batteryPercent, extraVocab, brainPredictor))
    }

    fun parse(
        rawInput: String,
        customShortcuts: List<CustomShortcutEntity> = emptyList(),
        batteryPercent: Int = 100,
        extraVocab: Set<String> = emptySet(),
        brainPredictor: ((correctedText: String, rawText: String, userTaughtOnly: Boolean) -> BrainPrediction?)? = null,
    ): ParsedIntent {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) {
            return chatIntent("Kahiye, main sun rahi hoon! Koi bhi command boliye.")
        }

        // Layer 0: Offline fuzzy + Indian-accent phonetic mishearing repair
        val correction = PhoneticNormalizer.correct(cleaned, extraVocab)
        val correctionSummary = if (correction.wasCorrected) {
            correction.replacements.joinToString(", ") { (from, to) -> "\"$from\" → \"$to\"" }
        } else {
            null
        }
        // Strip a leading wake phrase before matching the remaining command.
        // Keep cleaned unchanged so wake-word-only utterances still greet.
        val commandText = correction.correctedText
            .replace(
                Regex("""^\s*(?:hello|helo|hallo|hey|hi)\s+vani(?:\s+ji)?[,:.!?\s-]*""", RegexOption.IGNORE_CASE),
                "",
            )
            .replace(Regex("""^\s*(?:हेलो|हैलो)\s*वानी(?:\s*जी)?[,:.!?\s-]*"""), "")
            .trim()
        val lower = normalizeHinglishNumbers(commandText.lowercase(Locale.ROOT))

        val rawIntent = parseInternal(
            cleaned = cleaned,
            correctedText = correction.correctedText,
            lower = lower,
            customShortcuts = customShortcuts,
            batteryPercent = batteryPercent,
            brainPredictor = brainPredictor,
        )

        return if (correctionSummary != null) {
            rawIntent.copy(
                correctedFrom = cleaned,
                correctionSummary = correctionSummary,
            )
        } else {
            rawIntent
        }
    }

    private fun parseInternal(
        cleaned: String,
        correctedText: String,
        lower: String,
        customShortcuts: List<CustomShortcutEntity>,
        batteryPercent: Int,
        brainPredictor: ((correctedText: String, rawText: String, userTaughtOnly: Boolean) -> BrainPrediction?)?,
    ): ParsedIntent {
        // 0) Wake-word control commands ("stop listening", "resume listening", "Hello VANI")
        when (wakeMatcher.classify(cleaned)) {
            PhraseMatchType.STOP_LISTENING -> {
                return buildIntent(
                    cmd = "WAKEWORD_STOP",
                    params = mapOf("state" to "paused"),
                    reply = "Theek hai, background \"Hello VANI\" listening rok di hai. Dobara start karne ke liye resume boliye ya button tap kijiye.",
                )
            }
            PhraseMatchType.RESUME_LISTENING -> {
                return buildIntent(
                    cmd = "WAKEWORD_RESUME",
                    params = mapOf("state" to "listening"),
                    reply = "Wake-word listening phir se chalu kar di hai! \"Hello VANI\" boliye.",
                )
            }
            PhraseMatchType.WAKE_WORD -> {
                val stripped = lower
                    .replace(Regex("(hello vani ji|hello vani|hey vani|hi vani|helo vani|hallo vani|हेलो वानी|हैलो वानी)"), "")
                    .trim()
                if (stripped.isEmpty()) {
                    return buildIntent(
                        cmd = "WAKEWORD_GREET",
                        params = mapOf("phrase" to "Hello VANI"),
                        reply = "जी, बताइए!",
                    )
                }
            }
            PhraseMatchType.NONE -> Unit
        }

        // 1) Explicit USER_TAUGHT overrides from the offline learning brain
        brainPredictor?.invoke(correctedText, cleaned, true)?.let { pred ->
            return buildLearnedIntent(pred)
        }

        // 2) Custom user shortcuts & macros
        for (shortcut in customShortcuts) {
            val trigger = shortcut.triggerPhrase.trim().lowercase(Locale.ROOT)
            if (trigger.isNotEmpty() && lower.contains(trigger)) {
                return when (shortcut.actionType) {
                    "CONTACT_CALL" -> buildIntent(
                        cmd = "CALL",
                        params = mapOf("contact" to shortcut.label, "number" to shortcut.targetValue),
                        reply = "${shortcut.label} ko call dialer mein khol rahi hoon.",
                    )
                    "OPEN_APP" -> buildIntent(
                        cmd = "OPEN_APP",
                        params = mapOf("app" to shortcut.targetValue.lowercase(Locale.ROOT)),
                        reply = "${shortcut.label} khol rahi hoon.",
                    )
                    "MACRO_NIGHT" -> buildIntent(
                        cmd = "MACRO_NIGHT",
                        params = mapOf("label" to shortcut.label),
                        reply = "Night mode chalu kar diya. Brightness aur volume kam, torch band.",
                    )
                    "MACRO_STUDY" -> buildIntent(
                        cmd = "MACRO_STUDY",
                        params = mapOf("label" to shortcut.label, "seconds" to "1500"),
                        reply = "Study mode ready! 25 minute ka focus timer set kar rahi hoon.",
                    )
                    else -> parseJsonShortcut(shortcut)
                }
            }
        }

        // 3) Instant on-device Calculator / Math / Percentage Solver
        trySolveMath(lower)?.let { (expression, answer) ->
            return buildIntent(
                cmd = "CALC_RESULT",
                params = mapOf("expr" to expression, "result" to answer),
                reply = "$expression ka jawab $answer hai.",
            )
        }

        // 4) Offline Unit Conversions, Date Math & Everyday Knowledge Q&A
        OfflineUnitAndDateSolver.trySolve(lower)?.let { solved ->
            return buildIntent(
                cmd = solved.cmdCode,
                params = solved.params + mapOf("badge" to solved.badgeLabel),
                reply = solved.answerText,
            )
        }

        // 5) Compound smart scenarios
        if (containsAny(lower, "night mode", "so jaunga", "sone ja raha", "good night mode", "raat mode")) {
            return buildIntent(
                cmd = "MACRO_NIGHT",
                params = mapOf("brightness" to "15", "volume" to "15", "torch" to "off"),
                reply = "Good night! Brightness aur volume kam karke torch band kar rahi hoon.",
            )
        }
        if (containsAny(lower, "study mode", "padhai mode", "focus mode")) {
            return buildIntent(
                cmd = "MACRO_STUDY",
                params = mapOf("brightness" to "55", "seconds" to "1500"),
                reply = "Padhai mode on! 25 minute ka timer aur medium brightness laga rahi hoon.",
            )
        }

        // 4a) Universal Media Playback Controls (works across YouTube, Spotify, VLC, MX Player, Reels, etc.)
        if (containsAny(lower, "next video", "next song", "agla gaana", "agla video", "skip song", "skip video")) {
            return buildIntent("MEDIA_NEXT", mapOf("action" to "next"), "Next video/song chala rahi hoon.")
        }
        if (containsAny(lower, "previous video", "previous song", "pichla gaana", "pichla video", "last song")) {
            return buildIntent("MEDIA_PREVIOUS", mapOf("action" to "previous"), "Pichla video/song laga rahi hoon.")
        }
        if (containsAny(lower, "pause video", "video pause", "video roko", "pause song", "gaana roko", "music roko", "stop video", "stop music")) {
            return buildIntent("MEDIA_PAUSE", mapOf("action" to "pause"), "Video/music pause kar diya hai.")
        }
        if (containsAny(lower, "resume video", "video resume", "play video again", "resume music", "gaana resume", "video chalu rakho")) {
            return buildIntent("MEDIA_PLAY", mapOf("action" to "play"), "Video/music phir se play kar rahi hoon.")
        }

        // 4b) All-App Video & Media Play (YouTube, Spotify, VLC, MX Player, JioCinema, Hotstar, Prime, Instagram, Gallery)
        val mediaAppTarget = when {
            containsAny(lower, "spotify") -> "spotify"
            containsAny(lower, "vlc") -> "vlc"
            containsAny(lower, "mx player", "mxplayer") -> "mx player"
            containsAny(lower, "jiocinema", "jio cinema") -> "jiocinema"
            containsAny(lower, "hotstar", "jiohotstar") -> "hotstar"
            containsAny(lower, "prime video", "amazon prime") -> "prime video"
            containsAny(lower, "instagram", "reels", "reel") -> "instagram"
            containsAny(lower, "gallery", "local video", "mera video") -> "gallery"
            else -> null
        }
        if (mediaAppTarget != null && containsAny(lower, "play", "chalao", "chala do", "lagao", "laga do", "dekho", "video", "song", "gaana", "movie", "reel", "reels", "par", "pe")) {
            val query = lower
                .replace(Regex("""\b(spotify|vlc|mx player|mxplayer|jiocinema|jio cinema|hotstar|jiohotstar|prime video|amazon prime|instagram|gallery|local|mera|chalao|chala do|lagao|laga do|karo|kar|do|play|dekho|sunao|video|videos|song|songs|gaana|movie|reels|reel|par|pe|mein|on|in)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val label = mediaAppTarget.replaceFirstChar { it.uppercase() }
            return buildIntent(
                cmd = "PLAY_VIDEO",
                params = mapOf("app" to mediaAppTarget, "query" to query),
                reply = if (query.isNotBlank()) "$label mein \"$query\" play kar rahi hoon." else "$label mein video/media play kar rahi hoon.",
            )
        }

        // 4c) YouTube Play / Search ("YouTube par arijit singh chalao", "play lo-fi music")
        if (containsAny(lower, "youtube par", "youtube pe", "youtube पर", "youtube पे", "on youtube", "song chalao", "gaana chalao", "गाना चलाओ", "गाना चला दो", "गाना बजाओ", "music play", "play song", "video chalao", "play video")) {
            val query = lower
                .replace(Regex("""\b(youtube par|youtube pe|on youtube|youtube|chalao|chala do|lagao|laga do|play|baja do|bajao|search|dekho|sunao|song|songs|gaana|video|videos|par|pe|mein|ka|ki|ke)\b"""), " ")
                .replace(Regex("""(?:पर|पे|का|की|के|गाना|गाने|वीडियो|चलाओ|चला\s*दो|बजाओ)"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { "trending hindi songs" }
            return buildIntent(
                cmd = "YOUTUBE_SEARCH",
                params = mapOf("query" to query),
                reply = "YouTube par \"$query\" chala rahi hoon.",
            )
        }

        // 5) Google Maps / Nearby Navigation
        if (containsAny(lower, "rasta", "navigation", "navigate", "nearby", "nazdeek", "paas mein", "maps par", "directions to", "रास्ता", "नज़दीक")) {
            val query = lower
                .replace(Regex("(google maps|maps par|maps pe|maps|ka rasta|rasta dikhao|rasta|dikhao|directions to|navigate to|navigate|navigation|nearby|nazdeek|paas mein|dhundo|batao|kahan hai)"), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { cleaned }
            return buildIntent(
                cmd = "MAPS_SEARCH",
                params = mapOf("query" to query),
                reply = "Google Maps par \"$query\" dhoond rahi hoon.",
            )
        }

        // 6) WhatsApp Direct Message
        if (containsAny(lower, "whatsapp par", "whatsapp pe", "whatsapp msg", "whatsapp message", "व्हाट्सएप पर")) {
            return buildIntent(
                cmd = "WHATSAPP_MSG",
                params = mapOf("text" to cleaned),
                reply = "WhatsApp khol rahi hoon.",
            )
        }

        // 7) Torch / Flashlight
        if (containsAny(lower, "torch", "flashlight", "flash light", "flash", "torc", "टॉर्च", "फ्लैश", "लाइट")) {
            val turnOff = containsAny(lower, "off", "band", "bujha", "close", "बंद", "ऑफ")
            val turnOn = containsAny(lower, "on", "chalu", "jala", "start", "open", "khol", "चालू", "ऑन", "जला")
            return when {
                turnOff -> buildIntent("TORCH_OFF", mapOf("state" to "off"), "Torch band kar di hai.")
                turnOn -> buildIntent("TORCH_ON", mapOf("state" to "on"), "Torch chalu kar di hai!")
                else -> buildIntent("TORCH_TOGGLE", mapOf("state" to "toggle"), "Torch toggle kar rahi hoon.")
            }
        }

        // 8) Brightness
        if (containsAny(lower, "brightness", "roshni", "dim", "bright", "screen light", "ब्राइटनेस", "रोशनी")) {
            val num = extractPercentNumber(lower)
            val level = when {
                num != null -> num
                containsAny(lower, "bilkul kam", "bahut kam", "minimum", "min") -> 10
                containsAny(lower, "kam", "ghata", "low", "dim", "down", "battery", "कम", "घटा") -> 20
                containsAny(lower, "full", "max", "100", "फुल") -> 95
                containsAny(lower, "zyada", "jyada", "badha", "high", "up", "tez", "ज़्यादा", "बढ़ा") -> 85
                containsAny(lower, "medium", "half", "aadha", "normal", "beech", "आधी") -> 50
                else -> 35
            }
            val msg = if (lower.contains("battery")) {
                "Battery bachane ke liye brightness $level% kar rahi hoon."
            } else {
                "Screen brightness $level% par set kar rahi hoon."
            }
            return buildIntent("BRIGHTNESS", mapOf("level" to level.toString()), msg)
        }

        // 9) Alarm (with Hindi half-hour & number support: "saade 5", "dhai", "7 baje")
        if (containsAny(lower, "alarm", "utha dena", "jagna", "neend aa rahi", "अलार्म", "उठा देना", "नींद")) {
            val (hour, minute) = extractTime(lower)
            val formattedTime = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
            return buildIntent(
                cmd = "ALARM",
                params = mapOf("time" to formattedTime, "hour" to hour.toString(), "minute" to minute.toString()),
                reply = "$formattedTime baje ka alarm set kar rahi hoon. Aaram se so jaiye!",
            )
        }

        // 10) Timer ("dedh ghante", "5 minute", "30 second")
        if (containsAny(lower, "timer", "countdown", "टाइमर")) {
            val seconds = extractTimerSeconds(lower)
            val label = when {
                seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
                seconds >= 60 -> "${seconds / 60} minute"
                else -> "$seconds second"
            }
            return buildIntent(
                cmd = "TIMER",
                params = mapOf("seconds" to seconds.toString(), "label" to "Vani Timer"),
                reply = "$label ka timer chalu kar rahi hoon.",
            )
        }

        // 11) Ringer / Sound Modes + Volume
        if (containsAny(lower, "vibrate mode", "vibrate on", "vibration on", "वाइब्रेट")) {
            return buildIntent("VIBRATE_MODE", mapOf("mode" to "vibrate"), "Phone vibrate mode par set kar diya hai.")
        }
        if (containsAny(lower, "ring mode", "normal mode", "unmute", "sound on", "aawaz chalu", "ring on")) {
            return buildIntent("RING_MODE", mapOf("level" to "70"), "Ring mode aur sound wapas chalu kar rahi hoon.")
        }
        if (containsAny(lower, "sound setting", "audio setting")) {
            return buildIntent("SOUND_SETTINGS", emptyMap(), "Sound settings khol rahi hoon.")
        }
        if (containsAny(lower, "mute", "silent", "chup", "shant", "साइलेंट", "म्यूट")) {
            return buildIntent("MUTE", mapOf("mode" to "silent"), "Media volume mute kar rahi hoon.")
        }
        if (containsAny(lower, "volume", "awaz", "aawaz", "sound", "vol", "आवाज़", "आवाज", "वॉल्यूम")) {
            val num = extractPercentNumber(lower)
            val params = mutableMapOf<String, String>()
            val reply = when {
                num != null -> {
                    params["level"] = num.toString()
                    "Volume $num% par set kar rahi hoon."
                }
                containsAny(lower, "kam", "ghata", "low", "down", "dhire", "कम", "घटा") -> {
                    params["direction"] = "down"
                    "Volume thoda kam kar rahi hoon."
                }
                containsAny(lower, "full", "max", "फुल") -> {
                    params["level"] = "100"
                    "Volume full kar rahi hoon."
                }
                containsAny(lower, "aadha", "half", "medium") -> {
                    params["level"] = "50"
                    "Volume 50% kar rahi hoon."
                }
                containsAny(lower, "badha", "zyada", "jyada", "up", "tez", "high", "बढ़ा", "तेज़") -> {
                    params["direction"] = "up"
                    "Volume thoda badha rahi hoon."
                }
                else -> {
                    params["panel"] = "true"
                    "Volume panel khol rahi hoon."
                }
            }
            return buildIntent("VOLUME", params, reply)
        }

        // 12) Call / Dial (supports 10-digit numbers, emergency codes 100/108/112, saved shortcuts, & dialer open)
        val hasCallWord = Regex("""\b(call|dial)\b""").containsMatchIn(lower) ||
            containsAny(lower, "phone laga", "baat kara", "कॉल", "फोन लगा")
        if (hasCallWord) {
            val numberMatch = Regex("""(\+?\d[\d\s\-]{2,14})""").find(cleaned)
            val rawTarget = extractCallContact(lower)
            val params = mutableMapOf<String, String>()
            if (numberMatch != null) {
                val digits = numberMatch.value.replace(Regex("""[\s\-]"""), "")
                params["number"] = digits
                params["contact"] = digits
            } else if (containsAny(lower, "dialer", "keypad", "phone app")) {
                params["contact"] = "Dialer"
            } else {
                params["contact"] = rawTarget.ifBlank { "Contact" }
            }
            return buildIntent(
                cmd = "CALL",
                params = params,
                reply = if (params.containsKey("number")) {
                    "${params["number"]} dial kar rahi hoon."
                } else {
                    "${params["contact"]} ko call lagane ke liye dialer khol rahi hoon."
                },
            )
        }

        // 13) SMS / Message
        if (containsAny(lower, "sms", "text message", "message bhej", "msg bhej", "मैसेज भेज")) {
            val numberMatch = Regex("""(\+?\d[\d\s\-]{5,14})""").find(cleaned)
            val params = mutableMapOf<String, String>()
            if (numberMatch != null) params["number"] = numberMatch.value.replace(Regex("""[\s\-]"""), "")
            params["body"] = cleaned
            return buildIntent("SMS", params, "Messages app khol rahi hoon.")
        }

        // 14) Connectivity / System Settings Panels
        if (containsAny(lower, "wifi", "wi-fi", "internet", "hotspot", "mobile data", "वाईफाई", "इंटरनेट")) {
            return buildIntent("WIFI_SETTINGS", mapOf("panel" to "internet"), "Internet aur Wi-Fi panel khol rahi hoon.")
        }
        if (containsAny(lower, "bluetooth", "ब्लूटूथ")) {
            return buildIntent("BLUETOOTH_SETTINGS", mapOf("panel" to "bluetooth"), "Bluetooth settings khol di hain.")
        }
        if (containsAny(lower, "airplane", "flight mode", "फ्लाइट मोड")) {
            return buildIntent("AIRPLANE_SETTINGS", emptyMap(), "Airplane mode settings khol di hain.")
        }
        if (containsAny(lower, "location", "gps", "लोकेशन")) {
            return buildIntent("LOCATION_SETTINGS", emptyMap(), "Location settings khol di hain.")
        }
        if (containsAny(lower, "display setting", "screen setting")) {
            return buildIntent("DISPLAY_SETTINGS", emptyMap(), "Display settings khol di hain.")
        }

        // 15) Device Telemetry & Time/Date
        if (containsAny(lower, "battery", "charge", "charging", "बैटरी", "चार्ज")) {
            return buildIntent("BATTERY_STATUS", mapOf("level" to batteryPercent.toString()), "Abhi phone ki battery $batteryPercent% hai.")
        }
        if (containsAny(lower, "ram", "memory", "model konsa", "speed", "रैम", "मेमोरी")) {
            return buildIntent("RAM_STATUS", emptyMap(), "Phone ki RAM aur recommended offline model check kar rahi hoon.")
        }
        if (containsAny(lower, "storage", "space", "gb free", "स्टोरेज", "जगह")) {
            return buildIntent("STORAGE_STATUS", emptyMap(), "Internal storage check kar rahi hoon.")
        }
        if (containsAny(lower, "time", "kitne baje", "samay", "date", "tarikh", "aaj kya din", "kaun sa din", "today", "समय", "तारीख", "कितने बजे")) {
            return buildIntent("TIME_DATE", emptyMap(), "Abhi ka samay aur date bata rahi hoon.")
        }

        // 16) Direct App Launch (known aliases + flexible "kholo <app>" / "open <app>" extraction)
        val wantsOpen = containsAny(lower, "open", "khol", "chalu", "start", "launch", "on karo", "on kar", "खोल", "ओपन", "चालू")
        val matchedApp = findAppAlias(lower)
        if (matchedApp != null && (wantsOpen || lower.split(" ").size <= 2)) {
            if (matchedApp == "camera") {
                return buildIntent("CAMERA", mapOf("app" to "camera"), "Camera khol rahi hoon — smile!")
            }
            return buildIntent(
                cmd = "OPEN_APP",
                params = mapOf("app" to matchedApp),
                reply = "${matchedApp.replaceFirstChar { it.uppercase() }} khol rahi hoon.",
            )
        }
        if (wantsOpen) {
            val dynamicApp = lower
                .replace(Regex("(please|zara|bhaiya|open|launch|start|kholo|khol do|khol|chalu karo|chalu kar|chalu|karo|kar|app|ko|ओपन|खोलो|खोल|चालू)"), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (dynamicApp.length in 2..24) {
                return buildIntent(
                    cmd = "OPEN_APP",
                    params = mapOf("app" to dynamicApp),
                    reply = "${dynamicApp.replaceFirstChar { it.uppercase() }} dhoond kar khol rahi hoon.",
                )
            }
        }

        // 17) Web / Weather / News Search
        if (containsAny(lower, "search", "google kar", "dhundo", "find on web", "mausam", "weather", "news", "khabar", "score", "cricket", "खोजो", "सर्च", "मौसम")) {
            val query = lower
                .replace(Regex("(search|google karo|google kar|dhundo|find on web|karo|kar|ke liye|सर्च|खोजो)"), "")
                .trim()
                .ifBlank { cleaned }
            return buildIntent(
                cmd = "SEARCH_WEB",
                params = mapOf("query" to query),
                reply = "\"$query\" Google par search kar rahi hoon.",
            )
        }

        // 18) Warm conversational Hinglish replies (offline!)
        val chatReply = when {
            lower.trim().matches(Regex("""(?:hello|helo|hallo|hi|hey|hii|namaste|नमस्ते|हेलो|हैलो)(?:\s+ji)?[.!?]*""")) ->
                "Namaste! Main aapki voice assistant hoon. Torch, alarm, timer, math, YouTube, Maps ya koi app kholne ke liye boliye."
            containsAny(lower, "kaise ho", "kaisi ho", "how are you", "kya haal", "कैसी हो") ->
                "Main bilkul mast aur ready hoon! Bataiye, kya kaam karun?"
            containsAny(lower, "shukriya", "thank", "dhanyavad", "thanks", "धन्यवाद", "शुक्रिया") ->
                "Koi baat nahi ji! Zarurat ho toh bas \"Hello VANI\" boliye ya mic dabaiye."
            containsAny(lower, "tum kaun", "kaun ho", "who are you", "tera naam", "aapka naam") ->
                "Main offline Hinglish voice assistant hoon — local commands aur smart wake-word ke saath kaam karti hoon."
            containsAny(lower, "joke", "chutkula", "hasa do") ->
                "Teacher: Battery kyun khatam hui? Student: Ma'am, raat bhar sapno mein Wi-Fi dhoond raha tha!"
            containsAny(lower, "bye", "alvida", "chalta hoon") ->
                "Bye bye! Apna dhyan rakhiyega, jab chahein bula lena."
            else -> null
        }
        if (chatReply != null) {
            return chatIntent(chatReply)
        }

        // Check offline self-learned brain (auto-learned patterns + token-weight model)
        brainPredictor?.invoke(correctedText, cleaned, false)?.let { pred ->
            return buildLearnedIntent(pred)
        }

        // Fallback: flag for offline Teach-Me responder (zero external APIs)
        return buildIntent(
            cmd = "AI_QUERY",
            params = mapOf("query" to cleaned),
            reply = "Mujhe yeh phrase abhi sikha nahi hai — \"Teach / Fix\" se ek baar bata dijiye!",
            isActionable = false,
        )
    }

    private fun buildLearnedIntent(pred: BrainPrediction): ParsedIntent {
        val reply = when (pred.cmdCode) {
            "TORCH_ON" -> "Torch chalu kar di hai! (Learned)"
            "TORCH_OFF" -> "Torch band kar di hai. (Learned)"
            "BRIGHTNESS" -> "Brightness ${pred.params["level"] ?: "35"}% par set kar rahi hoon. (Learned)"
            "VOLUME" -> "Volume ${pred.params["level"] ?: "60"}% par set kar rahi hoon. (Learned)"
            "ALARM" -> "${pred.params["time"] ?: "07:00"} baje ka alarm set kar rahi hoon. (Learned)"
            "TIMER" -> "Timer chalu kar rahi hoon. (Learned)"
            "OPEN_APP" -> "${(pred.params["app"] ?: "app").replaceFirstChar { it.uppercase() }} khol rahi hoon. (Learned)"
            "YOUTUBE_SEARCH" -> "YouTube par \"${pred.params["query"] ?: "songs"}\" chala rahi hoon. (Learned)"
            "MAPS_SEARCH" -> "Google Maps par \"${pred.params["query"] ?: ""}\" dhoond rahi hoon. (Learned)"
            "CALL" -> "${pred.params["contact"] ?: pred.params["number"] ?: "Contact"} ke liye dialer khol rahi hoon. (Learned)"
            "WIFI_SETTINGS" -> "Wi-Fi & Internet panel khol rahi hoon. (Learned)"
            "BLUETOOTH_SETTINGS" -> "Bluetooth settings khol rahi hoon. (Learned)"
            "MACRO_NIGHT" -> "Night mode chalu kar rahi hoon. (Learned)"
            "MACRO_STUDY" -> "Study mode chalu kar rahi hoon. (Learned)"
            "BATTERY_STATUS" -> "Battery status check kar rahi hoon. (Learned)"
            else -> "Sikha hua command \"${pred.cmdCode}\" chala rahi hoon."
        }
        return buildIntent(
            cmd = pred.cmdCode,
            params = pred.params,
            reply = reply,
            isActionable = true,
        ).copy(
            confidence = pred.confidence,
            isLearnedPrediction = true,
            learnedSource = pred.source,
        )
    }

    private fun trySolveMath(lower: String): Pair<String, String>? {
        // Percentage: "1200 ka 18%" or "18% of 1200"
        Regex("""(\d+(?:\.\d+)?)\s*(?:ka|of)\s*(\d+(?:\.\d+)?)\s*%""").find(lower)?.let { m ->
            val base = m.groupValues[1].toDoubleOrNull() ?: return null
            val pct = m.groupValues[2].toDoubleOrNull() ?: return null
            val ans = formatNumber((base * pct) / 100.0)
            return "${m.groupValues[2]}% of ${m.groupValues[1]}" to ans
        }
        Regex("""(\d+(?:\.\d+)?)\s*%\s*(?:of|ka)\s*(\d+(?:\.\d+)?)""").find(lower)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return null
            val base = m.groupValues[2].toDoubleOrNull() ?: return null
            val ans = formatNumber((base * pct) / 100.0)
            return "${m.groupValues[1]}% of ${m.groupValues[2]}" to ans
        }

        val normalized = lower
            .replace("plus", "+").replace("jodo", "+")
            .replace("minus", "-").replace("ghatao", "-")
            .replace("multiply by", "*").replace("multiplied by", "*").replace("guna", "*").replace("into", "*").replace("x", "*")
            .replace("divided by", "/").replace("divide by", "/").replace("bhaag", "/")
        val match = Regex("""(-?\d+(?:\.\d+)?)\s*([+\-*/])\s*(-?\d+(?:\.\d+)?)""").find(normalized) ?: return null
        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val op = match.groupValues[2]
        val b = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (b != 0.0) a / b else return null
            else -> return null
        }
        return "${formatNumber(a)} $op ${formatNumber(b)}" to formatNumber(result)
    }

    private fun formatNumber(value: Double): String {
        return if (value % 1.0 == 0.0) value.toLong().toString()
        else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    }

    private fun normalizeHinglishNumbers(input: String): String {
        var out = input
        hindiNumbers.forEach { (word, digit) ->
            out = out.replace(Regex("""\b$word\b"""), digit.toString())
        }
        return out
    }

    private fun parseJsonShortcut(shortcut: CustomShortcutEntity): ParsedIntent {
        return runCatching {
            val obj = JSONObject(shortcut.targetValue)
            val cmd = obj.optString("cmd", "CHAT")
            val params = mutableMapOf<String, String>()
            obj.keys().forEach { key ->
                if (key != "cmd") params[key] = obj.optString(key)
            }
            ParsedIntent(
                cmd = cmd,
                params = params,
                jsonPayload = obj.toString(),
                replyHint = "${shortcut.label} chala rahi hoon.",
                confidence = 0.99f,
                isActionable = cmd != "CHAT",
            )
        }.getOrElse {
            chatIntent("Shortcut \"${shortcut.label}\" ka JSON invalid hai.")
        }
    }

    private fun buildIntent(
        cmd: String,
        params: Map<String, String>,
        reply: String,
        isActionable: Boolean = true,
    ): ParsedIntent {
        val obj = JSONObject().apply {
            put("cmd", cmd)
            params.forEach { (k, v) ->
                val intVal = v.toIntOrNull()
                if (intVal != null && (k == "level" || k == "seconds" || k == "hour" || k == "minute")) {
                    put(k, intVal)
                } else {
                    put(k, v)
                }
            }
        }
        return ParsedIntent(
            cmd = cmd,
            params = params,
            jsonPayload = obj.toString(),
            replyHint = reply,
            confidence = if (isActionable) 0.94f else 0.65f,
            isActionable = isActionable,
        )
    }

    private fun chatIntent(reply: String): ParsedIntent {
        val obj = JSONObject().apply {
            put("cmd", "CHAT")
            put("reply", reply)
        }
        return ParsedIntent(
            cmd = "CHAT",
            params = mapOf("reply" to reply),
            jsonPayload = obj.toString(),
            replyHint = reply,
            confidence = 0.85f,
            isActionable = false,
        )
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }

    private fun findAppAlias(lower: String): String? {
        for ((canonical, aliases) in appAliases) {
            if (aliases.any { lower.contains(it) }) return canonical
        }
        return null
    }

    private fun extractPercentNumber(lower: String): Int? {
        val match = Regex("""\b(\d{1,3})\s*%?""").find(lower)
        val n = match?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return n.coerceIn(5, 100)
    }

    private fun extractTime(lower: String): Pair<Int, Int> {
        if (lower.contains("dhai")) return 2 to 30
        if (lower.contains("dedh")) return 1 to 30
        Regex("""saade\s+(\d{1,2})""").find(lower)?.let { m ->
            var h = m.groupValues[1].toInt().coerceIn(0, 23)
            if (containsAny(lower, "pm", "shaam", "sham", "raat", "rat") && h in 1..11) h += 12
            return h to 30
        }
        val colonMatch = Regex("""\b(\d{1,2}):(\d{2})\b""").find(lower)
        if (colonMatch != null) {
            var h = colonMatch.groupValues[1].toInt().coerceIn(0, 23)
            val m = colonMatch.groupValues[2].toInt().coerceIn(0, 59)
            if (containsAny(lower, "pm", "shaam", "sham", "raat", "rat") && h in 1..11) h += 12
            return h to m
        }
        val bajeMatch = Regex("""\b(\d{1,2})\s*(baje|am|pm|बजे)\b""").find(lower)
        if (bajeMatch != null) {
            var h = bajeMatch.groupValues[1].toInt().coerceIn(0, 23)
            val unit = bajeMatch.groupValues[2]
            if ((unit == "pm" || containsAny(lower, "shaam", "sham", "raat", "rat")) && h in 1..11) {
                h += 12
            } else if ((unit == "am" || containsAny(lower, "subah", "morning")) && h == 12) {
                h = 0
            }
            return h to 0
        }
        val cal = Calendar.getInstance()
        return if (cal.get(Calendar.HOUR_OF_DAY) in 19..23 || cal.get(Calendar.HOUR_OF_DAY) in 0..5) {
            7 to 0
        } else {
            ((cal.get(Calendar.HOUR_OF_DAY) + 1) % 24) to 0
        }
    }

    private fun extractTimerSeconds(lower: String): Int {
        if (lower.contains("dedh ghant")) return 5400
        if (lower.contains("dhai ghant")) return 9000
        if (lower.contains("aadha ghant") || lower.contains("half hour")) return 1800
        val match = Regex("""\b(\d{1,3})\s*(sec|second|min|minute|hr|hour|ghanta|ghante|मिनट|सेकंड|घंटे)\b""").find(lower)
        if (match != null) {
            val amount = match.groupValues[1].toInt().coerceIn(1, 360)
            val unit = match.groupValues[2]
            return when {
                unit.startsWith("hr") || unit.startsWith("hour") || unit.startsWith("ghant") || unit == "घंटे" -> amount * 3600
                unit.startsWith("sec") || unit == "सेकंड" -> amount
                else -> amount * 60
            }
        }
        val plainNum = Regex("""\b(\d{1,2})\b""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        return (plainNum ?: 5).coerceIn(1, 120) * 60
    }

    private fun extractCallContact(lower: String): String {
        val cleaned = lower
            .replace(Regex("""(bhaiya|zara|plz|please|ko|call|laga|lagao|laga do|kar|karo|do|phone|dial|कॉल|को|लगा दो|फोन)"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.split(" ").firstOrNull { it.isNotBlank() }?.replaceFirstChar { it.uppercase() } ?: "Mummy"
    }
}
