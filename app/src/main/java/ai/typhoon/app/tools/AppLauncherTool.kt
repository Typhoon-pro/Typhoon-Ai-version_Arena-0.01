package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Opens installed apps and websites using the public package-visibility model:
 * only apps with a LAUNCHER intent (declared in the manifest `<queries>`) are
 * discoverable — no QUERY_ALL_PACKAGES, no privilege escalation.
 */
class AppLauncherTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "open_app_or_link"
    override val description =
        "Open an installed app by its spoken name, or open a URL/website in the browser."
    override val parameters = Schemas.obj(
        required = listOf("target"),
        properties = mapOf(
            "target" to Schemas.string("App name (e.g. 'WhatsApp') or a URL (e.g. 'bbc.com')"),
            "kind" to Schemas.string("Either 'app' or 'url'", enum = listOf("app", "url"), required = false),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val target = args.requireString("target").trim()
        val kind = args.string("kind")?.lowercase()

        if (kind == "url" || looksLikeUrl(target)) {
            return openUrl(normalizeUrl(target))
        }

        val launchers = installedLaunchers()
        val query = target.lowercase()
        val match = launchers.entries
            .firstOrNull { it.value.lowercase() == query }
            ?: launchers.entries.firstOrNull { it.value.lowercase().startsWith(query) }
            ?: launchers.entries.firstOrNull { it.value.lowercase().contains(query) }

        if (match == null) {
            // A bare domain is a reasonable closing guess.
            if (query.contains('.')) return openUrl(normalizeUrl(target))
            val close = launchers.values.sorted().take(6)
            return ToolOutcome(
                ok = false,
                speech = "I couldn't find an app called $target.",
                display = "I couldn't find \"$target\". Installed apps include: ${close.joinToString(", ")}.",
            )
        }

        val launch = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(match.key.packageName, match.key.className)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(launch)
            ToolOutcome(true, "Opening ${match.value}.", display = "📱 Opening **${match.value}**")
        } catch (e: Exception) {
            ToolOutcome(false, "I couldn't open ${match.value}: ${e.message}")
        }
    }

    private fun openUrl(url: String): ToolOutcome {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            ToolOutcome(true, "Opening $url.", display = "🌐 Opening $url")
        } else {
            ToolOutcome(false, "I couldn't open a browser for that link.")
        }
    }

    private fun looksLikeUrl(text: String): Boolean =
        text.startsWith("http://") || text.startsWith("https://") ||
            Regex("""^[\w-]+(\.[\w-]+)+(/.*)?$""").matches(text)

    private fun normalizeUrl(text: String): String =
        if (text.startsWith("http")) text else "https://$text"

    private fun installedLaunchers(): Map<android.content.ComponentName, String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val flags = if (android.os.Build.VERSION.SDK_INT >= 33) {
            PackageManager.ResolveInfoFlags.of(0)
        } else {
            0
        }
        val results = if (android.os.Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, flags)
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return results.associate { info ->
            android.content.ComponentName(info.activityInfo.packageName, info.activityInfo.name) to
                (info.loadLabel(pm).toString())
        }
    }
}
