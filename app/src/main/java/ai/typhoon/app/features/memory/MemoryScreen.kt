package ai.typhoon.app.features.memory

import ai.typhoon.app.core.model.MemoryFact
import ai.typhoon.app.data.MemoryRepository
import ai.typhoon.app.data.NotesRepository
import ai.typhoon.app.security.ConsentManager
import ai.typhoon.app.ui.components.GlassCard
import ai.typhoon.app.ui.components.GlassChip
import ai.typhoon.app.ui.components.GlassSettingRow
import ai.typhoon.app.ui.components.SectionHeader
import ai.typhoon.app.ui.components.TyphoonSwitch
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * "Memory" dashboard: every fact Typhoon knows, why it knows it, and a one-tap
 * way to forget it. Transparency here is the product feature — an assistant you
 * cannot audit is an assistant you cannot trust.
 */
@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository,
    private val notesRepository: NotesRepository,
    private val consent: ConsentManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class UiState(
        val memories: List<MemoryFact> = emptyList(),
        val notes: List<ai.typhoon.app.core.model.Note> = emptyList(),
        val memoryEnabled: Boolean = true,
        val notificationAccess: Boolean = false,
    )

    val uiState: StateFlow<UiState> = combine(
        memoryRepository.observeAll(),
        notesRepository.observeAll(),
        consent.granted,
    ) { memories, notes, grants ->
        UiState(
            memories = memories,
            notes = notes,
            memoryEnabled = grants.contains(ConsentManager.Capability.MEMORY.key),
            notificationAccess = ai.typhoon.app.security.Permissions.isNotificationAccessEnabled(context),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) consent.grant(ConsentManager.Capability.MEMORY)
            else consent.revoke(ConsentManager.Capability.MEMORY)
        }
    }

    fun forget(id: Long) {
        viewModelScope.launch { memoryRepository.forget(id) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { notesRepository.delete(id) }
    }

    fun eraseEverything() {
        viewModelScope.launch {
            memoryRepository.eraseAll()
            notesRepository.eraseAll()
        }
    }
}

@Composable
fun MemoryScreen(viewModel: MemoryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmErase by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        Text("Memory", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = "Everything here was saved with your permission, and you can erase any of it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))

        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            GlassSettingRow(
                title = "Long-term memory",
                subtitle = if (state.memoryEnabled) "On — Typhoon remembers preferences you state"
                else "Off — nothing is stored",
                icon = Icons.Default.Psychology,
                iconTint = MaterialTheme.colorScheme.primary,
                trailing = {
                    TyphoonSwitch(checked = state.memoryEnabled, onCheckedChange = viewModel::setMemoryEnabled)
                },
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Saved facts (${state.memories.size})")

        if (state.memories.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Nothing saved yet. Try saying “remember that I prefer metric units”.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.memories.forEach { fact ->
                    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), cornerRadius = 18.dp) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = fact.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiniTag(fact.category.name.lowercase())
                                    MiniTag(if (fact.source == "user") "you asked" else "inferred")
                                    if (fact.lastUsedAt > 0) MiniTag("used in replies")
                                }
                            }
                            GlassChip(label = "Forget", onClick = { viewModel.forget(fact.id) })
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionHeader("Notes (${state.notes.size})")
        if (state.notes.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No notes yet. Say “take a note: buy milk”.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.notes.take(20).forEach { note ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        cornerRadius = 18.dp,
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.Icon(
                                        Icons.Default.StickyNote2,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.height(16.dp),
                                    )
                                    Spacer(Modifier.padding(3.dp))
                                    Text(
                                        note.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (note.body.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = note.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            GlassChip(label = "Delete", onClick = { viewModel.deleteNote(note.id) })
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        ) {
            GlassSettingRow(
                title = "Notification access",
                subtitle = if (state.notificationAccess) "Enabled" else "Off — needed to summarise notifications",
                icon = Icons.Default.StickyNote2,
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            )
            GlassSettingRow(
                title = "Erase all memory and notes",
                subtitle = "Permanent, on this device only",
                icon = Icons.Default.DeleteOutline,
                iconTint = MaterialTheme.colorScheme.error,
                onClick = { confirmErase = true },
            )
        }

        Spacer(Modifier.height(80.dp))
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text("Erase everything?") },
            text = {
                Text("This deletes all saved facts and notes on this device. Conversations stay in Chat until you clear them.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.eraseEverything()
                    confirmErase = false
                }) { Text("Erase", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmErase = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun MiniTag(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        modifier = Modifier
            .padding(end = 4.dp)
            .then(
                Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                        androidx.compose.foundation.shape.RoundedCornerShape(50),
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ),
    )
}
