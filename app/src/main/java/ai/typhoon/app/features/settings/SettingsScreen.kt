package ai.typhoon.app.features.settings

import ai.typhoon.app.BuildConfig
import ai.typhoon.app.ai.Backend
import ai.typhoon.app.security.ConsentManager
import ai.typhoon.app.ui.components.GlassCard
import ai.typhoon.app.ui.components.GlassChip
import ai.typhoon.app.ui.components.GlassSettingRow
import ai.typhoon.app.ui.components.SectionHeader
import ai.typhoon.app.ui.components.TyphoonSwitch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Settings dashboard, grouped by the question the user is actually asking:
 * "what can it do?", "what does it know?", "what can it see?", "what's exposed?".
 */
@Composable
fun SettingsScreen(
    onAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snapshot = state.snapshot ?: return

    // Exact-alarm access can be changed in system Settings while we are paused.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshSystemGrants()
        onPauseOrDispose { }
    }

    var apiKeyDraft by remember { mutableStateOf("") }
    var showKeyField by remember { mutableStateOf(false) }
    var hookDraft by remember { mutableStateOf("") }
    var showHookField by remember { mutableStateOf(false) }
    var showNameField by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf(snapshot.userPreferredName) }
    var cityDraft by remember { mutableStateOf(snapshot.weatherCity) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        Text("Settings", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = "Version ${BuildConfig.VERSION_NAME} · everything stays on this device unless you say otherwise",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))

        // ------------------------------------------------------------ AI engine
        SectionHeader("AI engine")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Cloud model", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    label = "Gemini",
                    selected = snapshot.backend == Backend.GEMINI,
                    onClick = { viewModel.setBackend(Backend.GEMINI) },
                )
                GlassChip(
                    label = "Offline only",
                    selected = snapshot.backend == Backend.OFFLINE,
                    onClick = { viewModel.setBackend(Backend.OFFLINE) },
                )
            }
            Spacer(Modifier.height(14.dp))
            GlassSettingRow(
                title = "API key",
                subtitle = if (snapshot.hasApiKey) "Stored encrypted · ${viewModel.maskApiKey() ?: "••••"}"
                else "Not set — cloud AI is unavailable",
                icon = Icons.Default.Key,
                onClick = { showKeyField = !showKeyField },
            )
            if (showKeyField) {
                GlassInput(
                    value = apiKeyDraft,
                    onChange = { apiKeyDraft = it },
                    placeholder = "Paste your Gemini API key",
                    isSecret = true,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip(label = "Save key", selected = true, onClick = {
                        viewModel.saveApiKey(apiKeyDraft)
                        apiKeyDraft = ""
                        showKeyField = false
                    })
                    GlassChip(label = "Remove key", onClick = {
                        viewModel.saveApiKey("")
                        showKeyField = false
                    })
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Keys are encrypted with a hardware-backed key. They are never sent anywhere except the provider.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(6.dp))
            GlassSettingRow(
                title = "Offline only",
                subtitle = "Never contact a cloud service",
                icon = Icons.Default.Cloud,
                trailing = {
                    TyphoonSwitch(
                        checked = snapshot.offlineOnly,
                        onCheckedChange = { viewModel.setOfflineOnly(it) },
                    )
                },
            )
            GlassSettingRow(
                title = "Speak replies aloud",
                subtitle = "Use text-to-speech for answers",
                icon = Icons.Default.Mic,
                trailing = {
                    TyphoonSwitch(checked = snapshot.speakReplies, onCheckedChange = { viewModel.setSpeakReplies(it) })
                },
            )
            GlassSettingRow(
                title = "Address me as",
                subtitle = snapshot.userPreferredName.ifBlank { "Not set" },
                trailing = {
                    GlassChip(
                        label = if (showNameField) "Close" else "Edit",
                        onClick = {
                            nameDraft = snapshot.userPreferredName
                            showNameField = !showNameField
                        },
                    )
                },
            )
            if (showNameField) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassInput(
                        value = nameDraft,
                        onChange = { nameDraft = it },
                        placeholder = "e.g. Achieng",
                        modifier = Modifier.weight(1f),
                    )
                    GlassChip(label = "Save", selected = true, onClick = {
                        viewModel.setPreferredName(nameDraft.trim())
                        showNameField = false
                    })
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // -------------------------------------------------------------- Permissions
        SectionHeader("What Typhoon may do")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            ConsentRow(
                capability = ConsentManager.Capability.CLOUD_AI,
                grants = state.grants,
                icon = Icons.Default.Cloud,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.CLOUD_AI) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.MEMORY,
                grants = state.grants,
                icon = Icons.Default.Memory,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.MEMORY) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.PHONE_CALLS,
                grants = state.grants,
                icon = Icons.Default.Call,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.PHONE_CALLS) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.SMS,
                grants = state.grants,
                icon = Icons.Default.Sms,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.SMS) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.CONTACTS,
                grants = state.grants,
                icon = Icons.Default.Contacts,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.CONTACTS) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.CALENDAR,
                grants = state.grants,
                icon = Icons.Default.CalendarMonth,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.CALENDAR) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.NOTIFICATION_READ,
                grants = state.grants,
                icon = Icons.Default.Notifications,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.NOTIFICATION_READ) },
            )
            ConsentRow(
                capability = ConsentManager.Capability.ALWAYS_LISTEN,
                grants = state.grants,
                icon = Icons.Default.Mic,
                onToggle = { granted -> toggle(viewModel, granted, ConsentManager.Capability.ALWAYS_LISTEN) },
            )
        }

        if (!state.exactAlarmsAllowed) {
            Spacer(Modifier.height(8.dp))
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Reminders may arrive late", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Android is blocking exact alarms, so reminders can be a minute or two late. " +
                        "Allow “Alarms & reminders” to make them punctual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                GlassChip(label = "Open settings", onClick = viewModel::openExactAlarmSettings)
            }
        }

        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------- Appearance
        SectionHeader("Appearance")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Theme", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("dark" to "Dark", "light" to "Light", "system" to "Auto").forEach { (value, label) ->
                    GlassChip(
                        label = label,
                        selected = snapshot.themeMode == value,
                        onClick = { viewModel.setTheme(value) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            GlassSettingRow(
                title = "Match my wallpaper",
                subtitle = "Use Material You colours on Android 12+",
                icon = Icons.Default.Palette,
                trailing = {
                    TyphoonSwitch(checked = snapshot.dynamicColor, onCheckedChange = { viewModel.setDynamicColor(it) })
                },
            )
        }

        Spacer(Modifier.height(16.dp))

        // ----------------------------------------------------------------- Safety
        SectionHeader("Safety")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            GlassSettingRow(
                title = "App lock",
                subtitle = when (state.lockCapability) {
                    ai.typhoon.app.security.AppLock.Capability.BIOMETRIC_STRONG -> "Biometric available"
                    ai.typhoon.app.security.AppLock.Capability.BIOMETRIC_WEAK -> "Device biometric available"
                    ai.typhoon.app.security.AppLock.Capability.DEVICE_CREDENTIAL -> "Device credential available"
                    else -> "No biometric hardware — use a PIN"
                },
                icon = Icons.Default.Lock,
                trailing = {
                    TyphoonSwitch(checked = snapshot.appLockEnabled, onCheckedChange = { enabled ->
                        viewModel.setAppLockEnabled(enabled)
                    })
                },
            )
            GlassSettingRow(
                title = "Erase conversations & history",
                subtitle = "Removes every chat and the audit log",
                icon = Icons.Default.DeleteForever,
                iconTint = MaterialTheme.colorScheme.error,
                onClick = { viewModel.eraseAllData() },
            )
        }

        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------ Smart home
        SectionHeader("Smart home")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            GlassSettingRow(
                title = "Hub webhook",
                subtitle = if (state.smartHomeConfigured) "Connected" else "Not configured",
                icon = Icons.Default.Home,
                onClick = { showHookField = !showHookField },
            )
            if (showHookField) {
                GlassInput(
                    value = hookDraft,
                    onChange = { hookDraft = it },
                    placeholder = "https://your-hub/webhook",
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip(label = "Connect", selected = true, onClick = {
                        viewModel.saveSmartHomeHook(hookDraft)
                        hookDraft = ""
                        showHookField = false
                    })
                    GlassChip(label = "Disconnect", onClick = {
                        viewModel.clearSmartHomeHook()
                        showHookField = false
                    })
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- Defaults
        SectionHeader("Defaults")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            GlassSettingRow(
                title = "Weather city",
                subtitle = snapshot.weatherCity.ifBlank { "Ask each time" },
                icon = Icons.Default.Language,
            )
            GlassInput(value = cityDraft, onChange = { cityDraft = it }, placeholder = "e.g. Kisumu")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(label = "Save city", onClick = { viewModel.setWeatherCity(cityDraft) })
            }
        }

        Spacer(Modifier.height(16.dp))

        // ----------------------------------------------------------------- Audit
        SectionHeader("Recent sensitive actions")
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            if (state.auditEntries.isEmpty()) {
                Text(
                    "No sensitive actions recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.auditEntries.take(8).forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.action,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = ai.typhoon.app.core.util.TimeParsing.humanReadable(entry.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = entry.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassChip(label = "About Typhoon", onClick = onAbout)
        Spacer(Modifier.height(90.dp))
    }
}

@Composable
private fun ConsentRow(
    capability: ConsentManager.Capability,
    grants: Set<String>,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onToggle: (Boolean) -> Unit,
) {
    val granted = grants.contains(capability.key)
    GlassSettingRow(
        title = capability.title,
        subtitle = capability.explanation,
        icon = icon,
        iconTint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        trailing = { TyphoonSwitch(checked = granted, onCheckedChange = onToggle) },
    )
}

@Composable
private fun GlassInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    isSecret: Boolean = false,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { inner ->
            androidx.compose.foundation.layout.Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
                inner()
            }
        },
    )
}

private fun toggle(viewModel: SettingsViewModel, granted: Boolean, capability: ConsentManager.Capability) {
    if (granted) viewModel.grant(capability) else viewModel.revoke(capability)
}
