package ai.typhoon.app.tools

import ai.typhoon.app.core.model.MemoryCategory
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.data.MemoryRepository
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/**
 * Explicit memory writes. The model may only store a fact the user actually
 * stated and asked to keep — the description says so, and the repository
 * refuses when consent is off.
 */
class MemoryTool @Inject constructor(
    private val memories: MemoryRepository,
) : TyphoonTool {
    override val name = "remember_fact"
    override val description =
        "Save a stable fact about the user (name, preferences, routines) that they have explicitly asked you to remember. Never use this for secrets, financial data or health records."
    override val parameters = Schemas.obj(
        required = listOf("fact"),
        properties = mapOf(
            "fact" to Schemas.string("The fact, phrased as a short statement"),
            "category" to Schemas.string(
                "Category",
                enum = listOf("profile", "preference", "routine", "contact", "general"),
                required = false,
            ),
        ),
    )
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome {
        val fact = args.requireString("fact")
        val category = runCatching {
            MemoryCategory.valueOf(args.string("category")?.uppercase() ?: "GENERAL")
        }.getOrDefault(MemoryCategory.GENERAL)

        val saved = memories.remember(fact, category, source = "user")
            ?: return ToolOutcome(
                ok = false,
                speech = "Memory is switched off right now, so I haven't saved that.",
                display = "Memory is off. Enable it in Settings → Privacy & memory.",
            )

        return ToolOutcome(
            ok = true,
            speech = "I'll remember that.",
            display = "🧠 Remembered: ${saved.content}",
        )
    }
}
