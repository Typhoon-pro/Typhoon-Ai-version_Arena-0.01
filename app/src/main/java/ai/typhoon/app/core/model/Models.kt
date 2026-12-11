package ai.typhoon.app.core.model

/**
 * Who produced a chat turn.
 *
 * [TOOL] turns are internal: they carry the JSON result of a tool call back to
 * the model and are normally hidden from the transcript UI.
 */
enum class Role { USER, ASSISTANT, TOOL, SYSTEM }

/** A single message inside a conversation. */
data class ChatMessage(
    val id: Long = 0L,
    val conversationId: Long,
    val role: Role,
    val content: String,
    /** Name of the tool that produced this message, when [role] == [Role.TOOL]. */
    val toolName: String? = null,
    /** Extra structured payload (e.g. a map link, a card) rendered by the UI. */
    val metadata: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
)

/** A conversation thread. */
data class Conversation(
    val id: Long = 0L,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A single remembered fact about the user, stored only with consent. */
data class MemoryFact(
    val id: Long = 0L,
    val content: String,
    val category: MemoryCategory = MemoryCategory.GENERAL,
    /** "user" when the user asked Typhoon to remember it, "auto" when inferred. */
    val source: String = "user",
    val confidence: Float = 1f,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long = 0L,
)

enum class MemoryCategory { PROFILE, PREFERENCE, ROUTINE, CONTACT, GENERAL }

/** A user note created by voice or chat. */
data class Note(
    val id: Long = 0L,
    val title: String,
    val body: String,
    val tags: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A scheduled reminder delivered by a notification / alarm. */
data class Reminder(
    val id: Long = 0L,
    val title: String,
    val notes: String = "",
    val triggerAt: Long,
    val repeatRule: RepeatRule = RepeatRule.NONE,
    val isDone: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class RepeatRule { NONE, DAILY, WEEKLY, WEEKDAYS }

/** Result of a tool invocation, ready to be shown and/or spoken. */
data class ToolOutcome(
    val ok: Boolean,
    /** Short natural-language confirmation suitable for TTS. */
    val speech: String,
    /** Optional richer text (markdown-ish) for the chat bubble. */
    val display: String? = null,
    /** Optional machine-readable payload, also returned to the model. */
    val data: Map<String, String> = emptyMap(),
)
