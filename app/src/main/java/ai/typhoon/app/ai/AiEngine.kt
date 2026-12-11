package ai.typhoon.app.ai

import ai.typhoon.app.ai.skills.SkillRouter
import ai.typhoon.app.core.model.ChatMessage
import ai.typhoon.app.core.model.Role
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.NetworkMonitor
import ai.typhoon.app.data.MemoryRepository
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.plugin.ToolManager
import ai.typhoon.app.security.ConsentManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The orchestrator. One user utterance flows through:
 *
 *   local skills → (if unanswered) on-device model → (if online & allowed) cloud tools loop
 *
 * Local skills run first because they are private, instant and deterministic:
 * "set a timer for 10 minutes" should never leave the phone.
 */
@Singleton
class AiEngine @Inject constructor(
    private val skillRouter: SkillRouter,
    private val gemini: GeminiClient,
    private val offline: OfflineBackend,
    private val promptBuilder: PromptBuilder,
    private val memoryRepository: MemoryRepository,
    private val settings: SettingsStore,
    private val network: NetworkMonitor,
    private val toolManager: ToolManager,
    private val consent: ConsentManager,
    private val conversationRepository: ai.typhoon.app.data.ConversationRepository,
) {
    /** Streaming-ish status the UI can render while a turn is processed. */
    sealed interface Progress {
        data object Idle : Progress
        data object Thinking : Progress
        data class UsingSkill(val name: String) : Progress
        data class CloudStep(val iteration: Int) : Progress
    }

    private val _progress = MutableStateFlow<Progress>(Progress.Idle)
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /**
     * Handle one user message and produce the assistant's reply.
     *
     * @param conversationId used for context; the caller persists both messages.
     * @param onToolCall optional hook so the UI can show "Calling weather…".
     */
    suspend fun respond(
        userText: String,
        conversationId: Long,
        context: List<ChatMessage>? = null,
        onToolCall: (String) -> Unit = {},
    ): Reply {
        _progress.value = Progress.Thinking

        // 1) Deterministic on-device skills first.
        val skill = skillRouter.match(userText)
        if (skill != null) {
            _progress.value = Progress.UsingSkill(skill.skillName)
            onToolCall(skill.skillName)
            val outcome = withTimeoutOrNull(SKILL_TIMEOUT_MS) { skill.execute(userText) }
            _progress.value = Progress.Idle
            if (outcome != null) {
                return Reply(
                    text = outcome.display ?: outcome.speech,
                    speech = outcome.speech,
                    handledLocally = true,
                    toolUsed = skill.skillName,
                )
            }
            // Timed out (or threw): fall through to the model, which may still
            // answer, and mention nothing — a retry is more useful than noise.
        }

        val snapshot = settings.current()

        // 2) Cloud path, only when the user allows it and a key exists.
        val cloudAllowed = !snapshot.offlineOnly &&
            network.isOnline() &&
            consent.isGranted(ConsentManager.Capability.CLOUD_AI) &&
            settings.geminiKey()?.isNotBlank() == true

        if (cloudAllowed) {
            val reply = cloudLoop(userText, conversationId, context, snapshot, onToolCall)
            _progress.value = Progress.Idle
            if (reply != null) return reply
        }

        // 3) Offline answer.
        val history = context ?: conversationRepository.contextWindow(conversationId, limit = 12)
        val turns = history
            .filter { it.role == Role.USER || it.role == Role.ASSISTANT }
            .takeLast(12)
            .map { ModelTurn(it.role, it.content, it.toolName) } +
            ModelTurn(Role.USER, userText)
        _progress.value = Progress.Idle
        return when (val response = offline.complete("", turns, emptyList(), temperature = 0.7f)) {
            is ModelResponse.Text -> Reply(response.content, response.content, handledLocally = true)
            else -> Reply(
                "I couldn't reach the AI engine. I can still run timers, reminders, notes and calculations.",
                "I couldn't reach the AI engine just now.",
                handledLocally = true,
            )
        }
    }

    private suspend fun cloudLoop(
        userText: String,
        conversationId: Long,
        providedContext: List<ChatMessage>?,
        snapshot: SettingsStore.Snapshot,
        onToolCall: (String) -> Unit,
    ): Reply? {
        val context = providedContext
            ?: conversationRepository.contextWindow(conversationId, limit = 16)
        val memories = memoryRepository.retrieve(userText, limit = 8)
        val systemPrompt = promptBuilder.build(
            memories = memories,
            locale = snapshot.language.ifBlank { "en" },
            offline = false,
            availableTools = toolManager.toolNames(),
            userPreferredName = snapshot.userPreferredName,
        )

        // The caller has already persisted this turn, so the newest user
        // message is in the history: drop it and append the live text once,
        // otherwise the model sees the question twice.
        val turns = context
            .filter { it.role == Role.USER || it.role == Role.ASSISTANT }
            .dropLastWhile { it.role == Role.USER && it.content == userText }
            .takeLast(12)
            .map { ModelTurn(it.role, it.content) }
            .toMutableList()
        turns.add(ModelTurn(Role.USER, userText))

        repeat(MAX_TOOL_ITERATIONS) { iteration ->
            _progress.value = Progress.CloudStep(iteration + 1)
            val response = gemini.complete(systemPrompt, turns, toolManager.specs(), temperature = 0.7f)
            when (response) {
                is ModelResponse.Text -> return Reply(
                    text = response.content,
                    speech = toSpeech(response.content),
                    handledLocally = false,
                )

                is ModelResponse.Calls -> {
                    // Gemini requires a model turn before the function
                    // responses when the model emitted text alongside the call.
                    response.preamble?.takeIf { it.isNotBlank() }?.let {
                        turns.add(ModelTurn(Role.ASSISTANT, it))
                    }
                    for (call in response.calls) {
                        onToolCall(call.name)
                        val outcome: ToolOutcome = toolManager.execute(call)
                        turns.add(
                            ModelTurn(
                                role = Role.TOOL,
                                text = outcomeToJson(outcome),
                                toolName = call.name,
                            ),
                        )
                    }
                }

                is ModelResponse.Failure -> {
                    android.util.Log.w("AiEngine", "Cloud failure: ${response.message}")
                    return if (response.retryable) null else Reply(
                        text = response.message,
                        speech = response.message,
                        handledLocally = false,
                        isError = true,
                    )
                }
            }
        }
        return Reply(
            text = "I kept needing more steps than I'm allowed for one request. Could you narrow it down a little?",
            speech = "I got stuck in a loop there. Could you narrow the request down?",
            handledLocally = false,
        )
    }

    /** Strip markdown so TTS does not read asterisks and hashes aloud. */
    internal fun toSpeech(text: String): String = text
        .replace(Regex("```[\\s\\S]*?```"), " Here's the code. ")
        .replace(Regex("[*_`#>]+"), "")
        .replace(Regex("\\[(.*?)]\\(.*?\\)"), "$1")
        .replace(Regex("\\s+"), " ")
        .trim()

    /**
     * Serialises a tool outcome for the model as a real JSON object. Built with
     * the serialization library rather than string concatenation so quotes,
     * newlines and unicode in tool output cannot corrupt the request.
     */
    private fun outcomeToJson(outcome: ToolOutcome): String = buildJsonObject {
        put("ok", outcome.ok)
        put("summary", outcome.speech)
        if (outcome.display != null) put("display", outcome.display)
        if (outcome.data.isNotEmpty()) {
            putJsonObject("data") {
                outcome.data.forEach { (key, value) -> put(key, value) }
            }
        }
    }.toString()

    data class Reply(
        val text: String,
        val speech: String,
        val handledLocally: Boolean,
        val toolUsed: String? = null,
        val isError: Boolean = false,
    )

    companion object {
        private const val SKILL_TIMEOUT_MS = 8_000L
        private const val MAX_TOOL_ITERATIONS = 5
    }
}
