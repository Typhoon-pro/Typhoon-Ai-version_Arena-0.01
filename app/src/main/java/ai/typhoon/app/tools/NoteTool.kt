package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.data.NotesRepository
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Creates, appends to, searches and lists notes. */
class NoteTool @Inject constructor(
    private val notes: NotesRepository,
) : TyphoonTool {
    override val name = "manage_notes"
    override val description =
        "Create a note, append to the most recent note, search notes, or list recent notes. Use action: create | append | search | list."
    override val parameters = Schemas.obj(
        required = listOf("action"),
        properties = mapOf(
            "action" to Schemas.string("What to do", enum = listOf("create", "append", "search", "list")),
            "title" to Schemas.string("Short title for a new note", required = false),
            "body" to Schemas.string("Note content", required = false),
            "query" to Schemas.string("Search text", required = false),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome = when (val action = args.requireString("action").lowercase()) {
        "create" -> {
            val body = args.string("body") ?: return ToolOutcome(false, "What should the note say?")
            val title = args.string("title") ?: TextUtils.truncate(body, 40)
            val note = notes.add(title, body)
            val ack = listOf("Saved.", "Noted.", "Got it — saved.").random()
            ToolOutcome(
                ok = true,
                speech = ack,
                display = "📝 **${note.title}**\n${note.body}",
                data = mapOf("id" to note.id.toString()),
            )
        }

        "append" -> {
            val body = args.string("body") ?: return ToolOutcome(false, "What should I add?")
            val note = notes.appendToLatest(body)
                ?: return ToolOutcome(false, "There are no notes yet — want me to start one?")
            ToolOutcome(true, "Added to ${note.title}.", display = "📝 **${note.title}** updated")
        }

        "search" -> {
            val query = args.string("query") ?: return ToolOutcome(false, "What should I search for?")
            val results = notes.search(query)
            if (results.isEmpty()) {
                ToolOutcome(true, "I couldn't find a note about that.", display = "No notes matched “$query”.")
            } else {
                val top = results.take(5)
                ToolOutcome(
                    ok = true,
                    speech = "I found ${results.size} note${if (results.size == 1) "" else "s"}. The latest is ${top.first().title}.",
                    display = top.joinToString("\n\n") { "📝 **${it.title}**\n${TextUtils.truncate(it.body, 200)}" },
                )
            }
        }

        "list" -> {
            val all = notes.observeAll().first()
            if (all.isEmpty()) {
                ToolOutcome(true, "You don't have any notes yet.", display = "No notes yet.")
            } else {
                ToolOutcome(
                    ok = true,
                    speech = "You have ${all.size} note${if (all.size == 1) "" else "s"}. The latest is ${all.first().title}.",
                    display = all.take(8).joinToString("\n") { "• ${it.title}" },
                )
            }
        }

        else -> ToolOutcome(false, "I don't know the note action “$action”.")
    }
}
