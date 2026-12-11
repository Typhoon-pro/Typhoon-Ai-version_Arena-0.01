package ai.typhoon.app.ai

import ai.typhoon.app.core.model.Role
import kotlinx.serialization.json.JsonObject

/** Which intelligence layer is answering. */
enum class Backend { GEMINI, OFFLINE, LOCAL_LLM }

/** Provider-agnostic description of a tool the model may call. */
data class ToolSpec(
    val name: String,
    val description: String,
    /** JSON Schema object describing the arguments. */
    val parameters: JsonObject,
)

/** A tool invocation requested by the model. */
data class ToolCall(
    val id: String,
    val name: String,
    /** Raw JSON string of arguments. Always validated before execution. */
    val argumentsJson: String,
)

/** One turn of model input. */
data class ModelTurn(val role: Role, val text: String, val toolName: String? = null)

/** What the model returned for a single step. */
sealed interface ModelResponse {
    data class Text(val content: String) : ModelResponse
    data class Calls(val calls: List<ToolCall>, val preamble: String? = null) : ModelResponse
    data class Failure(val message: String, val retryable: Boolean) : ModelResponse
}

interface AiBackendClient {
    val backend: Backend
    suspend fun complete(
        systemPrompt: String,
        history: List<ModelTurn>,
        tools: List<ToolSpec>,
        temperature: Float = 0.7f,
    ): ModelResponse
}
