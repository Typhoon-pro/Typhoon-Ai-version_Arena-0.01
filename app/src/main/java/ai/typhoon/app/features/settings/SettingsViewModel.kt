package ai.typhoon.app.features.settings

import ai.typhoon.app.ai.Backend
import ai.typhoon.app.data.ConversationRepository
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.security.AppLock
import ai.typhoon.app.security.AuditLogger
import ai.typhoon.app.security.ConsentManager
import ai.typhoon.app.security.SecureKeyStore
import ai.typhoon.app.tools.SmartHomeTool
import ai.typhoon.app.voice.wake.WakeWordService
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings + privacy dashboard. Everything the user can grant, revoke, or erase
 * is surfaced here in one place — no hidden switches.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val consent: ConsentManager,
    private val audit: AuditLogger,
    private val conversations: ConversationRepository,
    private val keyStore: SecureKeyStore,
    private val appLock: AppLock,
    private val memories: ai.typhoon.app.data.MemoryRepository,
    private val notes: ai.typhoon.app.data.NotesRepository,
    private val reminders: ai.typhoon.app.features.reminders.RemindersRepository,
    private val notificationStore: ai.typhoon.app.tools.android.NotificationStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class UiState(
        val snapshot: SettingsStore.Snapshot? = null,
        val grants: Set<String> = emptySet(),
        val auditEntries: List<AuditLogger.Entry> = emptyList(),
        val lockCapability: AppLock.Capability = AppLock.Capability.NONE,
        val smartHomeConfigured: Boolean = false,
        val exactAlarmsAllowed: Boolean = true,
        val message: String? = null,
    )

    private val _message = MutableStateFlow<String?>(null)

    /**
     * Bumped when the screen resumes, so revocable system grants (exact alarms)
     * are re-read rather than staying stale after a trip to Settings.
     */
    private val systemGrantTick = MutableStateFlow(0)

    val uiState: StateFlow<UiState> = combine(
        settings.snapshot,
        consent.granted,
        audit.observe(),
    ) { snapshot, grants, entries ->
        UiState(
            snapshot = snapshot,
            grants = grants,
            auditEntries = entries,
            lockCapability = appLock.capability(),
            smartHomeConfigured = keyStore.has(SmartHomeTool.HOOK_ALIAS),
            message = _message.value,
        )
    }.combine(_message) { state, message -> state.copy(message = message) }
        .combine(systemGrantTick) { state, _ ->
            state.copy(
                exactAlarmsAllowed =
                    ai.typhoon.app.security.Permissions.canScheduleExactAlarms(context),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    fun setBackend(backend: Backend) = launch { settings.setBackend(backend) }
    fun setOfflineOnly(value: Boolean) = launch { settings.setOfflineOnly(value) }
    fun setSpeakReplies(value: Boolean) = launch { settings.setSpeakReplies(value) }
    fun setTheme(mode: String) = launch { settings.setThemeMode(mode) }
    fun setLanguage(tag: String) = launch { settings.setLanguage(tag) }
    fun setSpeechRate(rate: Float) = launch { settings.setSpeechRate(rate) }
    fun setPreferredName(name: String) = launch { settings.setUserPreferredName(name) }
    fun setWeatherCity(city: String) = launch { settings.setWeatherCity(city) }
    fun setDynamicColor(value: Boolean) = launch { settings.setDynamicColor(value) }

    fun saveApiKey(key: String) = launch {
        settings.saveApiKey(key)
        _message.value = if (key.isBlank()) "Key removed." else "Key stored encrypted on this device."
        audit.log("settings.api_key", if (key.isBlank()) "removed" else "updated")
    }

    fun maskApiKey(): String? = keyStore.masked(SecureKeyStore.ALIAS_GEMINI)

    fun grant(capability: ConsentManager.Capability) = launch {
        consent.grant(capability)
        audit.log("consent.granted", capability.key)
        if (capability == ConsentManager.Capability.ALWAYS_LISTEN) {
            WakeWordService.start(context)
        }
    }

    fun revoke(capability: ConsentManager.Capability) = launch {
        consent.revoke(capability)
        audit.log("consent.revoked", capability.key)
        if (capability == ConsentManager.Capability.ALWAYS_LISTEN) {
            WakeWordService.stop(context)
            settings.setWakeWordEnabled(false)
        }
    }

    fun isGranted(capability: ConsentManager.Capability): Boolean =
        uiState.value.grants.contains(capability.key)

    /** Re-read revocable system grants (exact alarms) after a trip to Settings. */
    fun refreshSystemGrants() {
        systemGrantTick.value += 1
    }

    /** Opens the system screen where exact alarms can be re-enabled. */
    fun openExactAlarmSettings() {
        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            android.content.Intent(
                android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                android.net.Uri.parse("package:${context.packageName}"),
            )
        } else {
            android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
        }
        runCatching {
            context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun saveSmartHomeHook(url: String) = launch {
        if (!url.startsWith("https://")) {
            _message.value = "The webhook must start with https://"
            return@launch
        }
        keyStore.put(SmartHomeTool.HOOK_ALIAS, url)
        _message.value = "Smart-home hub connected."
        audit.log("settings.smart_home", "webhook saved")
    }

    fun clearSmartHomeHook() = launch {
        keyStore.remove(SmartHomeTool.HOOK_ALIAS)
        _message.value = "Smart-home hub disconnected."
    }

    /** Erase conversations, memories, notes, reminders and the audit trail. */
    fun eraseAllData() = launch {
        conversations.deleteAll()
        memories.eraseAll()
        notes.eraseAll()
        reminders.eraseAll()
        notificationStore.clear()
        audit.eraseAll()
        _message.value = "All local data erased."
    }

    /** Toggling the lock on without a PIN falls back to the device credential. */
    fun setAppLockEnabled(enabled: Boolean) = launch {
        if (enabled && !appLock.hasPin() &&
            (appLock.capability() == AppLock.Capability.NONE)
        ) {
            _message.value = "Set a PIN or enrol a fingerprint first."
            return@launch
        }
        settings.setAppLockEnabled(enabled)
        audit.log("security.app_lock", if (enabled) "enabled" else "disabled")
    }

    fun setPin(pin: String) = launch {
        val ok = appLock.setPin(pin)
        _message.value = if (ok) "App lock PIN set." else "Use at least 4 digits."
        if (ok) settings.setAppLockEnabled(true)
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() } }
    }
}
