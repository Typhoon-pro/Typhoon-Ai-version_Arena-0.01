package ai.typhoon.app.features.vision

import ai.typhoon.app.ai.GeminiClient
import ai.typhoon.app.ai.ModelResponse
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.security.ConsentManager
import ai.typhoon.app.vision.DocumentReader
import ai.typhoon.app.vision.VisionEngine
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Coordinates QR scanning, OCR and document extraction into one result card. */
@HiltViewModel
class VisionViewModel @Inject constructor(
    private val vision: VisionEngine,
    private val documents: DocumentReader,
    private val gemini: GeminiClient,
    private val settings: SettingsStore,
    private val consent: ConsentManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    sealed interface Output {
        data class Code(val text: String, val format: String, val isUrl: Boolean) : Output
        data class Text(val text: String) : Output
        data class Document(val fileName: String, val text: String, val pages: Int, val truncated: Boolean) : Output
        data class Description(val text: String) : Output
        data class Error(val message: String) : Output
    }

    data class UiState(
        val busy: Boolean = false,
        val output: Output? = null,
        val imageUri: Uri? = null,
        val mode: Mode = Mode.Code,
    )

    enum class Mode { Code, Text, Document, Describe }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun setMode(mode: Mode) {
        _state.value = _state.value.copy(mode = mode, output = null)
    }

    fun clear() {
        _state.value = UiState(mode = _state.value.mode)
    }

    fun scanCode(uri: Uri) {
        _state.value = _state.value.copy(busy = true, imageUri = uri, mode = Mode.Code)
        viewModelScope.launch {
            when (val result = vision.scanCode(uri)) {
                is VisionEngine.ScanResult.Qr -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Code(result.text, result.format, result.isUrl),
                )
                is VisionEngine.ScanResult.Failure -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Error(result.message),
                )
                else -> _state.value = _state.value.copy(busy = false, output = Output.Error("Nothing found."))
            }
        }
    }

    fun readText(uri: Uri) {
        _state.value = _state.value.copy(busy = true, imageUri = uri, mode = Mode.Text)
        viewModelScope.launch {
            when (val result = vision.readText(uri)) {
                is VisionEngine.ScanResult.Text -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Text(result.fullText),
                )
                is VisionEngine.ScanResult.Failure -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Error(result.message),
                )
                else -> _state.value = _state.value.copy(busy = false, output = Output.Error("No text found."))
            }
        }
    }

    /**
     * "What is this?" — the only vision path that leaves the device, so it is
     * doubly gated: cloud AI consent *and* an explicit user tap. The image is
     * downscaled, sent inline, and never persisted.
     */
    fun describe(uri: Uri, question: String = "Describe this image in two sentences.") {
        _state.value = _state.value.copy(busy = true, imageUri = uri, mode = Mode.Describe)
        viewModelScope.launch {
            val snapshot = settings.current()
            if (snapshot.offlineOnly || !consent.isGranted(ConsentManager.Capability.CLOUD_AI)) {
                _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Error("Image understanding needs cloud AI, which is switched off. Enable it in Settings."),
                )
                return@launch
            }
            val base64 = encodeDownscaled(uri)
            if (base64 == null) {
                _state.value = _state.value.copy(busy = false, output = Output.Error("I couldn't read that image."))
                return@launch
            }
            when (val response = gemini.describeImage(base64, question)) {
                is ModelResponse.Text -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Description(response.content),
                )
                is ModelResponse.Failure -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Error(response.message),
                )
                else -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Error("The model didn't return a description."),
                )
            }
        }
    }

    /** Re-encode at <=1024 px so the upload stays a few hundred KB. */
    private suspend fun encodeDownscaled(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@runCatching null
            val out = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    fun readDocument(uri: Uri) {
        _state.value = _state.value.copy(busy = true, imageUri = null, mode = Mode.Document)
        viewModelScope.launch {
            when (val result = documents.read(uri)) {
                is DocumentReader.Result.Success -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Document(
                        fileName = result.extracted.fileName,
                        text = result.extracted.text,
                        pages = result.extracted.pageCount,
                        truncated = result.extracted.truncated,
                    ),
                )
                is DocumentReader.Result.Failure -> _state.value = _state.value.copy(
                    busy = false,
                    output = Output.Error(result.message),
                )
            }
        }
    }
}
