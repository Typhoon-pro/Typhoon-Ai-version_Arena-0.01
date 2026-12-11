package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import java.net.URLEncoder
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/** Opens maps and turn-by-turn navigation via the standard geo intent. */
class MapsTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "open_maps"
    override val description =
        "Open a map to a place, or start navigation to a destination."
    override val parameters = Schemas.obj(
        required = listOf("destination"),
        properties = mapOf(
            "destination" to Schemas.string("Address, place name or 'lat,lng' pair"),
            "navigate" to Schemas.boolean("Start turn-by-turn navigation instead of showing the map"),
            "transport_mode" to Schemas.string(
                "Travel mode",
                enum = listOf("driving", "walking", "cycling", "transit"),
                required = false,
            ),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val destination = args.requireString("destination")
        val navigate = args.bool("navigate")
        val mode = when (args.string("transport_mode")?.lowercase()) {
            "walking" -> "w"
            "cycling" -> "b"
            "transit" -> "r"
            else -> "d"
        }

        val uri = if (navigate) {
            "google.navigation:q=${URLEncoder.encode(destination, "UTF-8")}&mode=$mode"
        } else {
            "geo:0,0?q=${URLEncoder.encode(destination, "UTF-8")}"
        }

        val intent = Intent(Intent.ACTION_VIEW, uri.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val resolved = intent.resolveActivity(context.packageManager) != null ||
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()

        return if (resolved) {
            context.startActivity(intent)
            ToolOutcome(
                ok = true,
                speech = if (navigate) "Starting navigation to $destination." else "Opening the map for $destination.",
                display = (if (navigate) "🧭 Navigating to **" else "🗺️ Map: **") + "$destination**",
            )
        } else {
            // Fall back to the web map so the user still gets there.
            runCatching {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        "https://www.google.com/maps/dir/?api=1&destination=".plus(
                            URLEncoder.encode(destination, "UTF-8"),
                        ),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            ToolOutcome(true, "Opening directions in your browser.", display = "🗺️ Directions to **$destination**")
        }
    }
}
