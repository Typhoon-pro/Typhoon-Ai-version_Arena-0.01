package ai.typhoon.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Wraps Android's [SpeechRecognizer] in a coroutine-friendly state machine.
 *
 * Why the platform recogniser: it is free, offline-capable on many devices,
 * battery-friendly, and requires no model download of our own. Cloud STT could
 * be added behind the same interface for devices without an on-device engine.
 *
 * Behaviour worth knowing:
 *  - callbacks arrive on the main thread, so state is only mutated there,
 *  - `ERROR_NO_MATCH` / `ERROR_SPEECH_TIMEOUT` are normal silences, not failures,
 *  - a partial-result flow lets the UI animate the waveform against live text.
 */
@Singleton
class SpeechRecognizerManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    sealed interface Event {
        data object ReadyForSpeech : Event
        data class Partial(val text: String) : Event
        data class Final(val text: String) : Event
        data class Rms(val level: Float) : Event
        data class Error(val code: Int, val message: String) : Event
        data object EndOfSpeech : Event
    }

    sealed interface State {
        data object Idle : State
        data object Listening : State
        data object Processing : State
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial.asStateFlow()

    private val events = Channel<Event>(Channel.BUFFERED)
    val eventFlow: Flow<Event> = events.receiveAsFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(locale: Locale = Locale.getDefault(), preferOffline: Boolean = false) {
        if (_state.value == State.Listening) return
        if (!isAvailable()) {
            events.trySend(Event.Error(SpeechRecognizer.ERROR_CLIENT, "Speech recognition isn't available on this device."))
            return
        }

        mainHandler.post {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(listener)
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                if (preferOffline && android.os.Build.VERSION.SDK_INT >= 23) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            _partial.value = ""
            _state.value = State.Listening
            runCatching { recognizer?.startListening(intent) }
                .onFailure { error ->
                    _state.value = State.Idle
                    events.trySend(Event.Error(SpeechRecognizer.ERROR_CLIENT, error.message ?: "Could not start"))
                }
        }
    }

    fun stop() {
        mainHandler.post { runCatching { recognizer?.stopListening() } }
    }

    fun cancel() {
        mainHandler.post {
            runCatching { recognizer?.cancel() }
            _state.value = State.Idle
            _partial.value = ""
        }
    }

    fun release() {
        mainHandler.post {
            runCatching { recognizer?.destroy() }
            recognizer = null
            _state.value = State.Idle
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.value = State.Listening
            events.trySend(Event.ReadyForSpeech)
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Map roughly -2..10 dB to 0..1 for the waveform animation.
            val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            events.trySend(Event.Rms(level))
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.value = State.Processing
            events.trySend(Event.EndOfSpeech)
        }

        override fun onError(error: Int) {
            _state.value = State.Idle
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs a connection right now."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The recogniser is busy — try again in a moment."
                SpeechRecognizer.ERROR_AUDIO -> "There was a problem with the microphone."
                else -> "Speech recognition stopped."
            }
            events.trySend(Event.Error(error, message))
        }

        override fun onResults(results: Bundle?) {
            _state.value = State.Idle
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isBlank()) {
                events.trySend(Event.Error(SpeechRecognizer.ERROR_NO_MATCH, "I didn't catch that."))
            } else {
                _partial.value = text
                events.trySend(Event.Final(text))
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    _partial.value = it
                    events.trySend(Event.Partial(it))
                }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
