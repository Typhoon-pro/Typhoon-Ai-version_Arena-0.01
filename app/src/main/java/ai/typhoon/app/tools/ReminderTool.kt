package ai.typhoon.app.tools

import ai.typhoon.app.core.model.Reminder
import ai.typhoon.app.core.model.RepeatRule
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TimeParsing
import ai.typhoon.app.features.reminders.ReminderScheduler
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/** Creates a persisted reminder and schedules its exact delivery. */
class ReminderTool @Inject constructor(
    private val scheduler: ReminderScheduler,
) : TyphoonTool {
    override val name = "create_reminder"
    override val description =
        "Create a reminder that notifies the user at a specific time. Prefer an ISO-8601 timestamp in trigger_iso; a natural phrase also works."
    override val parameters = Schemas.obj(
        required = listOf("title"),
        properties = mapOf(
            "title" to Schemas.string("What to be reminded about"),
            "trigger_iso" to Schemas.string("ISO-8601 local time, e.g. 2026-12-12T07:30:00", required = false),
            "natural_time" to Schemas.string("Natural phrase, e.g. 'tomorrow at 9 am'", required = false),
            "repeat" to Schemas.string(
                "Repeat rule",
                enum = listOf("NONE", "DAILY", "WEEKLY", "WEEKDAYS"),
                required = false,
            ),
            "notes" to Schemas.string("Optional extra details", required = false),
        ),
    )
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome {
        val title = args.requireString("title")
        val trigger = args.string("trigger_iso")?.let(::parseIso)
            ?: args.string("natural_time")?.let { TimeParsing.parseTriggerMillis(it) }
            ?: TimeParsing.parseTriggerMillis(title)
            ?: return ToolOutcome(false, "When should I remind you about that?")

        if (trigger <= System.currentTimeMillis()) {
            return ToolOutcome(false, "That time is already in the past. Should I use tomorrow instead?")
        }

        val repeat = runCatching {
            RepeatRule.valueOf(args.string("repeat")?.uppercase() ?: "NONE")
        }.getOrDefault(RepeatRule.NONE)

        val reminder = Reminder(
            title = title,
            notes = args.string("notes") ?: "",
            triggerAt = trigger,
            repeatRule = repeat,
        )
        val saved = scheduler.save(reminder)

        return ToolOutcome(
            ok = true,
            speech = "Okay — I'll remind you about $title ${TimeParsing.humanReadable(trigger)}.",
            display = "🔔 Reminder · **$title** · ${TimeParsing.humanReadable(trigger)}",
            data = mapOf("id" to saved.toString(), "triggerAt" to trigger.toString()),
        )
    }

    private fun parseIso(value: String): Long? = runCatching {
        java.time.LocalDateTime.parse(value).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.recoverCatching {
        java.time.Instant.parse(value).toEpochMilli()
    }.getOrNull()
}
