package ai.typhoon.app.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every sensitive capability is gated behind an explicit, revocable grant.
 * Grants are stored on-device only and are surfaced in the Privacy dashboard.
 */
@Singleton
class ConsentManager @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    enum class Capability(val key: String, val title: String, val explanation: String) {
        PHONE_CALLS("phone_calls", "Place phone calls", "Typhoon will always show a confirmation before dialling."),
        SMS("sms", "Send SMS messages", "Typhoon will show the recipient and message before sending."),
        NOTIFICATION_READ("notification_read", "Read notifications", "Lets Typhoon summarise what needs your attention."),
        CONTACTS("contacts", "Look up contacts", "Resolve names such as “call Mum” to a number."),
        CALENDAR("calendar", "Read & write calendar", "Create and review events in your calendar app."),
        MEMORY("memory", "Remember preferences", "Save notes you explicitly ask Typhoon to keep."),
        SMART_HOME("smart_home", "Control smart home", "Send commands to supported home hubs."),
        ALWAYS_LISTEN("always_listen", "Wake word in background", "Keeps the microphone open for “Hey Typhoon” — off by default."),
        CLOUD_AI("cloud_ai", "Cloud AI processing", "Send conversation text to the configured AI provider."),
    }

    private val consentKey = stringSetPreferencesKey("consent_granted")

    val granted: Flow<Set<String>> = dataStore.data.map { it[consentKey] ?: emptySet() }

    suspend fun isGranted(capability: Capability): Boolean =
        granted.first().contains(capability.key)

    suspend fun grant(capability: Capability) = dataStore.edit { prefs ->
        val current = prefs[consentKey] ?: emptySet()
        prefs[consentKey] = current + capability.key
    }

    suspend fun revoke(capability: Capability) = dataStore.edit { prefs ->
        val current = prefs[consentKey] ?: emptySet()
        prefs[consentKey] = current - capability.key
    }

    suspend fun revokeAll() = dataStore.edit { it.remove(consentKey) }
}
