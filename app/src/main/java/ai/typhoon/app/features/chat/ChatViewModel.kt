package ai.typhoon.app.features.chat

import ai.typhoon.app.ai.AiEngine
import ai.typhoon.app.core.model.ChatMessage
import ai.typhoon.app.core.model.Role
import ai.typhoon.app.data.ConversationRepository
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.voice.SpeechOutput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Owns one conversation: sends turns to [AiEngine], persists both sides, and
 * exposes a small UI state surface.
 *
 * There is deliberately no business logic here beyond orchestration — skills,
 * memory, consent and tools live in their own layers, and the ViewModel must
 * stay replaceable (that is what makes the Compose screens testable).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val repository: ConversationRepository,
    private val engine: AiEngine,
    private val settings: SettingsStore,
    private val speech: SpeechOutput,
) : ViewModel() {

    data class UiState(
        val conversationId: Long = 0L,
        val title: String = "New conversation",
        val messages: List<ChatMessage> = emptyList(),
        val isSending: Boolean = false,
        val activeTool: String? = null,
        val error: String? = null,
        val speakReplies: Boolean = true,
        val handledLocally: Boolean = false,
    )

    private data class TurnState(
        val sending: Boolean = false,
        val tool: String? = null,
        val error: String? = null,
        val local: Boolean = true,
    )

    private val conversationId = MutableStateFlow(0L)
    private val turn = MutableStateFlow(TurnState())

    private var turnJob: Job? = null

    /**
     * The screen state. Rebuilt from four independent sources so each concern
     * (transcript, spinner, error, settings) can update without resetting the
     * others.
     */
    val uiState: StateFlow<UiState> = conversationId
        .flatMapLatest { id ->
            if (id == 0L) flowOf(emptyList<ChatMessage>()) else repository.observeMessages(id)
        }
        .combine(conversationId) { messages, id -> messages to id }
        .combine(repository.observeConversations()) { pair, conversations ->
            ConversationSlice(
                messages = pair.first,
                id = pair.second,
                title = conversations.firstOrNull { it.id == pair.second }?.title,
            )
        }
        .combine(turn) { slice, turnState ->
            Snapshot(slice.messages, slice.id, slice.title, turnState)
        }
        .combine(settings.snapshot) { snapshot, settingsSnapshot ->
            UiState(
                conversationId = snapshot.conversationId,
                title = snapshot.title ?: "New conversation",
                messages = snapshot.messages.filter { it.role == Role.USER || it.role == Role.ASSISTANT },
                isSending = snapshot.turn.sending,
                activeTool = snapshot.turn.tool,
                error = snapshot.turn.error,
                speakReplies = settingsSnapshot.speakReplies,
                handledLocally = snapshot.turn.local,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UiState(),
        )

    init {
        viewModelScope.launch {
            conversationId.value = repository.currentOrCreate().id
        }
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || turn.value.sending) return
        val id = conversationId.value
        if (id == 0L) return

        turnJob = viewModelScope.launch {
            turn.value = turn.value.copy(sending = true, error = null, tool = null)

            repository.addMessage(ChatMessage(conversationId = id, role = Role.USER, content = trimmed))
            repository.ensureTitle(id, trimmed)

            try {
                val reply = engine.respond(trimmed, id) { toolName ->
                    turn.value = turn.value.copy(tool = toolName)
                }
                repository.addMessage(
                    ChatMessage(
                        conversationId = id,
                        role = Role.ASSISTANT,
                        content = reply.text,
                        toolName = reply.toolUsed,
                        isError = reply.isError,
                    ),
                )
                turn.value = turn.value.copy(local = reply.handledLocally, tool = null, sending = false)
                if (reply.speech.isNotBlank() && settings.current().speakReplies) {
                    speech.speak(reply.speech)
                }
            } catch (error: Exception) {
                val message = error.message ?: "Something went wrong."
                turn.value = turn.value.copy(sending = false, tool = null, error = message)
                repository.addMessage(
                    ChatMessage(
                        conversationId = id,
                        role = Role.ASSISTANT,
                        content = "Sorry — something went wrong on my side. Could you try again?",
                        isError = true,
                    ),
                )
            }
        }
    }

    fun newConversation() {
        viewModelScope.launch {
            speech.stop()
            conversationId.value = repository.create().id
            turn.value = TurnState()
        }
    }

    fun clearError() {
        turn.value = turn.value.copy(error = null)
    }

    fun stopSpeaking() = speech.stop()

    /** Entry point for the voice screen so spoken turns share this transcript. */
    fun submitVoiceTranscript(text: String) = send(text)

    override fun onCleared() {
        turnJob?.cancel()
        super.onCleared()
    }

    private data class ConversationSlice(
        val messages: List<ChatMessage>,
        val id: Long,
        val title: String?,
    )

    private data class Snapshot(
        val messages: List<ChatMessage>,
        val conversationId: Long,
        val title: String?,
        val turn: TurnState,
    )
}
