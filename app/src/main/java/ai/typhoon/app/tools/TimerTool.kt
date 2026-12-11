package ai.typhoon.app.tools

import ai.typhoon.app.ai.skills.Timers
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TimeParsing
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/** In-app countdown timer with a visible, cancellable UI entry. */
class TimerTool @Inject constructor() : TyphoonTool {
    override val name = "set_timer"
    override val description =
        "Start a countdown timer. Provide duration_seconds, or a natural phrase like '10 minutes'."
    override val parameters = Schemas.obj(
        required = emptyList(),
        properties = mapOf(
            "duration_seconds" to Schemas.integer("Duration in seconds", ),
            "duration" to Schemas.string("Natural duration, e.g. '2 hours 15 minutes'", required = false),
            "label" to Schemas.string("Optional label for the timer", required = false),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val seconds = args.long("duration_seconds")
            ?: args.string("duration")?.let { TimeParsing.parseDurationSeconds(it) }
            ?: return ToolOutcome(false, "How long should the timer run?")

        if (seconds <= 0) return ToolOutcome(false, "The duration needs to be more than zero.")
        if (seconds > MAX_SECONDS) return ToolOutcome(false, "That's longer than 24 hours — try an alarm instead.")

        Timers.start(seconds)
        val readable = TimeParsing.humanReadableDuration(seconds)
        return ToolOutcome(
            ok = true,
            speech = "Timer set for $readable.",
            display = "⏱️ Timer · $readable",
            data = mapOf("seconds" to seconds.toString()),
        )
    }

    private companion object {
        const val MAX_SECONDS = 24 * 60 * 60L
    }
}
