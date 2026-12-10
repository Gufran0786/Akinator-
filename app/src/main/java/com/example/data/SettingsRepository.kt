package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.GameLanguage
import com.example.model.HapticStrength
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mindgenie_settings"
)

const val DEFAULT_CUSTOM_GEMINI_MODEL = "gemini-3.8-flash"

val CUSTOM_GEMINI_MODEL_PRESETS = listOf(
    "gemini-3.8-flash",
    "gemini-2.5-flash",
    "gemini-2.5-flash-lite",
    "gemini-2.5-pro"
)

fun normalizeGeminiModelId(rawModel: String?): String {
    val cleaned = rawModel.orEmpty().trim().removePrefix("models/")
    if (cleaned.isBlank()) return DEFAULT_CUSTOM_GEMINI_MODEL
    val lower = cleaned.lowercase()
    return when {
        lower.startsWith("gemini-1.") ||
            lower.startsWith("gemini-2.0") ||
            lower == "gemini-pro" ||
            lower == "gemini-pro-vision" -> DEFAULT_CUSTOM_GEMINI_MODEL
        else -> cleaned
    }
}

data class AppSettings(
    val useCustomApiKey: Boolean = false,
    val customApiKey: String = "",
    val customModelName: String = DEFAULT_CUSTOM_GEMINI_MODEL,
    val availableCustomModels: List<String> = emptyList(),
    val turboMode: Boolean = true,
    val accuracyThreshold: Int = 97,
    val maxQuestions: Int = 0,
    val language: GameLanguage = GameLanguage.ENGLISH,
    val hapticEnabled: Boolean = true,
    val hapticStrength: HapticStrength = HapticStrength.MEDIUM,
    val autoFetchImage: Boolean = true,
    val skipSplash: Boolean = false,
    val learnedCharacters: List<String> = emptyList()
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val USE_CUSTOM_API_KEY = booleanPreferencesKey("use_custom_api_key")
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        val CUSTOM_MODEL_NAME = stringPreferencesKey("custom_model_name")
        val AVAILABLE_CUSTOM_MODELS = stringPreferencesKey("available_custom_models")
        val TURBO_MODE = booleanPreferencesKey("turbo_mode")
        val ACCURACY_THRESHOLD = intPreferencesKey("accuracy_threshold")
        val MAX_QUESTIONS = intPreferencesKey("max_questions")
        val LANGUAGE = stringPreferencesKey("language")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val HAPTIC_STRENGTH = stringPreferencesKey("haptic_strength")
        val AUTO_FETCH_IMAGE = booleanPreferencesKey("auto_fetch_image")
        val SKIP_SPLASH = booleanPreferencesKey("skip_splash")
        val LEARNED_CHARACTERS = stringPreferencesKey("learned_characters")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val languageName = prefs[Keys.LANGUAGE] ?: GameLanguage.ENGLISH.name
        val strengthName = prefs[Keys.HAPTIC_STRENGTH] ?: HapticStrength.MEDIUM.name
        val rawMaxQ = prefs[Keys.MAX_QUESTIONS] ?: 0
        val learnedRaw = prefs[Keys.LEARNED_CHARACTERS].orEmpty()
        val learnedList = learnedRaw.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val availableModelsRaw = prefs[Keys.AVAILABLE_CUSTOM_MODELS].orEmpty()
        val availableModelsList = availableModelsRaw.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        AppSettings(
            useCustomApiKey = prefs[Keys.USE_CUSTOM_API_KEY] ?: false,
            customApiKey = prefs[Keys.CUSTOM_API_KEY] ?: "",
            customModelName = normalizeGeminiModelId(prefs[Keys.CUSTOM_MODEL_NAME]),
            availableCustomModels = availableModelsList,
            turboMode = prefs[Keys.TURBO_MODE] ?: true,
            accuracyThreshold = (prefs[Keys.ACCURACY_THRESHOLD] ?: 97).coerceIn(85, 100),
            maxQuestions = if (rawMaxQ == 0) 0 else rawMaxQ.coerceIn(15, 60),
            language = GameLanguage.entries.firstOrNull { it.name == languageName }
                ?: GameLanguage.ENGLISH,
            hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            hapticStrength = HapticStrength.entries.firstOrNull { it.name == strengthName }
                ?: HapticStrength.MEDIUM,
            autoFetchImage = prefs[Keys.AUTO_FETCH_IMAGE] ?: true,
            skipSplash = prefs[Keys.SKIP_SPLASH] ?: false,
            learnedCharacters = learnedList
        )
    }

    suspend fun setUseCustomApiKey(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_CUSTOM_API_KEY] = enabled }
    }

    suspend fun saveCustomApiKey(apiKey: String, autoEnable: Boolean = true) {
        val trimmed = apiKey.trim()
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_API_KEY] = trimmed
            if (autoEnable && trimmed.isNotEmpty()) {
                prefs[Keys.USE_CUSTOM_API_KEY] = true
            }
        }
    }

    suspend fun clearCustomApiKey() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.CUSTOM_API_KEY)
            prefs.remove(Keys.AVAILABLE_CUSTOM_MODELS)
            prefs[Keys.USE_CUSTOM_API_KEY] = false
        }
    }

    suspend fun setCustomModelName(model: String) {
        context.settingsDataStore.edit {
            it[Keys.CUSTOM_MODEL_NAME] = normalizeGeminiModelId(model)
        }
    }

    suspend fun setAvailableCustomModels(models: List<String>) {
        val cleaned = models.map { normalizeGeminiModelId(it) }
            .filter { it.isNotBlank() }
            .distinct()
        context.settingsDataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(Keys.AVAILABLE_CUSTOM_MODELS)
            } else {
                prefs[Keys.AVAILABLE_CUSTOM_MODELS] = cleaned.joinToString("\n")
                val current = normalizeGeminiModelId(prefs[Keys.CUSTOM_MODEL_NAME])
                if (current !in cleaned) {
                    prefs[Keys.CUSTOM_MODEL_NAME] = cleaned.first()
                }
            }
        }
    }

    suspend fun setTurboMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.TURBO_MODE] = enabled }
    }

    suspend fun setAccuracyThreshold(threshold: Int) {
        context.settingsDataStore.edit { it[Keys.ACCURACY_THRESHOLD] = threshold.coerceIn(85, 100) }
    }

    suspend fun setMaxQuestions(maxQuestions: Int) {
        val value = if (maxQuestions <= 0) 0 else maxQuestions.coerceIn(15, 60)
        context.settingsDataStore.edit { it[Keys.MAX_QUESTIONS] = value }
    }

    suspend fun setLanguage(language: GameLanguage) {
        context.settingsDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setHapticEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HAPTIC_ENABLED] = enabled }
    }

    suspend fun setHapticStrength(strength: HapticStrength) {
        context.settingsDataStore.edit { it[Keys.HAPTIC_STRENGTH] = strength.name }
    }

    suspend fun setAutoFetchImage(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_FETCH_IMAGE] = enabled }
    }

    suspend fun setSkipSplash(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SKIP_SPLASH] = enabled }
    }

    suspend fun addLearnedCharacter(characterName: String) {
        val clean = characterName.trim().replace("\n", " ")
        if (clean.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            val existing = prefs[Keys.LEARNED_CHARACTERS].orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
            val updated = (listOf(clean) + existing).take(12)
            prefs[Keys.LEARNED_CHARACTERS] = updated.joinToString("\n")
        }
    }
}
