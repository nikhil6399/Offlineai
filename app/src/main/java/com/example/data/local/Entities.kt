package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawText: String,
    val cmdCode: String,
    val jsonPayload: String,
    val replyText: String,
    val status: String, // EXECUTED, CHAT, NEEDS_PERMISSION, INFO, ERROR
    val latencyMs: Long,
    val source: String, // VOICE, TEXT, CHIP, MACRO, WAKEWORD
    val timestampMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "model_assets")
data class ModelAssetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val componentType: String, // APP, STT, TTS, LLM
    val ramTier: String, // ALL, LITE_4GB, BALANCED_6GB, PRO_8GB
    val sizeMb: Int,
    val description: String,
    val quantLabel: String,
    val downloadUrl: String,
    val fileName: String,
    val downloadedBytes: Long = 0L,
    val expectedBytes: Long = 0L,
    val status: String = "NOT_DOWNLOADED", // BUNDLED, NOT_DOWNLOADED, DOWNLOADING, DOWNLOADED, ERROR
    val localPath: String? = null,
    val lastUpdatedMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_shortcuts")
data class CustomShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val triggerPhrase: String,
    val label: String,
    val actionType: String, // CONTACT_CALL, OPEN_APP, MACRO_NIGHT, MACRO_STUDY, CUSTOM_JSON
    val targetValue: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "learned_patterns")
data class LearnedPatternEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val phrase: String, // normalized phrase (exact or misheard!)
    val cmdCode: String,
    val paramsJson: String = "{}",
    val source: String = "AUTO_LEARNED", // USER_TAUGHT, AUTO_LEARNED, REINFORCED
    val hitCount: Int = 1,
    val confidence: Float = 0.72f,
    val lastUsedMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "token_weights",
    primaryKeys = ["token", "cmdCode"],
)
data class TokenWeightEntity(
    val token: String,
    val cmdCode: String,
    val weight: Int = 1,
    val lastUpdatedMs: Long = System.currentTimeMillis(),
)
