package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.provider.ContactsContract
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Resolves a spoken name to a phone number using the Contacts provider.
 * Read-only; results are matched by display name with prefix preference.
 */
class ContactsTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "find_contact"
    override val description =
        "Look up a contact's phone number by name, so it can be used for a call or message."
    override val parameters = Schemas.obj(
        required = listOf("name"),
        properties = mapOf("name" to Schemas.string("The contact's name, e.g. 'Mum' or 'Achieng'")),
    )
    override val capabilities = setOf(ToolCapability.CONTACTS)

    override suspend fun execute(args: Args): ToolOutcome {
        val name = args.requireString("name").trim()
        if (!ai.typhoon.app.security.Permissions.isGranted(context, android.Manifest.permission.READ_CONTACTS)) {
            return ToolOutcome(false, "I need contacts permission to look people up.", display = "Contacts permission not granted.")
        }

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val matches = mutableListOf<Pair<String, String>>()

        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                arrayOf("%$name%"),
                null,
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && matches.size < 25) {
                    matches.add(cursor.getString(nameIdx) to cursor.getString(numberIdx))
                }
            }
        }

        if (matches.isEmpty()) {
            return ToolOutcome(false, "I couldn't find anyone called $name.")
        }

        val exact = matches.firstOrNull { it.first.equals(name, ignoreCase = true) }
        val chosen = exact ?: matches.first()
        val others = matches.filter { it != chosen }.map { it.first }.distinct().take(3)

        return ToolOutcome(
            ok = true,
            speech = if (others.isEmpty()) {
                "${chosen.first}: ${chosen.second}."
            } else {
                "${chosen.first} matches. The number is ${chosen.second}. I also found ${others.joinToString(" and ")}."
            },
            display = buildString {
                appendLine("👤 **${chosen.first}** · ${chosen.second}")
                if (others.isNotEmpty()) appendLine("Other matches: ${others.joinToString(", ")}")
            }.trim(),
            data = mapOf("name" to chosen.first, "number" to chosen.second),
        )
    }
}
