package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TimeParsing
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Creates alarms through the public [AlarmClock] contract, which is the
 * supported way for third-party apps to hand an alarm to the system clock —
 * no privileged permissions, no battery-optimisation fights, and the user
 * keeps full control over it in the Clock app.
 */
class AlarmTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "set_alarm"
    override val description =
        "Set a system alarm. Provide either an absolute local time in HH:mm (24h) or a natural phrase like 'tomorrow at 7:30 am'."
    override val parameters = Schemas.obj(
        required = emptyList(),
        properties = mapOf(
            "time" to Schemas.string("Clock time in HH:mm 24-hour format, e.g. 06:45", required = false),
            "natural_time" to Schemas.string("Natural language time, e.g. 'tomorrow at 7 am'", required = false),
            "label" to Schemas.string("Optional label, e.g. 'Wake up'", required = false),
        ),
    )
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome {
        val hour: Int
        val minute: Int
        val natural = args.string("natural_time")
        val clock = args.string("time")

        if (clock != null) {
            val parts = clock.split(":", ".")
            hour = parts.getOrNull(0)?.trim()?.toIntOrNull()
                ?: return ToolOutcome(false, "I couldn't read that time.")
            minute = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        } else if (natural != null) {
            val localTime = TimeParsing.parseClockTime(natural)
                ?: return ToolOutcome(false, "I couldn't read that time. Try 'seven thirty' or '06:30'.")
            hour = localTime.hour
            minute = localTime.minute
        } else {
            return ToolOutcome(false, "What time should I set the alarm for?")
        }

        if (hour !in 0..23 || minute !in 0..59) {
            return ToolOutcome(false, "That time isn't valid — hours run 0–23 and minutes 0–59.")
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            args.string("label")?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            val display = "%02d:%02d".format(hour, minute)
            ToolOutcome(
                ok = true,
                speech = "Alarm set for $display.",
                display = "⏰ Alarm · $display",
                data = mapOf("time" to display),
            )
        } else {
            ToolOutcome(false, "This device doesn't have a clock app that accepts alarms.")
        }
    }
}
