package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vaniDataStore: DataStore<Preferences> by preferencesDataStore(name = "vani_prefs")

data class VaniSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val autoListenOnOpen: Boolean = false,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val languageMode: String = "hi-IN", // hi-IN, en-IN, auto
    val selectedLlmId: String = "",
    val autoOpenApps: Boolean = true,
    val showJsonPreview: Boolean = true,
    val wakeWordSensitivity: Float = 0.65f,
    val autoResumeWakeAfterReply: Boolean = true,
    val alwaysOnVoiceMode: Boolean = false,
)

class VaniPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_LISTEN = booleanPreferencesKey("auto_listen_on_open")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val SELECTED_LLM_ID = stringPreferencesKey("selected_llm_id")
        val AUTO_OPEN_APPS = booleanPreferencesKey("auto_open_apps")
        val SHOW_JSON = booleanPreferencesKey("show_json_preview")
        val WAKE_SENSITIVITY = floatPreferencesKey("wake_word_sensitivity")
        val WAKE_AUTO_RESUME = booleanPreferencesKey("wake_word_auto_resume")
        val ALWAYS_ON_VOICE = booleanPreferencesKey("always_on_voice_mode")
    }

    val settingsFlow: Flow<VaniSettings> = context.vaniDataStore.data.map { prefs ->
        val modeName = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val theme = runCatching { ThemeMode.valueOf(modeName) }.getOrDefault(ThemeMode.DARK)
        VaniSettings(
            themeMode = theme,
            autoListenOnOpen = prefs[Keys.AUTO_LISTEN] ?: false,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsSpeechRate = (prefs[Keys.TTS_RATE] ?: 1.0f).coerceIn(0.7f, 1.4f),
            languageMode = prefs[Keys.LANGUAGE_MODE] ?: "hi-IN",
            selectedLlmId = prefs[Keys.SELECTED_LLM_ID] ?: "",
            autoOpenApps = prefs[Keys.AUTO_OPEN_APPS] ?: true,
            showJsonPreview = prefs[Keys.SHOW_JSON] ?: true,
            wakeWordSensitivity = (prefs[Keys.WAKE_SENSITIVITY] ?: 0.65f).coerceIn(0.1f, 1.0f),
            autoResumeWakeAfterReply = prefs[Keys.WAKE_AUTO_RESUME] ?: true,
            alwaysOnVoiceMode = prefs[Keys.ALWAYS_ON_VOICE] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vaniDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAutoListenOnOpen(enabled: Boolean) {
        context.vaniDataStore.edit { it[Keys.AUTO_LISTEN] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.vaniDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.vaniDataStore.edit { it[Keys.TTS_RATE] = rate.coerceIn(0.7f, 1.4f) }
    }

    suspend fun setLanguageMode(lang: String) {
        context.vaniDataStore.edit { it[Keys.LANGUAGE_MODE] = lang }
    }

    suspend fun setSelectedLlmId(id: String) {
        context.vaniDataStore.edit { it[Keys.SELECTED_LLM_ID] = id }
    }

    suspend fun setAutoOpenApps(enabled: Boolean) {
        context.vaniDataStore.edit { it[Keys.AUTO_OPEN_APPS] = enabled }
    }

    suspend fun setShowJsonPreview(enabled: Boolean) {
        context.vaniDataStore.edit { it[Keys.SHOW_JSON] = enabled }
    }

    suspend fun setWakeWordSensitivity(value: Float) {
        context.vaniDataStore.edit { it[Keys.WAKE_SENSITIVITY] = value.coerceIn(0.1f, 1.0f) }
    }

    suspend fun setAutoResumeWakeAfterReply(enabled: Boolean) {
        context.vaniDataStore.edit { it[Keys.WAKE_AUTO_RESUME] = enabled }
    }

    suspend fun setAlwaysOnVoiceMode(enabled: Boolean) {
        context.vaniDataStore.edit { it[Keys.ALWAYS_ON_VOICE] = enabled }
    }
}
