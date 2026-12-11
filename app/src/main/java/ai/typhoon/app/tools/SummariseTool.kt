package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/**
 * Extractive summarisation that works with zero network. When the cloud model
 * is available it usually does better, so the tool description nudges the model
 * to prefer its own summarisation and use this for long, local texts.
 */
class SummariseTool @Inject constructor() : TyphoonTool {
    override val name = "summarise_text"
    override val description =
        "Summarise a long piece of text locally, without sending it anywhere. Useful for articles, transcripts or long notes."
    override val parameters = Schemas.obj(
        required = listOf("text"),
        properties = mapOf(
            "text" to Schemas.string("The text to summarise"),
            "sentences" to Schemas.integer("Target sentence count (default 4, max 10)"),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val text = args.requireString("text")
        if (text.length < 80) {
            return ToolOutcome(true, text, display = text)
        }
        val count = (args.int("sentences") ?: 4).coerceIn(1, 10)
        val summary = TextUtils.extractiveSummary(text, count)
        val ratio = (text.length - summary.length).coerceAtLeast(0) * 100 / text.length

        return ToolOutcome(
            ok = true,
            speech = summary,
            display = "📄 **Summary**\n\n$summary\n\n_Trimmed $ratio% of the original._",
            data = mapOf("summary" to summary),
        )
    }
}
