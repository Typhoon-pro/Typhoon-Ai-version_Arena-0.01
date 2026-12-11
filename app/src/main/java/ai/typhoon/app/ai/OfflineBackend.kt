package ai.typhoon.app.ai

import javax.inject.Inject
import javax.inject.Singleton

/**
 * The always-available local intelligence layer.
 *
 * It is intentionally rule-based rather than a bundled LLM (which would add
 * hundreds of megabytes to the APK). Its job is to keep Typhoon useful with no
 * network at all: greetings, capability questions, calculator-style maths and
 * small talk get answered here; anything requiring real reasoning is handed to
 * the local skill router first (see [ai.typhoon.app.ai.skills.SkillRouter]) and
 * only then, if online, to the cloud model.
 */
@Singleton
class OfflineBackend @Inject constructor() : AiBackendClient {

    override val backend: Backend = Backend.OFFLINE

    private val greetings = listOf(
        "hey", "hi", "hello", "habari", "mambo", "niaje", "good morning", "good evening",
        "good afternoon", "hey typhoon", "typhoon",
    )

    override suspend fun complete(
        systemPrompt: String,
        history: List<ModelTurn>,
        tools: List<ToolSpec>,
        temperature: Float,
    ): ModelResponse {
        val lastUser = history.lastOrNull { it.role == ai.typhoon.app.core.model.Role.USER }?.text
            ?.trim().orEmpty()
        val normalized = lastUser.lowercase()
        if (normalized.isBlank()) {
            return ModelResponse.Text("I'm here. What do you need?")
        }
        if (greetings.any { normalized == it || normalized.startsWith("$it ") }) {
            val hour = java.time.LocalTime.now().hour
            val partOfDay = when (hour) {
                in 5..11 -> "Good morning"
                in 12..16 -> "Good afternoon"
                in 17..21 -> "Good evening"
                else -> "Hello"
            }
            return ModelResponse.Text("$partOfDay. I'm running on-device right now, so I can help with timers, reminders, notes, maths and device info. For open-ended questions, connect to the internet.")
        }
        if (normalized.contains("what can you do") || normalized.contains("help")) {
            return ModelResponse.Text(
                "Offline I can set timers and alarms, create reminders and notes, do calculations " +
                    "and unit conversions, report battery and device status, open apps, and search " +
                    "the web when a connection returns. With internet, I can also reason through " +
                    "longer questions, read documents and describe images.",
            )
        }
        if (normalized.contains("who are you") || normalized.contains("your name")) {
            return ModelResponse.Text(
                "I'm Typhoon — a calm, on-device assistant. I run locally when I can, and I only " +
                    "use the cloud when you allow it.",
            )
        }
        return ModelResponse.Text(
            "I can't reason through that without a connection. I can still handle timers, " +
                "reminders, notes, calculations, conversions and device info — or you can turn " +
                "on the AI engine in Settings.",
        )
    }
}
