package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import java.net.URLEncoder
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Web search without a paid search API: resolve the query through DuckDuckGo's
 * HTML endpoint (no API key, no tracking cookie), extract result titles and
 * snippets, and summarise them extractively.
 *
 * When parsing yields nothing (markup change, blocked request), the tool still
 * opens the search in the browser so the user is never stuck.
 */
class WebTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "web_search"
    override val description =
        "Search the web for current information, news or facts, and return a short summary."
    override val parameters = Schemas.obj(
        required = listOf("query"),
        properties = mapOf(
            "query" to Schemas.string("The search query"),
            "open_browser" to Schemas.boolean("Also open results in the browser"),
        ),
    )
    override val capabilities = setOf(ToolCapability.NETWORK)
    override val runsOffline = false

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun execute(args: Args): ToolOutcome {
        val query = args.requireString("query").trim()
        if (query.isBlank()) return ToolOutcome(false, "What should I search for?")

        val results = withContext(Dispatchers.IO) { fetchResults(query) }
        if (results.isEmpty()) {
            return openInBrowser(query)
        }

        val combined = results.joinToString(". ") { "${it.title}. ${it.snippet}" }
        val summary = TextUtils.extractiveSummary(combined, maxSentences = 4)
        val sources = results.take(3).joinToString("\n") { r -> "• [${TextUtils.truncate(r.title, 70)}](${r.url})" }

        return ToolOutcome(
            ok = true,
            speech = summary.ifBlank { "Here's what I found." },
            display = "🔎 **$query**\n\n$summary\n\n$sources",
            data = mapOf("results" to results.size.toString()),
        )
    }

    private data class SearchResult(val title: String, val snippet: String, val url: String)

    private fun fetchResults(query: String): List<SearchResult> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val request = Request.Builder()
                .url("https://html.duckduckgo.com/html/?q=$encoded")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) TyphoonAssistant/1.0")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val html = response.body?.string().orEmpty()
                parseResults(html)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseResults(html: String): List<SearchResult> {
        val blockRe = Regex("""<a[^>]+class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val snippetRe = Regex("""<a[^>]+class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val titles = blockRe.findAll(html).take(6).toList()
        val snippets = snippetRe.findAll(html).take(6).map { stripHtml(it.groupValues[1]) }.toList()

        return titles.mapIndexed { index, match ->
            SearchResult(
                title = stripHtml(match.groupValues[2]),
                snippet = snippets.getOrElse(index) { "" },
                url = decodeDuckDuckGoUrl(match.groupValues[1]),
            )
        }.filter { it.title.isNotBlank() }
    }

    private fun decodeDuckDuckGoUrl(raw: String): String {
        // DuckDuckGo wraps links as //duckduckgo.com/l/?uddg=<encoded>
        val encoded = Regex("""uddg=([^&]+)""").find(raw)?.groupValues?.get(1) ?: return raw
        return runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(raw)
    }

    private fun stripHtml(input: String): String =
        input.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun openInBrowser(query: String): ToolOutcome {
        val encoded = URLEncoder.encode(query, "UTF-8")
        context.startActivity(
            Intent(Intent.ACTION_VIEW, "https://duckduckgo.com/?q=$encoded".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return ToolOutcome(
            ok = true,
            speech = "I've opened a web search for you.",
            display = "🌐 Search opened for **$query**",
        )
    }
}
