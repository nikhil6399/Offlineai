package com.example.core

/**
 * 100% offline local fallback responder used when neither built-in rules,
 * offline unit/date/knowledge solvers, nor the self-learning Room brain match
 * a phrase. Zero external API calls or cloud keys are used.
 */
data class AiReply(
    val text: String,
    val isPlaceholder: Boolean,
    val requiresFirebaseNotice: String? = null,
)

interface AiRepository {
    suspend fun answerGeneralQuery(query: String): AiReply
}

class OfflinePlaceholderAiRepository : AiRepository {
    override suspend fun answerGeneralQuery(query: String): AiReply {
        return AiReply(
            text = "\"$query\" mujhe abhi nahi aata — niche \"Teach / Fix\" dabakar ek baar sikha dijiye, phir main hamesha bina internet ke yaad rakhungi! (Main torch, alarm, timer, math, unit convert, date, YouTube, Maps aur multi-step kaam turant kar sakti hoon.)",
            isPlaceholder = false,
            requiresFirebaseNotice = "100% Offline Brain • Koi API nahi — ek baar sikhayein, hamesha yaad rahe.",
        )
    }
}
