package ai.typhoon.app.ai

import ai.typhoon.app.BuildConfig
import ai.typhoon.app.core.model.Role
import ai.typhoon.app.core.util.NetworkMonitor
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Google Gemini backend (generateContent REST API v1beta).
 *
 * Why hand-rolled instead of the SDK: the app needs to swap providers and run
 * offline, so the surface is kept to one small, auditable file. Tool calls are
 * mapped to `functionDeclarations`; responses are parsed defensively because
 * model output shape can drift between model versions.
 */
@Singleton
class GeminiClient @Inject constructor(
    private val network: NetworkMonitor,
    private val settings: ai.typhoon.app.data.SettingsStore,
) : AiBackendClient {

    override val backend: Backend = Backend.GEMINI

    private val json = Json { ignoreUnknownKeys = true; isLenient = false; explicitNulls = false }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun complete(
        systemPrompt: String,
        history: List<ModelTurn>,
        tools: List<ToolSpec>,
        temperature: Float,
    ): ModelResponse = withContext(Dispatchers.IO) {
        val apiKey = settings.geminiKey() ?: BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() }
        if (apiKey.isNullOrBlank()) {
            return@withContext ModelResponse.Failure(
                "No API key configured. Add one in Settings → AI engine.",
                retryable = false,
            )
        }
        if (!network.isOnline()) {
            return@withContext ModelResponse.Failure("No internet connection.", retryable = true)
        }

        val payload = buildRequest(systemPrompt, history, tools, temperature)
        val request = Request.Builder()
            .url("$BASE_URL$MODEL:generateContent")
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(mediaType))
            .build()

        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val message = when (response.code) {
                        400 -> "The AI service rejected the request. Check the API key and try again."
                        401, 403 -> "The API key was refused. Update it in Settings."
                        429 -> "Rate limit reached. Give it a moment and try again."
                        in 500..599 -> "The AI service is busy right now."
                        else -> "AI request failed (${response.code})."
                    }
                    return@use ModelResponse.Failure(message, retryable = response.code == 429 || response.code >= 500)
                }
                parseResponse(body)
            }
        } catch (e: IOException) {
            ModelResponse.Failure("Network error: ${e.message ?: "timed out"}.", retryable = true)
        } catch (e: Exception) {
            ModelResponse.Failure("Unexpected AI error: ${e.message ?: e::class.simpleName}.", retryable = false)
        }
    }

    /**
     * Multimodal request: describe or answer a question about an image.
     *
     * The image is base64-encoded inline and sent only as part of this single
     * request — it is never stored, logged, or kept in conversation history.
     * Callers must check cloud consent before invoking this.
     */
    suspend fun describeImage(
        base64Jpeg: String,
        prompt: String,
        mimeType: String = "image/jpeg",
    ): ModelResponse = withContext(Dispatchers.IO) {
        val apiKey = settings.geminiKey() ?: BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() }
            ?: return@withContext ModelResponse.Failure(
                "No API key configured. Add one in Settings → AI engine.",
                retryable = false,
            )
        if (!network.isOnline()) {
            return@withContext ModelResponse.Failure("No internet connection.", retryable = true)
        }

        val payload = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        add(buildJsonObject { put("text", prompt) })
                        add(buildJsonObject {
                            putJsonObject("inlineData") {
                                put("mimeType", mimeType)
                                put("data", base64Jpeg)
                            }
                        })
                    }
                })
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.4f)
                put("maxOutputTokens", 1024)
            }
            putJsonArray("safetySettings") {
                listOf(
                    "HARM_CATEGORY_HARASSMENT",
                    "HARM_CATEGORY_HATE_SPEECH",
                    "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                    "HARM_CATEGORY_DANGEROUS_CONTENT",
                ).forEach { category ->
                    add(buildJsonObject {
                        put("category", category)
                        put("threshold", "BLOCK_MEDIUM_AND_ABOVE")
                    })
                }
            }
        }

        val request = Request.Builder()
            .url("$BASE_URL$MODEL:generateContent")
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(mediaType))
            .build()

        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use ModelResponse.Failure(
                        "Image analysis failed (${response.code}).",
                        retryable = response.code == 429 || response.code >= 500,
                    )
                }
                parseResponse(body)
            }
        } catch (e: IOException) {
            ModelResponse.Failure("Network error while analysing the image.", retryable = true)
        }
    }

    private fun buildRequest(
        systemPrompt: String,
        history: List<ModelTurn>,
        tools: List<ToolSpec>,
        temperature: Float,
    ): JsonObject = buildJsonObject {
        putJsonArray("contents") {
            history.forEach { turn -> add(turn.toContent()) }
        }
        putJsonObject("systemInstruction") {
            putJsonArray("parts") { add(buildJsonObject { put("text", systemPrompt) }) }
        }
        putJsonObject("generationConfig") {
            put("temperature", temperature)
            put("topP", 0.95)
            put("maxOutputTokens", 2048)
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                add(buildJsonObject {
                    putJsonArray("functionDeclarations") {
                        tools.forEach { spec ->
                            add(buildJsonObject {
                                put("name", spec.name)
                                put("description", spec.description)
                                put("parameters", spec.parameters)
                            })
                        }
                    }
                })
            }
            putJsonObject("toolConfig") {
                putJsonObject("functionCallingConfig") { put("mode", "AUTO") }
            }
        }
        // Typhoon's own safety posture: block the most harmful categories by default.
        putJsonArray("safetySettings") {
            listOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT",
            ).forEach { category ->
                add(buildJsonObject {
                    put("category", category)
                    put("threshold", "BLOCK_MEDIUM_AND_ABOVE")
                })
            }
        }
    }

    private fun ModelTurn.toContent(): JsonObject = buildJsonObject {
        when (role) {
            Role.USER -> {
                put("role", "user")
                putJsonArray("parts") { add(buildJsonObject { put("text", text) }) }
            }
            Role.ASSISTANT -> {
                put("role", "model")
                putJsonArray("parts") { add(buildJsonObject { put("text", text) }) }
            }
            Role.TOOL -> {
                // Gemini expects the response *object* itself, e.g.
                // {"result": {...}, "error": "..."}. `name` must match the
                // functionDeclarations entry exactly.
                put("role", "user")
                putJsonArray("parts") {
                    add(buildJsonObject {
                        putJsonObject("functionResponse") {
                            put("name", toolName ?: "tool")
                            put("response", runCatching {
                                json.parseToJsonElement(text).jsonObject
                            }.getOrElse {
                                buildJsonObject { put("summary", text.take(2000)) }
                            })
                        }
                    })
                }
            }
            Role.SYSTEM -> {
                put("role", "user")
                putJsonArray("parts") { add(buildJsonObject { put("text", text) }) }
            }
        }
    }

    private fun parseResponse(body: String): ModelResponse {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return ModelResponse.Failure("The AI response could not be read.", retryable = true)

        val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: return ModelResponse.Failure(
                root["promptFeedback"]?.jsonObject?.get("blockReason")?.jsonPrimitive?.contentOrNull
                    ?.let { "That request was blocked by the provider ($it)." }
                    ?: "The AI returned no answer.",
                retryable = false,
            )

        val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: JsonArray(emptyList())
        val textBuilder = StringBuilder()
        val calls = mutableListOf<ToolCall>()

        parts.forEach { partElement ->
            val part = partElement.jsonObject
            part["text"]?.jsonPrimitive?.contentOrNull?.let { textBuilder.append(it) }
            part["functionCall"]?.jsonObject?.let { call ->
                val name = call["name"]?.jsonPrimitive?.contentOrNull ?: return@let
                val args = call["args"]?.let { argsEl ->
                    runCatching { argsEl.jsonObject.toString() }.getOrNull()
                } ?: "{}"
                calls.add(ToolCall(id = "call_${calls.size}_$name", name = name, argumentsJson = args))
            }
        }

        val finish = candidate["finishReason"]?.jsonPrimitive?.contentOrNull
        if (calls.isNotEmpty()) {
            return ModelResponse.Calls(calls, preamble = textBuilder.toString().trim().ifBlank { null })
        }
        if (finish == "MAX_TOKENS") {
            return ModelResponse.Text(textBuilder.toString().trim() + "\n\n…(truncated)")
        }
        val text = textBuilder.toString().trim()
        return if (text.isEmpty()) {
            ModelResponse.Failure("The AI returned an empty answer.", retryable = true)
        } else {
            ModelResponse.Text(text)
        }
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/"
        private const val MODEL = "gemini-2.0-flash"
    }
}
