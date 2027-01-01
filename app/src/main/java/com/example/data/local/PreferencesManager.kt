package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiSettingsConfig
import com.example.model.AppLanguage
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.storeDataStore: DataStore<Preferences> by preferencesDataStore(name = "sweetapp_prefs")

class PreferencesManager(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val WORKER_BASE_URL = stringPreferencesKey("worker_base_url")
        val AI_SECURITY_ENABLED = booleanPreferencesKey("ai_security_enabled")
        val USE_CUSTOM_GEMINI_API = booleanPreferencesKey("use_custom_gemini_api")
        val CUSTOM_GEMINI_API_KEY = stringPreferencesKey("custom_gemini_api_key")
        val CUSTOM_GEMINI_MODEL = stringPreferencesKey("custom_gemini_model")
        val CUSTOM_STORE_LOGO_PATH = stringPreferencesKey("custom_store_logo_path")
    }

    val themeMode: Flow<ThemeMode> = context.storeDataStore.data.map { prefs ->
        enumValues<ThemeMode>().firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM
    }

    val language: Flow<AppLanguage> = context.storeDataStore.data.map { prefs ->
        enumValues<AppLanguage>().firstOrNull { it.name == prefs[Keys.APP_LANGUAGE] } ?: AppLanguage.EN
    }

    val workerBaseUrl: Flow<String> = context.storeDataStore.data.map { prefs ->
        prefs[Keys.WORKER_BASE_URL] ?: ""
    }

    val aiSecurityEnabled: Flow<Boolean> = context.storeDataStore.data.map { prefs ->
        prefs[Keys.AI_SECURITY_ENABLED] ?: true
    }

    val customStoreLogoPath: Flow<String> = context.storeDataStore.data.map { prefs ->
        prefs[Keys.CUSTOM_STORE_LOGO_PATH].orEmpty()
    }

    val aiSettings: Flow<AiSettingsConfig> = context.storeDataStore.data.map { prefs ->
        AiSettingsConfig(
            useCustomApi = prefs[Keys.USE_CUSTOM_GEMINI_API] ?: false,
            apiKey = prefs[Keys.CUSTOM_GEMINI_API_KEY].orEmpty(),
            modelName = prefs[Keys.CUSTOM_GEMINI_MODEL]?.takeIf { it.isNotBlank() } ?: "sweet-neural-pro",
            aiSecurityEnabled = prefs[Keys.AI_SECURITY_ENABLED] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.storeDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.storeDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setWorkerBaseUrl(url: String) {
        context.storeDataStore.edit { it[Keys.WORKER_BASE_URL] = url.trim().trimEnd('/') }
    }

    suspend fun setAiSecurityEnabled(enabled: Boolean) {
        context.storeDataStore.edit { it[Keys.AI_SECURITY_ENABLED] = enabled }
    }

    suspend fun saveCustomStoreLogoPath(path: String) {
        context.storeDataStore.edit { it[Keys.CUSTOM_STORE_LOGO_PATH] = path.trim() }
    }

    suspend fun clearCustomStoreLogoPath() {
        context.storeDataStore.edit { it[Keys.CUSTOM_STORE_LOGO_PATH] = "" }
    }

    suspend fun saveCustomAiSettings(useCustomApi: Boolean, apiKey: String, modelName: String) {
        context.storeDataStore.edit { prefs ->
            prefs[Keys.USE_CUSTOM_GEMINI_API] = useCustomApi
            prefs[Keys.CUSTOM_GEMINI_API_KEY] = apiKey.trim()
            prefs[Keys.CUSTOM_GEMINI_MODEL] = modelName.trim().ifBlank { "sweet-neural-pro" }
        }
    }

    suspend fun clearCustomAiSettings() {
        context.storeDataStore.edit { prefs ->
            prefs[Keys.USE_CUSTOM_GEMINI_API] = false
            prefs[Keys.CUSTOM_GEMINI_API_KEY] = ""
            prefs[Keys.CUSTOM_GEMINI_MODEL] = "sweet-neural-pro"
        }
    }
}
