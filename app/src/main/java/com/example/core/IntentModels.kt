package com.example.core

import android.graphics.drawable.Drawable

data class ParsedIntent(
    val cmd: String,
    val params: Map<String, String> = emptyMap(),
    val jsonPayload: String,
    val replyHint: String,
    val confidence: Float = 0.92f,
    val isActionable: Boolean = true,
    val correctedFrom: String? = null,
    val correctionSummary: String? = null,
    val isLearnedPrediction: Boolean = false,
    val learnedSource: String? = null,
)

enum class ExecutionStatus {
    EXECUTED,
    CHAT,
    INFO,
    NEEDS_PERMISSION,
    ERROR,
}

data class CommandExecutionResult(
    val parsed: ParsedIntent,
    val replyText: String,
    val status: ExecutionStatus,
    val actionTakenLabel: String,
    val latencyMs: Long,
    val requestWriteSettings: Boolean = false,
    val firebaseNotice: String? = null,
    val correctionSummary: String? = null,
    val secondarySteps: List<String> = emptyList(),
)

data class InstalledAppItem(
    val label: String,
    val packageName: String,
    val icon: Drawable? = null,
)

data class DownloadLiveProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedMbps: Float,
    val status: String,
    val errorMessage: String? = null,
)

enum class VoiceState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
}
