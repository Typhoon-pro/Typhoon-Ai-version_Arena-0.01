package ai.typhoon.app.ai.skills

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.core.util.TimeParsing
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A matched, ready-to-run local skill.
 *
 * [skillName] is a label for the transcript ("Notes", "Timer"); it is not a
 * registered tool name, because these skills intentionally have no model-facing
 * schema — they are reached by pattern, not by the model choosing them.
 */
data class MatchedSkill(
    val skillName: String,
    val displayName: String,
    val execute: suspend (String) -> ToolOutcome,
)

/**
 * Deterministic intent routing for the offline-first experience.
 *
 * The router never "guesses wildly": each matcher requires positive evidence
 * (a keyword, a parseable time expression, or a recognised unit). When nothing
 * matches confidently it returns null and the AI engine falls back to the
 * model, which is exactly where fuzzy language belongs.
 */
@Singleton
class SkillRouter @Inject constructor(
    private val context: SkillContext,
) {

    /**
     * Commands that map to a tool call rather than a pure in-process skill.
     * Built lazily so the router stays usable in unit tests without Hilt.
     */
    private val commandRouter: VoiceCommandRouter by lazy {
        VoiceCommandRouter { name, argsJson -> context.runTool(name, argsJson) }
    }

    fun match(rawInput: String): MatchedSkill? {
        val input = rawInput.trim()
        if (input.isEmpty()) return null
        val text = TextUtils.normalize(input)

        return matchTimer(text, input)
            ?: matchAlarm(text, input)
            ?: matchReminder(text, input)
            ?: matchNote(text, input)
            ?: matchConversion(text)
            ?: matchCalculation(text)
            ?: matchTimeQuery(text)
            ?: matchDeviceInfo(text)
            ?: commandRouter.route(input)
    }

    // ---------------------------------------------------------------- timers
    private fun matchTimer(text: String, input: String): MatchedSkill? {
        val timerWords = listOf("timer", "countdown", "count down")
        if (timerWords.none { text.contains(it) }) return null
        val seconds = TimeParsing.parseDurationSeconds(text)
        if (seconds == null) {
            return MatchedSkill("Timer", "Timer") { _ ->
                ToolOutcome(
                    ok = false,
                    speech = "How long should the timer run? For example, ten minutes.",
                    display = "How long should the timer run?",
                )
            }
        }
        return MatchedSkill("Timer", "Timer") { _ ->
            Timers.start(seconds)
            ToolOutcome(
                ok = true,
                speech = "Timer set for ${TimeParsing.humanReadableDuration(seconds)}.",
                display = "⏱️ Timer running · ${TimeParsing.humanReadableDuration(seconds)}",
            )
        }
    }

    // ----------------------------------------------------------------- alarms
    private fun matchAlarm(text: String, input: String): MatchedSkill? {
        if (!text.contains("alarm")) return null
        val trigger = TimeParsing.parseTriggerMillis(text)
        return MatchedSkill("Alarm", "Alarm") { _ ->
            if (trigger == null) {
                ToolOutcome(
                    ok = false,
                    speech = "What time should I set the alarm for?",
                    display = "What time should I set the alarm for?",
                )
            } else {
                ToolOutcome(
                    ok = true,
                    speech = "Alarm set for ${TimeParsing.humanReadable(trigger)}.",
                    display = "⏰ Alarm · ${TimeParsing.humanReadable(trigger)}",
                    data = mapOf("triggerAt" to trigger.toString()),
                )
            }
        }
    }

    // -------------------------------------------------------------- reminders
    private fun matchReminder(text: String, input: String): MatchedSkill? {
        val triggerWords = listOf("remind me", "reminder", "remember to", "don't forget")
        if (triggerWords.none { text.contains(it) }) return null
        val trigger = TimeParsing.parseTriggerMillis(text)
        val subject = extractReminderSubject(input)
        return MatchedSkill("Reminder", "Reminder") { _ ->
            if (trigger == null) {
                ToolOutcome(
                    ok = false,
                    speech = "When should I remind you?",
                    display = "When should I remind you?",
                )
            } else {
                val saved = context.scheduleReminder(subject, trigger)
                ToolOutcome(
                    ok = true,
                    speech = "Okay — I'll remind you $subject ${TimeParsing.humanReadable(trigger)}.",
                    display = "🔔 **Reminder** · $subject · ${TimeParsing.humanReadable(trigger)}" +
                        if (saved == null) "\n\n_Not scheduled — reminders are unavailable._" else "",
                    data = mapOf(
                        "title" to subject,
                        "triggerAt" to trigger.toString(),
                        "persisted" to (saved != null).toString(),
                    ),
                )
            }
        }
    }

    private fun extractReminderSubject(input: String): String {
        var text = input
            .replace(Regex("(?i)(hey |ok |okay )?typhoon[,:]?\\s*"), "")
            .replace(Regex("(?i)^(please\\s+)?remind me to\\s+"), "")
            .replace(Regex("(?i)^(please\\s+)?remind me\\s+"), "")
            .replace(Regex("(?i)^remember to\\s+"), "")
            .replace(Regex("(?i)\\bin\\s+\\d+(?:[.,]\\d+)?\\s*(seconds?|minutes?|mins?|hours?|hrs?|days?|weeks?)"), "")
            .replace(Regex("(?i)\\bat\\s+\\d{1,2}(?::\\d{2})?\\s*(am|pm)?"), "")
            .replace(Regex("(?i)\\b(tomorrow|tonight|today|this evening|next \\w+day)\\b"), "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.')
        if (text.isBlank()) text = "about that"
        return text.replaceFirstChar { it.uppercase() }
    }

    // ------------------------------------------------------------------ notes
    private fun matchNote(text: String, input: String): MatchedSkill? {
        val triggers = listOf("take a note", "make a note", "note that", "note down", "save a note", "add a note", "write down", "jot down")
        if (triggers.none { text.contains(it) }) return null
        val body = input
            // Greedy-to-last trigger so "add a note: take a note" keeps the tail.
            .replace(
                Regex(
                    "(?i)^.*?(take a note that|take a note|make a note that|make a note|" +
                        "note that|note down that|note down|save a note that|save a note|" +
                        "add a note that|add a note|write down that|write down|" +
                        "jot down that|jot down)\\s*",
                ),
                "",
            )
            // People say "take a note:" or "note —"; strip the leftover separator.
            .trimStart(' ', ':', '-', '\u2014', ',', '.')
            .trim()
            .trimEnd('.')
        if (body.length < 2) return null
        return MatchedSkill("Notes", "Notes") { _ ->
            // Persist through the repository, not just in the transcript.
            val saved = context.saveNote(body)
            ToolOutcome(
                ok = true,
                speech = "Noted.",
                display = if (saved) "📝 **Saved note**\n$body" else "📝 $body",
                data = mapOf("body" to body, "persisted" to saved.toString()),
            )
        }
    }

    // ------------------------------------------------------------ conversions
    private fun matchConversion(text: String): MatchedSkill? {
        val convertWords = listOf("convert", " in ", " to ", "how many", "equals")
        if (convertWords.none { text.contains(it) }) return null
        val units = UnitConverter.knownUnits()
        val tokens = text.split(Regex("[^\\p{L}°]+")).filter { it.isNotBlank() }
        val present = tokens.filter { it in units }
        if (present.size < 2) return null

        // Pattern: "<amount> <unit> ... <unit>"
        val amountMatch = Regex("""(-?\d+(?:[.,]\d+)?)""").find(text)
        val amount = amountMatch?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: return null
        val fromUnit = present.first()
        val toUnit = present.last()
        if (fromUnit == toUnit) return null

        return MatchedSkill("Conversion", "Conversion") { _ ->
            if (text.contains("mph") || text.contains("kmh") || text.contains("kph") || text.contains("m/s")) {
                val result = UnitConverter.convertSpeed(amount, fromUnit, toUnit)
                if (result == null) {
                    ToolOutcome(false, "I couldn't convert between those units.")
                } else {
                    ToolOutcome(
                        ok = true,
                        speech = "${Math.round(amount * 100) / 100.0} $fromUnit is ${result.formatted} $toUnit.",
                        display = "${fmt(amount)} $fromUnit → **${result.formatted} $toUnit**",
                    )
                }
            } else {
                val result = UnitConverter.convert(amount, fromUnit, toUnit)
                if (result == null) {
                    ToolOutcome(false, "I couldn't convert between those units.")
                } else {
                    ToolOutcome(
                        ok = true,
                        speech = "${fmt(amount)} $fromUnit is ${result.formatted} $toUnit.",
                        display = "${fmt(amount)} $fromUnit → **${result.formatted} $toUnit**",
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ calculation
    private fun matchCalculation(text: String): MatchedSkill? {
        val hasMathSymbol = Regex("""[\d)]\s*[+\-*/^%]\s*[\d(]""").containsMatchIn(text) ||
            text.contains("plus") || text.contains("minus") || text.contains("times") ||
            text.contains("divided by") || text.contains("square root") ||
            text.contains("what is") || text.contains("calculate") || text.contains("how much is")
        if (!hasMathSymbol) return null
        // Require at least one digit so "what is love" is not treated as maths.
        if (!text.any { it.isDigit() }) return null
        val expression = MathEvaluator.normalize(text)
        val value = MathEvaluator.evaluate(expression) ?: return null
        val formatted = MathEvaluator.format(value)
        return MatchedSkill("Calculator", "Calculator") { _ ->
            ToolOutcome(
                ok = true,
                speech = "That's $formatted.",
                display = "🧮 $formatted",
            )
        }
    }

    // ------------------------------------------------------------- time query
    private fun matchTimeQuery(text: String): MatchedSkill? {
        val isTime = Regex("\\b(what time is it|current time|time is it|what's the time)\\b").containsMatchIn(text)
        val isDate = Regex("\\b(what('s| is) (the )?(date|day)|what day is it)\\b").containsMatchIn(text)
        if (!isTime && !isDate) return null
        return MatchedSkill("Clock", "Clock") { _ ->
            val now = java.time.LocalDateTime.now()
            if (isTime) {
                val formatted = now.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
                ToolOutcome(true, "It's $formatted.", display = "🕒 $formatted")
            } else {
                val formatted = now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()))
                ToolOutcome(true, "It's $formatted.", display = "📅 $formatted")
            }
        }
    }

    // ------------------------------------------------------------ device info
    private fun matchDeviceInfo(text: String): MatchedSkill? {
        val keywords = listOf("battery", "charging", "device info", "storage space", "free space", "wifi", "wi-fi")
        if (keywords.none { text.contains(it) }) return null
        return MatchedSkill("Device status", "Device status") { _ ->
            // Delegate to the real tool so the local path and the model path
            // produce identical results.
            context.runTool("device_status", "{}")
        }
    }

    private fun fmt(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
