package ai.typhoon.app.ai.skills

import ai.typhoon.app.ai.ToolCall
import ai.typhoon.app.core.model.Reminder
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.data.NotesRepository
import ai.typhoon.app.features.reminders.ReminderScheduler
import ai.typhoon.app.plugin.ToolManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Binds [SkillContext] to the real app graph.
 *
 * Keeping this separate from [SkillRouter] means the router has no Android or
 * persistence dependencies: it can be exercised in a plain JVM test with
 * [SkillContext.NoOp], and the side-effecting behaviour is tested where it
 * belongs — against the repositories.
 */
@Singleton
class AppSkillContext @Inject constructor(
    private val notes: NotesRepository,
    private val reminders: ReminderScheduler,
    private val tools: ToolManager,
) : SkillContext {

    override suspend fun saveNote(body: String): Boolean = runCatching {
        notes.add(
            title = body.take(48).replace('\n', ' ').ifBlank { "Note" },
            body = body,
        )
    }.isSuccess

    override suspend fun scheduleReminder(title: String, triggerAt: Long): Long? = runCatching {
        reminders.save(Reminder(title = title, triggerAt = triggerAt))
    }.getOrNull()

    override suspend fun runTool(name: String, argsJson: String): ToolOutcome =
        tools.execute(ToolCall(id = "local_$name", name = name, argumentsJson = argsJson))
}
