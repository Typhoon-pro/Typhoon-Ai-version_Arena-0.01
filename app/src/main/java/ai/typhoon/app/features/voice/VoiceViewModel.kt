package ai.typhoon.app.features.voice

import ai.typhoon.app.ai.AiEngine
import ai.typhoon.app.core.model.ChatMessage
import ai.typhoon.app.core.model.Role
import ai.typhoon.app.data.ConversationRepository
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.voice.SpeechOutput
import ai.typhoon.app.voice.SpeechRecognizerManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the hands-free loop: listen → transcribe → think → speak → listen again.
 *
 * The last assistant reply is kept in state so the screen can show the exchange
 * while the orb animates; full history lives in the chat transcript.
 */
@HiltViewModel
class VoiceViewModel @Inject constructor(
    private val recognizer: SpeechRecognizerManager,
    private val speech: SpeechOutput,
    private val engine: AiEngine,
    private val repository: ConversationRepository,
    private val settings: SettingsStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    enum class Phase { Idle, Listening, Thinking, Speaking, Error }

    data class UiState(
        val phase: Phase = Phase.Idle,
        val partialTranscript: String = "",
        val lastUserText: String = "",
        val lastReply: String = "",
        val micLevel: Float = 0f,
        val speechLevel: Float = 0f,
        val error: String? = null,
        val autoListen: Boolean = true,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var conversationId = 0L

    init {
        viewModelScope.launch {
            conversationId = repository.currentOrCreate().id
            val snapshot = settings.current()
            speech.initialize(snapshot.speechRate)
        }
        observeRecognizer()
        observeSpeech()
    }

    private fun observeRecognizer() {
        viewModelScope.launch {
            recognizer.eventFlow.collect { event ->
                when (event) {
                    is SpeechRecognizerManager.Event.ReadyForSpeech ->
                        _state.value = _state.value.copy(phase = Phase.Listening, error = null)

                    is SpeechRecognizerManager.Event.Rms ->
                        _state.value = _state.value.copy(micLevel = event.level)

                    is SpeechRecognizerManager.Event.Partial ->
                        _state.value = _state.value.copy(partialTranscript = event.text)

                    is SpeechRecognizerManager.Event.EndOfSpeech ->
                        _state.value = _state.value.copy(phase = Phase.Thinking, micLevel = 0f)

                    is SpeechRecognizerManager.Event.Final -> handleTranscript(event.text)

                    is SpeechRecognizerManager.Event.Error -> {
                        // A silent non-match simply returns to idle.
                        val benign = event.message.contains("didn't", ignoreCase = true)
                        _state.value = _state.value.copy(
                            phase = if (benign) Phase.Idle else Phase.Error,
                            error = if (benign) null else event.message,
                            micLevel = 0f,
                        )
                    }
                }
            }
        }
    }

    private fun observeSpeech() {
        viewModelScope.launch {
            speech.state.collect { speechState ->
                if (speechState is SpeechOutput.State.Speaking) {
                    _state.value = _state.value.copy(phase = Phase.Speaking)
                } else if (_state.value.phase == Phase.Speaking) {
                    _state.value = _state.value.copy(phase = Phase.Idle)
                    if (_state.value.autoListen) startListening(delayMs = 450)
                }
            }
        }
    }

    fun startListening(delayMs: Long = 0) {
        if (!recognizer.isAvailable()) {
            _state.value = _state.value.copy(
                phase = Phase.Error,
                error = "Speech recognition isn't available on this device. You can type instead.",
            )
            return
        }
        viewModelScope.launch {
            if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
            speech.stop()
            _state.value = _state.value.copy(
                phase = Phase.Listening,
                partialTranscript = "",
                error = null,
            )
            val locale = settings.current().language.let {
                runCatching { Locale.forLanguageTag(it) }.getOrDefault(Locale.getDefault())
            }
            recognizer.start(locale = if (locale.language.isBlank()) Locale.getDefault() else locale)
        }
    }

    fun stopListening() {
        recognizer.stop()
        _state.value = _state.value.copy(phase = Phase.Thinking)
    }

    fun cancelEverything() {
        recognizer.cancel()
        speech.stop()
        _state.value = _state.value.copy(phase = Phase.Idle, micLevel = 0f, speechLevel = 0f)
    }

    private fun handleTranscript(text: String) {
        if (text.isBlank()) {
            _state.value = _state.value.copy(phase = Phase.Idle)
            return
        }
        _state.value = _state.value.copy(
            phase = Phase.Thinking,
            lastUserText = text,
            partialTranscript = text,
        )

        viewModelScope.launch {
            val id = if (conversationId == 0L) repository.currentOrCreate().id.also { conversationId = it } else conversationId
            repository.addMessage(ChatMessage(conversationId = id, role = Role.USER, content = text))
            repository.ensureTitle(id, text)

            val result = runCatching { engine.respond(text, id) }
                .getOrElse {
                    AiEngine.Reply(
                        text = "I hit a snag there. Could you say that again?",
                        speech = "I hit a snag there. Could you say that again?",
                        handledLocally = true,
                        isError = true,
                    )
                }

            repository.addMessage(
                ChatMessage(
                    conversationId = id,
                    role = Role.ASSISTANT,
                    content = result.text,
                    toolName = result.toolUsed,
                    isError = result.isError,
                ),
            )

            _state.value = _state.value.copy(
                lastReply = result.text,
                phase = Phase.Speaking,
                speechLevel = 0.55f,
            )
            if (settings.current().speakReplies) {
                speech.speak(result.speech)
            } else {
                _state.value = _state.value.copy(phase = Phase.Idle)
                if (_state.value.autoListen) startListening(delayMs = 700)
            }
        }
    }

    fun toggleAutoListen() {
        _state.value = _state.value.copy(autoListen = !_state.value.autoListen)
    }

    fun setSpeechRate(rate: Float) {
        speech.applyRate(rate)
    }
}
