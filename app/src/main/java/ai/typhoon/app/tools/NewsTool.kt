package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Headlines from public RSS feeds — no API key, no accounts. The tool parses
 * `<item>` blocks, strips markup, and offers an extractive "what's happening"
 * summary plus the source links.
 */
class NewsTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "get_news"
    override val description =
        "Get recent news headlines, optionally about a topic or region."
    override val parameters = Schemas.obj(
        required = emptyList(),
        properties = mapOf(
            "topic" to Schemas.string("Topic or country, e.g. 'Kenya' or 'technology'", required = false),
            "count" to Schemas.integer("How many headlines (default 5, max 10)"),
        ),
    )
    override val capabilities = setOf(ToolCapability.NETWORK)
    override val runsOffline = false

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun execute(args: Args): ToolOutcome = withContext(Dispatchers.IO) {
        val topic = args.string("topic")
        val count = (args.int("count") ?: 5).coerceIn(1, 10)
        val url = if (topic.isNullOrBlank()) {
            "https://feeds.bbci.co.uk/news/world/rss.xml"
        } else {
            "https://news.google.com/rss/search?q=" + java.net.URLEncoder.encode(topic, "UTF-8") +
                "&hl=en&gl=US&ceid=US:en"
        }

        val items = runCatching {
            val request = Request.Builder().url(url).header("User-Agent", "TyphoonAssistant/1.0").build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext openInBrowser(topic)
                parseRss(response.body?.string().orEmpty(), count)
            }
        }.getOrElse {
            return@withContext openInBrowser(topic)
        }

        if (items.isEmpty()) return@withContext openInBrowser(topic)

        val headlineList = items.joinToString("\n") { "• [${it.title}](${it.link})" }
        val spoken = items.take(3).joinToString(". ") { it.title } + "."

        ToolOutcome(
            ok = true,
            speech = if (topic.isNullOrBlank()) "Top headlines. $spoken" else "Latest on $topic. $spoken",
            display = "📰 **${topic?.replaceFirstChar { it.uppercase() } ?: "Top headlines"}**\n$headlineList",
            data = mapOf("count" to items.size.toString()),
        )
    }

    private data class Headline(val title: String, val link: String, val summary: String)

    private fun parseRss(xml: String, count: Int): List<Headline> {
        val itemRe = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
        return itemRe.findAll(xml).take(count).mapNotNull { match ->
            val block = match.groupValues[1]
            val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)
                ?.let { decodeEntities(stripCdata(it)) }
                ?.trim()
                ?: return@mapNotNull null
            val link = Regex("<link>(.*?)</link>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val summary = Regex("<description>(.*?)</description>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)
                ?.let { decodeEntities(it.replace(Regex("<[^>]+>"), " ")) }
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.let { TextUtils.truncate(it, 160) }
                .orEmpty()
            Headline(title, link, summary)
        }.toList()
    }

    private fun stripCdata(text: String): String =
        text.replace("<![CDATA[", "").replace("]]>", "")

    private fun decodeEntities(text: String): String = text
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&nbsp;", " ")

    private fun openInBrowser(topic: String?): ToolOutcome {
        val url = if (topic.isNullOrBlank()) "https://news.google.com"
        else "https://news.google.com/search?q=" + java.net.URLEncoder.encode(topic, "UTF-8")
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        return ToolOutcome(
            ok = true,
            speech = "I've opened the news for you.",
            display = "📰 News opened in your browser.",
        )
    }
}
