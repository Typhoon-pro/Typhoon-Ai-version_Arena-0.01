package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TimeParsing
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Reads today's/upcoming events and creates new ones via the Calendar
 * provider. Creation prefers the *intent* path (user sees and confirms it in
 * their calendar app) unless WRITE_CALENDAR has been granted.
 */
class CalendarTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "manage_calendar"
    override val description =
        "List upcoming events or create a new calendar event."
    override val parameters = Schemas.obj(
        required = listOf("action"),
        properties = mapOf(
            "action" to Schemas.string("Either 'list' or 'create'", enum = listOf("list", "create")),
            "title" to Schemas.string("Event title (create only)", required = false),
            "start_iso" to Schemas.string("ISO local start date-time, e.g. 2026-12-12T15:00:00", required = false),
            "natural_time" to Schemas.string("Natural start, e.g. 'tomorrow at 3 pm'", required = false),
            "duration_minutes" to Schemas.integer("Length in minutes (default 60)", ),
            "location" to Schemas.string("Optional location", required = false),
            "days_ahead" to Schemas.integer("How many days to look ahead for 'list' (default 7)", ),
        ),
    )
    override val capabilities = setOf(ToolCapability.CALENDAR)
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome = when (val action = args.requireString("action").lowercase()) {
        "list" -> listEvents(args.int("days_ahead") ?: 7)
        "create" -> createEvent(args)
        else -> ToolOutcome(false, "I don't know that calendar action.")
    }

    private fun listEvents(daysAhead: Int): ToolOutcome {
        if (!ai.typhoon.app.security.Permissions.isGranted(context, android.Manifest.permission.READ_CALENDAR)) {
            return ToolOutcome(
                ok = false,
                speech = "I need calendar read permission for that.",
                display = "Calendar permission hasn't been granted yet.",
            )
        }
        val start = System.currentTimeMillis()
        val end = start + daysAhead * 86_400_000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(start.toString())
            .appendPath(end.toString())
            .build()

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY,
        )
        val events = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                CalendarContract.Instances.BEGIN + " ASC",
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val locationIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_LOCATION)
                var count = 0
                while (cursor.moveToNext() && count < 12) {
                    val whenText = TimeParsing.humanReadable(cursor.getLong(beginIdx))
                    val location = cursor.getString(locationIdx)?.takeIf { it.isNotBlank() }
                    events.add("• ${cursor.getString(titleIdx)} — $whenText" + (location?.let { " @ $it" } ?: ""))
                    count++
                }
            }
        }

        return if (events.isEmpty()) {
            ToolOutcome(true, "Your calendar is clear for the next $daysAhead days.", display = "📅 Nothing scheduled.")
        } else {
            ToolOutcome(
                ok = true,
                speech = "You have ${events.size} event${if (events.size == 1) "" else "s"} coming up. The next is ${events.first().removePrefix("• ").substringAfter("— ").trim()}.",
                display = "📅 **Upcoming**\n" + events.joinToString("\n"),
            )
        }
    }

    private fun createEvent(args: Args): ToolOutcome {
        val title = args.string("title") ?: return ToolOutcome(false, "What should the event be called?")
        val startMillis = args.string("start_iso")?.let {
            runCatching {
                java.time.LocalDateTime.parse(it).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()
        } ?: args.string("natural_time")?.let { TimeParsing.parseTriggerMillis(it) }
            ?: return ToolOutcome(false, "When should it start?")

        val duration = (args.int("duration_minutes") ?: 60).coerceIn(5, 24 * 60) * 60_000L
        val location = args.string("location")

        // Preferred: hand to the calendar app, which shows its own confirmation.
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + duration)
            location?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return if (ai.typhoon.app.security.Permissions.isGranted(context, android.Manifest.permission.WRITE_CALENDAR)) {
            runCatching {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.DTSTART, startMillis)
                    put(CalendarContract.Events.DTEND, startMillis + duration)
                    location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
                    put(CalendarContract.Events.CALENDAR_ID, 1)
                    put(CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().id)
                }
                val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                uri?.let { ContentUris.parseId(it) }
            }.fold(
                onSuccess = {
                    val whenText = TimeParsing.humanReadable(startMillis)
                    ToolOutcome(true, "$title added for $whenText.", display = "📅 **$title** · $whenText")
                },
                onFailure = {
                    context.startActivity(intent)
                    ToolOutcome(true, "I've opened your calendar to confirm the event.", display = "📅 Opening calendar…")
                },
            )
        } else {
            runCatching {
                context.startActivity(intent)
                ToolOutcome(true, "I've opened your calendar to confirm the event.", display = "📅 Opening calendar…")
            }.getOrElse { ToolOutcome(false, "I couldn't open your calendar app.") }
        }
    }
}
