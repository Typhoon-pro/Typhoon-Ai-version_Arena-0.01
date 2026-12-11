package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.vision.DocumentInsights
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/**
 * Summarises text that was already extracted on-device from a document.
 * Keeping extraction and summarisation separate means the raw file never has
 * to be uploaded: only the (usually much smaller) text is passed along.
 */
class DocumentTool @Inject constructor() : TyphoonTool {
    override val name = "read_document"
    override val description =
        "Work with text extracted from a document the user shared: summarise it, find key points, or answer a question from it."
    override val parameters = Schemas.obj(
        required = listOf("text"),
        properties = mapOf(
            "text" to Schemas.string("Extracted document text"),
            "question" to Schemas.string("Optional question to answer from the document", required = false),
            "mode" to Schemas.string(
                "What to produce",
                enum = listOf("summary", "key_points", "answer"),
                required = false,
            ),
            "filename" to Schemas.string("Original file name, for the reply", required = false),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val text = args.requireString("text")
        val mode = args.string("mode") ?: if (args.string("question") != null) "answer" else "summary"
        val filename = args.string("filename") ?: "the document"
        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }

        return when (mode) {
            "key_points" -> {
                val points = DocumentInsights.keyPoints(text, 6)
                    .joinToString("\n") { "• ${TextUtils.truncate(it, 180)}" }
                ToolOutcome(
                    ok = true,
                    speech = "Here are the key points from $filename.",
                    display = "📄 **Key points — $filename**\n\n$points",
                    data = mapOf("words" to wordCount.toString()),
                )
            }
            "answer" -> {
                val question = args.string("question")
                    ?: return ToolOutcome(false, "What would you like to know from the document?")
                val relevant = DocumentInsights.bestPassage(text, question)
                ToolOutcome(
                    ok = true,
                    speech = if (relevant.isBlank()) "I couldn't find that in the document." else relevant,
                    display = "📄 **From $filename**\n\n${relevant.ifBlank { "No matching passage." }}",
                )
            }
            else -> {
                val summary = TextUtils.extractiveSummary(text, 6)
                ToolOutcome(
                    ok = true,
                    speech = summary,
                    display = "📄 **Summary — $filename**\n\n$summary\n\n_$wordCount words processed on-device._",
                )
            }
        }
    }

}
