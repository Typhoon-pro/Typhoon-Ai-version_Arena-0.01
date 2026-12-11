package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TimeProvider
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/** Reports the current local time, date and timezone. */
class DeviceTimeTool @Inject constructor(
    private val time: TimeProvider,
) : TyphoonTool {
    override val name = "get_current_time"
    override val description = "Report the current local date, time and timezone of the device."
    override val parameters = Schemas.obj(required = emptyList(), properties = emptyMap())

    override suspend fun execute(args: Args): ToolOutcome {
        val zone = ZoneId.systemDefault()
        val now = Instant.ofEpochMilli(time.nowMillis()).atZone(zone)
        val timeText = now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
        val dateText = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault()))
        return ToolOutcome(
            ok = true,
            speech = "It's $timeText on $dateText, $zone.",
            display = "🕒 **$timeText** · $dateText",
            data = mapOf(
                "time" to timeText,
                "date" to dateText,
                "zone" to zone.id,
                "iso" to now.toInstant().toString(),
            ),
        )
    }
}
