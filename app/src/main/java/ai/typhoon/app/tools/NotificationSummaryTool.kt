package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import ai.typhoon.app.security.Permissions
import ai.typhoon.app.tools.android.NotificationStore
import android.content.Context
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Summarises missed notifications from the in-memory capture buffer.
 * Requires Notification Access to be enabled in system settings.
 */
class NotificationSummaryTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: NotificationStore,
) : TyphoonTool {
    override val name = "summarise_notifications"
    override val description = "Summarise recent notifications the user has not yet acted on."
    override val parameters = Schemas.obj(
        required = emptyList(),
        properties = mapOf(
            "limit" to Schemas.integer("Maximum number of notifications to include (default 10)"),
        ),
    )
    override val capabilities = setOf(ToolCapability.NOTIFICATIONS)

    override suspend fun execute(args: Args): ToolOutcome {
        if (!Permissions.isNotificationAccessEnabled(context)) {
            return ToolOutcome(
                ok = false,
                speech = "Notification access isn't enabled yet. You can turn it on in Typhoon's settings.",
                display = "Notification access is off. Enable it in Settings → Notification access.",
            )
        }
        val limit = (args.int("limit") ?: 10).coerceIn(1, 30)
        val items = store.recent(limit, excludePackage = context.packageName)
        if (items.isEmpty()) {
            return ToolOutcome(true, "Nothing has come in recently.", display = "🔔 No recent notifications.")
        }

        val byApp = items.groupBy { it.appLabel }
        val summary = buildString {
            appendLine("You have ${items.size} recent notification${if (items.size == 1) "" else "s"}.")
            byApp.entries.take(6).forEach { (app, list) ->
                appendLine("• **$app**: " + list.take(3).joinToString("; ") { it.title.ifBlank { it.text } })
            }
        }

        val speech = buildString {
            append("You have ${items.size} recent notification${if (items.size == 1) "" else "s"}. ")
            byApp.entries.take(3).forEach { (app, list) ->
                append("From $app: ${list.first().title.ifBlank { list.first().text }}. ")
            }
        }

        return ToolOutcome(
            ok = true,
            speech = speech.trim(),
            display = summary.trim(),
            data = mapOf("count" to items.size.toString()),
        )
    }
}
