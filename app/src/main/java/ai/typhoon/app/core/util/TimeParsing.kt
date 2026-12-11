package ai.typhoon.app.core.util

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Deterministic, dependency-free parsing of the natural-language time
 * expressions Typhoon's on-device skills support.
 *
 * It intentionally recognises a bounded grammar instead of guessing:
 *  - "in 10 minutes", "in 2 hours 30 minutes", "in 1.5 hours"
 *  - "at 7", "at 7:30", "at 7 pm", "tomorrow at 6:15 am", "tonight at 9"
 *  - "monday at 9", "next friday at 12"
 *  - "for 25 minutes" (durations used by alarms/timers)
 *
 * When nothing matches, callers receive null and should ask a follow-up
 * question rather than silently scheduling the wrong time.
 */
object TimeParsing {

    private val NUMBER_WORDS = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0,
        "four" to 4.0, "five" to 5.0, "six" to 6.0, "seven" to 7.0,
        "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0,
        "twelve" to 12.0, "fifteen" to 15.0, "twenty" to 20.0, "thirty" to 30.0,
        "forty" to 40.0, "forty-five" to 45.0, "fortyfive" to 45.0,
        "fifty" to 50.0, "sixty" to 60.0, "ninety" to 90.0,
        "half" to 0.5, "quarter" to 0.25,
    )

    private val WEEKDAYS = mapOf(
        "monday" to 1, "mon" to 1, "tuesday" to 2, "tue" to 2, "tues" to 2,
        "wednesday" to 3, "wed" to 3, "thursday" to 4, "thu" to 4, "thur" to 4,
        "thurs" to 4, "friday" to 5, "fri" to 5, "saturday" to 6, "sat" to 6,
        "sunday" to 7, "sun" to 7,
    )

    private val UNIT_SECONDS = mapOf(
        "second" to 1L, "seconds" to 1L, "sec" to 1L, "secs" to 1L,
        "minute" to 60L, "minutes" to 60L, "min" to 60L, "mins" to 60L,
        "hour" to 3600L, "hours" to 3600L, "hr" to 3600L, "hrs" to 3600L,
        "day" to 86_400L, "days" to 86_400L, "week" to 604_800L, "weeks" to 604_800L,
    )

    private val DURATION_RE = Regex(
        """(\d+(?:[.,]\d+)?|[a-z\-]+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|days?|weeks?)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Fractions bind to the unit, so the article has to go before the main
     * scan: "half an hour" would otherwise match "an hour" and become 3600 s.
     */
    private val FRACTION_ARTICLE = Regex(
        """\b(half|quarter)\s+(?:an?|of\s+an?)\s+""",
        RegexOption.IGNORE_CASE,
    )

    private val CLOCK_RE = Regex(
        """(?:at\s+|@\s*)?\b(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Parse "in 10 minutes", "for 1.5 hours", "2 hours 30 minutes" into seconds. */
    fun parseDurationSeconds(input: String): Long? {
        val text = FRACTION_ARTICLE.replace(input.lowercase(Locale.ROOT), "$1 ")
        var total = 0L
        var matched = false
        for (m in DURATION_RE.findAll(text)) {
            val raw = m.groupValues[1].trim()
            val unit = m.groupValues[2].lowercase(Locale.ROOT)
            val multiplier = UNIT_SECONDS[unit] ?: continue
            val amount = raw.toDoubleOrNull()
                ?: NUMBER_WORDS[raw]
                ?: if (raw.contains("-")) NUMBER_WORDS[raw.replace("-", "")] else null
            if (amount == null) continue
            total += (amount * multiplier).toLong()
            matched = true
        }
        // Bare number like "10" in a timer context is treated as minutes.
        if (!matched) {
            val bare = Regex("""^\s*(\d{1,3})\s*$""").find(text)
            if (bare != null) {
                return bare.groupValues[1].toLong() * 60L
            }
        }
        return if (matched) total else null
    }

    /**
     * Parse an absolute local date-time from "tomorrow at 7:30 am",
     * "tonight at 9", "at 6", "monday at 9".
     */
    fun parseAbsolute(
        input: String,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val text = input.lowercase(Locale.ROOT)
        val date = resolveDate(text, now.toLocalDate())
        val time = parseClockTime(text) ?: return null
        var candidate = LocalDateTime.of(date, time)
        // If a bare clock time is already past today, roll to tomorrow.
        if (!text.contains("tomorrow") && !text.contains("today") &&
            !text.contains("tonight") && weekdayFrom(text) == null &&
            candidate.isBefore(now)
        ) {
            candidate = candidate.plusDays(1)
        }
        return candidate.atZone(zone).toInstant().toEpochMilli()
    }

    /** Best-effort combined parser used by alarms and reminders. */
    fun parseTriggerMillis(
        input: String,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val text = input.lowercase(Locale.ROOT)
        // Relative durations only when the phrase is genuinely relative. A
        // reminder such as "remind me to call the dentist tomorrow at 9 am"
        // contains a bare number, so we require an explicit relative marker.
        val relative = RELATIVE_RE.find(text)?.groupValues?.get(1)
        if (relative != null) {
            parseDurationSeconds(relative)?.let {
                return now.atZone(zone).toInstant().toEpochMilli() + it * 1000
            }
        }
        // A clock time anywhere in the sentence wins over a stray duration word.
        parseClockTime(text)?.let { clock ->
            return parseAbsolute(text, now, zone)?.let { it }
                ?: LocalDateTime.of(resolveDateFor(text, now.toLocalDate()), clock)
                    .atZone(zone).toInstant().toEpochMilli()
        }
        return parseAbsolute(text, now, zone)
    }

    /** "in 10 minutes", "for 2 hours", "after 30 minutes". */
    private val RELATIVE_RE = Regex(
        """\b(?:in|for|after)\s+(\d+(?:[.,]\d+)?(?:\s*(?:seconds?|secs?|minutes?|mins?|hours?|hrs?|days?|weeks?))+(?:\s+\d+(?:[.,]\d+)?\s*(?:seconds?|minutes?|hours?))?)""",
        RegexOption.IGNORE_CASE,
    )

    private fun resolveDateFor(text: String, today: LocalDate): LocalDate {
        weekdayFrom(text)?.let { targetIso ->
            val currentIso = today.dayOfWeek.value
            var delta = targetIso - currentIso
            if (delta < 0 || (delta == 0 && text.contains("next"))) delta += 7
            return today.plusDays(delta.toLong())
        }
        return when {
            text.contains("day after tomorrow") -> today.plusDays(2)
            text.contains("tomorrow") -> today.plusDays(1)
            else -> today
        }
    }

    fun parseClockTime(text: String): LocalTime? {
        // Prefer an explicit "at HH:MM" match, then a bare clock-like number.
        val atRe = Regex("""(?:at|@)\s*(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""", RegexOption.IGNORE_CASE)
        val m = atRe.find(text) ?: CLOCK_RE.find(text) ?: return null
        var hour = m.groupValues.getOrNull(1)?.toIntOrNull() ?: return null
        val minute = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val meridiem = m.groupValues.getOrNull(3)?.replace(".", "")?.lowercase(Locale.ROOT).orEmpty()
        if (minute !in 0..59) return null
        hour = when {
            meridiem == "pm" && hour in 1..11 -> hour + 12
            meridiem == "am" && hour == 12 -> 0
            meridiem.isEmpty() && hour in 1..7 && text.contains("evening") -> hour + 12
            meridiem.isEmpty() && hour in 1..6 && text.contains("night") -> hour + 12
            else -> hour
        }
        if (hour !in 0..23) return null
        return LocalTime.of(hour, minute)
    }

    private fun resolveDate(text: String, today: LocalDate): LocalDate {
        weekdayFrom(text)?.let { targetIso ->
            val currentIso = today.dayOfWeek.value
            var delta = targetIso - currentIso
            if (delta < 0 || (delta == 0 && text.contains("next"))) delta += 7
            return today.plusDays(delta.toLong())
        }
        return when {
            text.contains("day after tomorrow") -> today.plusDays(2)
            text.contains("tomorrow") -> today.plusDays(1)
            else -> today
        }
    }

    private fun weekdayFrom(text: String): Int? {
        for ((word, iso) in WEEKDAYS) {
            if (Regex("""\b$word\b""").containsMatchIn(text)) return iso
        }
        return null
    }

    private val HUMAN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.getDefault())

    fun humanReadable(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(HUMAN)

    fun humanReadableDuration(seconds: Long): String {
        val d = Duration.ofSeconds(seconds)
        return when {
            d.toHours() > 0 -> "${d.toHours()}h ${d.toMinutesPart()}m"
            d.toMinutes() > 0 -> "${d.toMinutes()}m ${d.toSecondsPart()}s"
            else -> "${d.toSeconds()}s"
        }
    }
}
