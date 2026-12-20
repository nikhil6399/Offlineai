package com.example.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class SolvedAnswer(
    val cmdCode: String,
    val badgeLabel: String,
    val answerText: String,
    val params: Map<String, String>,
)

/**
 * Pure on-device solver for unit conversions, date/day math, and practical
 * everyday Hinglish tech/life questions — 100% offline, zero API calls.
 */
object OfflineUnitAndDateSolver {

    fun trySolve(lower: String): SolvedAnswer? {
        tryUnitConversion(lower)?.let { return it }
        tryDateMath(lower)?.let { return it }
        tryOfflineKnowledge(lower)?.let { return it }
        return null
    }

    private fun tryUnitConversion(lower: String): SolvedAnswer? {
        val unitAlternation = "kilometer|kilometre|miles|mile|meter|metre|feet|inch|kilogram|grams|gram|pound|lbs|lb|celsius|fahrenheit|hours|hour|ghante|ghanta|minute|second|km|cm|ft|kg|gb|mb|kb|hr|min|sec|m|g|c|f"
        val pattern = Regex("""(-?\d+(?:\.\d+)?)\s*($unitAlternation)\b\s*(?:to|in|mein|kitne|kitna|=)\s*($unitAlternation)\b""")
        val match = pattern.find(lower) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val from = normalizeUnit(match.groupValues[2])
        val to = normalizeUnit(match.groupValues[3])
        if (from == to) return null

        val converted: Double? = when ("$from->$to") {
            "km->m" -> value * 1000.0
            "m->km" -> value / 1000.0
            "m->cm" -> value * 100.0
            "cm->m" -> value / 100.0
            "km->mile" -> value * 0.621371
            "mile->km" -> value * 1.60934
            "m->ft" -> value * 3.28084
            "ft->m" -> value / 3.28084
            "ft->inch" -> value * 12.0
            "inch->cm" -> value * 2.54
            "cm->inch" -> value / 2.54
            "kg->g" -> value * 1000.0
            "g->kg" -> value / 1000.0
            "kg->lb" -> value * 2.20462
            "lb->kg" -> value * 0.453592
            "c->f" -> (value * 9.0 / 5.0) + 32.0
            "f->c" -> (value - 32.0) * 5.0 / 9.0
            "gb->mb" -> value * 1024.0
            "mb->gb" -> value / 1024.0
            "mb->kb" -> value * 1024.0
            "kb->mb" -> value / 1024.0
            "hr->min" -> value * 60.0
            "min->hr" -> value / 60.0
            "min->sec" -> value * 60.0
            "sec->min" -> value / 60.0
            "hr->sec" -> value * 3600.0
            else -> null
        }
        converted ?: return null

        val fmtVal = fmt(value)
        val fmtOut = fmt(converted)
        return SolvedAnswer(
            cmdCode = "UNIT_CONVERT",
            badgeLabel = "$fmtOut $to",
            answerText = "$fmtVal $from = $fmtOut $to hota hai.",
            params = mapOf("from" to "$fmtVal $from", "to" to "$fmtOut $to"),
        )
    }

    private fun tryDateMath(lower: String): SolvedAnswer? {
        val cal = Calendar.getInstance()
        val fmtDay = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault())
        return when {
            lower.contains("parso") && (lower.contains("date") || lower.contains("din") || lower.contains("tarikh")) -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                val s = fmtDay.format(cal.time)
                SolvedAnswer("DATE_INFO", "Parso", "Parso $s hoga.", mapOf("date" to s))
            }
            (lower.contains("kal") || lower.contains("tomorrow")) && (lower.contains("date") || lower.contains("din") || lower.contains("tarikh") || lower.contains("day")) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                val s = fmtDay.format(cal.time)
                SolvedAnswer("DATE_INFO", "Kal", "Kal $s hoga.", mapOf("date" to s))
            }
            lower.contains("is mahine") && lower.contains("kitne din") -> {
                val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val month = SimpleDateFormat("MMMM", Locale.getDefault()).format(cal.time)
                SolvedAnswer("DATE_INFO", "$days days", "$month mein kul $days din hain.", mapOf("days" to days.toString()))
            }
            else -> null
        }
    }

    private fun tryOfflineKnowledge(lower: String): SolvedAnswer? {
        val qaList = listOf(
            listOf("battery kaise bachaye", "battery save", "battery drain", "battery bachane") to
                "Battery bachane ke 4 tareeke: (1) Brightness kam rakhein (20–35%), (2) Dark mode use karein, (3) Unused Wi-Fi/Bluetooth/GPS off karein, (4) Background heavy apps restrict karein.",
            listOf("phone hang", "phone slow", "fast kaise", "lag ho raha") to
                "Phone fast karne ke liye: (1) Storage mein kam se kam 2–3 GB free rakhein, (2) Heavy unused apps uninstall karein, (3) Hafte mein 1 baar restart karein, (4) Auto-RAM Lite model pack chunein.",
            listOf("screenshot kaise", "screen shot kaise") to
                "Screenshot lene ke liye Power button + Volume Down button ek saath dabayein (ya 3 fingers se swipe down karein).",
            listOf("aankh dard", "eye strain", "night light", "neend nahi aa rahi") to
                "Raat mein brightness 15–20% rakhein, Night Mode chalayein, aur 20-20-20 rule follow karein: har 20 min mein 20 sec door dekhein.",
            listOf("padhai kaise", "focus kaise", "pomodoro", "concentration") to
                "Pomodoro technique try karein: 25 min focused study + 5 min break. Mujhe bas \"Study mode\" boliye — main 25 min timer aur medium brightness set kar dungi!",
            listOf("hotspot kaise", "internet share") to
                "Hotspot on karne ke liye Quick Settings pull down karein ya mujhe \"Wi-Fi settings kholo\" boliye.",
        )
        for ((keys, answer) in qaList) {
            if (keys.any { lower.contains(it) }) {
                return SolvedAnswer(
                    cmdCode = "OFFLINE_QA",
                    badgeLabel = "Smart Tip",
                    answerText = answer,
                    params = mapOf("source" to "offline_kb"),
                )
            }
        }
        return null
    }

    private fun normalizeUnit(raw: String): String = when {
        raw.startsWith("km") || raw.startsWith("kilo") && raw.endsWith("m") -> "km"
        raw.startsWith("kilo") && raw.endsWith("e") -> "km"
        raw == "m" || raw.startsWith("met") -> "m"
        raw == "cm" -> "cm"
        raw.startsWith("mile") -> "mile"
        raw == "ft" || raw.startsWith("feet") -> "ft"
        raw.startsWith("inch") -> "inch"
        raw == "kg" || raw.startsWith("kilogram") -> "kg"
        raw == "g" || raw.startsWith("gram") -> "g"
        raw.startsWith("lb") || raw.startsWith("pound") -> "lb"
        raw == "c" || raw.startsWith("cels") -> "c"
        raw == "f" || raw.startsWith("fahr") -> "f"
        raw == "gb" -> "gb"
        raw == "mb" -> "mb"
        raw == "kb" -> "kb"
        raw.startsWith("hr") || raw.startsWith("hour") || raw.startsWith("ghant") -> "hr"
        raw.startsWith("min") -> "min"
        raw.startsWith("sec") -> "sec"
        else -> raw
    }

    private fun fmt(v: Double): String {
        return if (v % 1.0 == 0.0) v.toLong().toString()
        else String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')
    }
}
