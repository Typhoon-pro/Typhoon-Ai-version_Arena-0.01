package ai.typhoon.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import ai.typhoon.app.ai.Backend
import ai.typhoon.app.security.SecureKeyStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** User-facing preferences. Non-secret values only — API keys live in [SecureKeyStore]. */
@Singleton
class SettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val secureKeyStore: SecureKeyStore,
) {
    data class Snapshot(
        val backend: Backend,
        val offlineOnly: Boolean,
        val speakReplies: Boolean,
        val wakeWordEnabled: Boolean,
        val themeMode: String,
        val language: String,
        val speechRate: Float,
        val userPreferredName: String,
        val memoryEnabled: Boolean,
        val appLockEnabled: Boolean,
        val weatherCity: String,
        val hasApiKey: Boolean,
        val dynamicColor: Boolean,
    )

    val snapshot: Flow<Snapshot> = dataStore.data.map { p ->
        Snapshot(
            backend = runCatching { Backend.valueOf((p[KEY_BACKEND] ?: "GEMINI").uppercase()) }
                .getOrDefault(Backend.GEMINI),
            offlineOnly = p[KEY_OFFLINE_ONLY] ?: false,
            speakReplies = p[KEY_SPEAK_REPLIES] ?: true,
            wakeWordEnabled = p[KEY_WAKE_WORD] ?: false,
            themeMode = p[KEY_THEME] ?: "system",
            language = p[KEY_LANGUAGE] ?: java.util.Locale.getDefault().language,
            speechRate = p[KEY_SPEECH_RATE] ?: 1.0f,
            userPreferredName = p[KEY_PREFERRED_NAME] ?: "",
            memoryEnabled = p[KEY_MEMORY_ENABLED] ?: true,
            appLockEnabled = p[KEY_APP_LOCK] ?: false,
            weatherCity = p[KEY_WEATHER_CITY] ?: "",
            hasApiKey = p[KEY_HAS_API_KEY] ?: false,
            dynamicColor = p[KEY_DYNAMIC_COLOR] ?: true,
        )
    }

    suspend fun setBackend(backend: Backend) = edit { it[KEY_BACKEND] = backend.name }
    suspend fun setOfflineOnly(value: Boolean) = edit { it[KEY_OFFLINE_ONLY] = value }
    suspend fun setSpeakReplies(value: Boolean) = edit { it[KEY_SPEAK_REPLIES] = value }
    suspend fun setWakeWordEnabled(value: Boolean) = edit { it[KEY_WAKE_WORD] = value }
    suspend fun setThemeMode(value: String) = edit { it[KEY_THEME] = value }
    suspend fun setLanguage(value: String) = edit { it[KEY_LANGUAGE] = value }
    suspend fun setSpeechRate(value: Float) = edit { it[KEY_SPEECH_RATE] = value.coerceIn(0.5f, 2.0f) }
    suspend fun setUserPreferredName(value: String) = edit { it[KEY_PREFERRED_NAME] = value.take(48) }
    suspend fun setMemoryEnabled(value: Boolean) = edit { it[KEY_MEMORY_ENABLED] = value }
    suspend fun setAppLockEnabled(value: Boolean) = edit { it[KEY_APP_LOCK] = value }
    suspend fun setWeatherCity(value: String) = edit { it[KEY_WEATHER_CITY] = value.take(64) }
    suspend fun setDynamicColor(value: Boolean) = edit { it[KEY_DYNAMIC_COLOR] = value }

    suspend fun saveApiKey(key: String) {
        if (key.isBlank()) {
            secureKeyStore.remove(SecureKeyStore.ALIAS_GEMINI)
            edit { it[KEY_HAS_API_KEY] = false }
        } else {
            secureKeyStore.put(SecureKeyStore.ALIAS_GEMINI, key.trim())
            edit { it[KEY_HAS_API_KEY] = true }
        }
    }

    fun geminiKey(): String? =
        secureKeyStore.get(SecureKeyStore.ALIAS_GEMINI)?.takeIf { it.isNotBlank() }

    suspend fun current(): Snapshot = snapshot.first()

    /** Toggle a consent flag and mirror memory preference into settings. */
    suspend fun syncMemoryPreference(enabled: Boolean) {
        setMemoryEnabled(enabled)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit(block)
    }

    companion object {
        private val KEY_BACKEND = stringPreferencesKey("backend")
        private val KEY_OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        private val KEY_SPEAK_REPLIES = booleanPreferencesKey("speak_replies")
        private val KEY_WAKE_WORD = booleanPreferencesKey("wake_word_enabled")
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_SPEECH_RATE = floatPreferencesKey("speech_rate")
        private val KEY_PREFERRED_NAME = stringPreferencesKey("preferred_name")
        private val KEY_MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        private val KEY_APP_LOCK = booleanPreferencesKey("app_lock")
        private val KEY_WEATHER_CITY = stringPreferencesKey("weather_city")
        private val KEY_HAS_API_KEY = booleanPreferencesKey("has_api_key")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")

        fun dataStore(context: Context): DataStore<Preferences> =
            androidx.datastore.preferences.core.PreferenceDataStoreFactory.create {
                context.preferencesDataStoreFile("typhoon_settings")
            }
    }
}
