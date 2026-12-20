package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CommandLogEntity::class,
        ModelAssetEntity::class,
        CustomShortcutEntity::class,
        LearnedPatternEntity::class,
        TokenWeightEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class VaniDatabase : RoomDatabase() {
    abstract fun commandLogDao(): CommandLogDao
    abstract fun modelAssetDao(): ModelAssetDao
    abstract fun customShortcutDao(): CustomShortcutDao
    abstract fun learnedBrainDao(): LearnedBrainDao

    companion object {
        @Volatile
        private var INSTANCE: VaniDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `learned_patterns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `phrase` TEXT NOT NULL,
                        `cmdCode` TEXT NOT NULL,
                        `paramsJson` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `hitCount` INTEGER NOT NULL,
                        `confidence` REAL NOT NULL,
                        `lastUsedMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `token_weights` (
                        `token` TEXT NOT NULL,
                        `cmdCode` TEXT NOT NULL,
                        `weight` INTEGER NOT NULL,
                        `lastUpdatedMs` INTEGER NOT NULL,
                        PRIMARY KEY(`token`, `cmdCode`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): VaniDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VaniDatabase::class.java,
                    "vani_offline.db",
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}

object ModelCatalogDefaults {
    const val ID_APP_SHELL = "app_shell_core"
    const val ID_VOSK_EN_IN = "vosk_small_en_in"
    const val ID_VOSK_HI_EN = "vosk_small_hi_en"
    const val ID_PIPER_VOICE = "piper_hi_priyamvada"
    const val ID_LLM_SMOLLM2 = "smollm2_360m_q4"
    const val ID_LLM_QWEN_LITE = "qwen25_05b_iq3"
    const val ID_LLM_QWEN_PRO = "qwen25_05b_q5"
    const val ID_LLM_LLAMA_1B = "llama32_1b_iq3"

    fun defaultAssets(): List<ModelAssetEntity> = listOf(
        ModelAssetEntity(
            id = ID_APP_SHELL,
            name = "Vani Core APK",
            componentType = "APP",
            ramTier = "ALL",
            sizeMb = 35,
            description = "Kotlin UI, Auto-RAM profiler, Hinglish JSON engine, and real device actions.",
            quantLabel = "Installed",
            downloadUrl = "",
            fileName = "built_in",
            downloadedBytes = 35L * 1024 * 1024,
            expectedBytes = 35L * 1024 * 1024,
            status = "BUNDLED",
        ),
        ModelAssetEntity(
            id = ID_VOSK_EN_IN,
            name = "Vosk EN-IN Wake-Word Pack",
            componentType = "STT",
            ramTier = "ALL",
            sizeMb = 36,
            description = "Exact offline \"Hello TARA\" phonetic grammar spotter tuned for Indian accents.",
            quantLabel = "Zip 36 MB",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
            fileName = "vosk-model-small-en-in-0.4.zip",
            expectedBytes = 36L * 1024 * 1024,
        ),
        ModelAssetEntity(
            id = ID_VOSK_HI_EN,
            name = "Vosk Small Hindi + EN",
            componentType = "STT",
            ramTier = "ALL",
            sizeMb = 42,
            description = "Alpha Cephei offline speech recognition tuned for Indian accents & Hinglish.",
            quantLabel = "Zip 42 MB",
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
            fileName = "vosk-model-small-hi-0.22.zip",
            expectedBytes = 42L * 1024 * 1024,
        ),
        ModelAssetEntity(
            id = ID_PIPER_VOICE,
            name = "Sherpa-ONNX Piper Voice",
            componentType = "TTS",
            ramTier = "ALL",
            sizeMb = 25,
            description = "Natural offline Hindi-English neural voice model (.onnx) replacing robotic TTS.",
            quantLabel = "ONNX 25 MB",
            downloadUrl = "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/priyamvada/medium/hi_IN-priyamvada-medium.onnx",
            fileName = "hi_IN-priyamvada-medium.onnx",
            expectedBytes = 25L * 1024 * 1024,
        ),
        ModelAssetEntity(
            id = ID_LLM_SMOLLM2,
            name = "SmolLM2-360M-Instruct",
            componentType = "LLM",
            ramTier = "LITE_4GB",
            sizeMb = 271,
            description = "Ultra-smooth offline brain for 4 GB RAM devices without freezing or lag.",
            quantLabel = "Q4_K_M",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
            fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
            expectedBytes = 271L * 1024 * 1024,
        ),
        ModelAssetEntity(
            id = ID_LLM_QWEN_LITE,
            name = "Qwen2.5-0.5B-Instruct",
            componentType = "LLM",
            ramTier = "BALANCED_6GB",
            sizeMb = 310,
            description = "Balanced Hindi/Hinglish understanding with crisp JSON command accuracy.",
            quantLabel = "Q3_K_M",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q3_k_m.gguf",
            fileName = "qwen2.5-0.5b-instruct-q3_k_m.gguf",
            expectedBytes = 310L * 1024 * 1024,
        ),
        ModelAssetEntity(
            id = ID_LLM_QWEN_PRO,
            name = "Qwen2.5-0.5B-Instruct",
            componentType = "LLM",
            ramTier = "PRO_8GB",
            sizeMb = 385,
            description = "High-precision 6 GB–8 GB+ brain for indirect, natural Hinglish commands.",
            quantLabel = "Q5_K_M",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q5_k_m.gguf",
            fileName = "qwen2.5-0.5b-instruct-q5_k_m.gguf",
            expectedBytes = 385L * 1024 * 1024,
        ),
        ModelAssetEntity(
            id = ID_LLM_LLAMA_1B,
            name = "Llama-3.2-1B-Instruct",
            componentType = "LLM",
            ramTier = "PRO_8GB",
            sizeMb = 390,
            description = "Compact 1B reasoning option for 8 GB+ flagship phones staying under 500 MB.",
            quantLabel = "IQ3_XXS",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-IQ3_XXS.gguf",
            fileName = "Llama-3.2-1B-Instruct-IQ3_XXS.gguf",
            expectedBytes = 390L * 1024 * 1024,
        ),
    )

    fun defaultShortcuts(): List<CustomShortcutEntity> = listOf(
        CustomShortcutEntity(
            triggerPhrase = "night mode",
            label = "Night Mode",
            actionType = "MACRO_NIGHT",
            targetValue = "Brightness 15%, Volume 15%, Torch Off",
        ),
        CustomShortcutEntity(
            triggerPhrase = "study mode",
            label = "Study Mode",
            actionType = "MACRO_STUDY",
            targetValue = "Brightness 55%, Mute Media, 25m Timer",
        ),
        CustomShortcutEntity(
            triggerPhrase = "youtube kholo",
            label = "Open YouTube",
            actionType = "OPEN_APP",
            targetValue = "youtube",
        ),
    )
}
