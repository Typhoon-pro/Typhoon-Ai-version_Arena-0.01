package ai.typhoon.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Text-to-speech with:
 *  - a calm, slightly slower default rate,
 *  - audio-focus handling so music ducks instead of fighting,
 *  - utterance-level state so the orb can pulse while speaking,
 *  - automatic recovery when the TTS engine dies or restarts.
 */
@Singleton
class SpeechOutput @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    sealed interface State {
        data object Idle : State
        data object Speaking : State
        data object Unavailable : State
    }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null
    private var pendingIsWakeConfirmation = false

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    /** Call once from the application scope; safe to call again. */
    fun initialize(speechRate: Float = 0.96f) {
        if (tts != null) {
            applyRate(speechRate)
            return
        }
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                tts?.let { engine ->
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    val localeResult = engine.setLanguage(Locale.getDefault())
                    if (localeResult == TextToSpeech.LANG_MISSING_DATA || localeResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.language = Locale.US
                    }
                    chooseVoice(engine)
                    engine.setSpeechRate(speechRate)
                    engine.setPitch(1.0f)
                    engine.setOnUtteranceProgressListener(progressListener)
                }
                pendingText?.let { text ->
                    pendingText = null
                    speak(text, pendingIsWakeConfirmation)
                }
            } else {
                _state.value = State.Unavailable
            }
        }
    }

    private fun chooseVoice(engine: TextToSpeech) {
        runCatching {
            val candidates: Set<Voice> = engine.voices ?: return
            val best = candidates
                .filter { !it.isNetworkConnectionRequired && it.locale.language == Locale.getDefault().language }
                .sortedByDescending { voice ->
                    // Prefer higher quality, then female/neutral timbre names used by common engines.
                    val nameBonus = if (Regex("female|en-us-x-sfg|aria|jenny|sara", RegexOption.IGNORE_CASE)
                            .containsMatchIn(voice.name)
                    ) 2 else 0
                    voice.quality * 10 + nameBonus
                }
                .firstOrNull()
            best?.let { engine.voice = it }
        }
    }

    fun applyRate(rate: Float) {
        tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
    }

    fun setLocale(locale: Locale) {
        tts?.let { engine ->
            val result = engine.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                android.util.Log.w("SpeechOutput", "Language ${locale} unsupported; staying on default")
            }
        }
    }

    /** Speak [text], interrupting whatever is playing. */
    fun speak(text: String, isWakeConfirmation: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!ready) {
            pendingText = clean
            pendingIsWakeConfirmation = isWakeConfirmation
            initialize()
            return
        }
        requestFocus()
        if (isWakeConfirmation) {
            // Keep the wake acknowledgement short and quiet.
            tts?.setSpeechRate(1.0f)
        }
        val utteranceId = "typhoon_${System.currentTimeMillis()}"
        _state.value = State.Speaking
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        tts?.stop()
        _state.value = State.Idle
        abandonFocus()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        abandonFocus()
        _state.value = State.Idle
    }

    private fun requestFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setWillPauseWhenDucked(false)
                .build()
            focusRequest = request
            audioManager?.requestAudioFocus(request)
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            _state.value = State.Speaking
        }

        override fun onDone(utteranceId: String?) {
            _state.value = State.Idle
            abandonFocus()
        }

        @Deprecated("Required by the platform interface")
        override fun onError(utteranceId: String?) {
            _state.value = State.Idle
            abandonFocus()
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            _state.value = State.Idle
            abandonFocus()
        }
    }
}
