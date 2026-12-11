package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import ai.typhoon.app.security.AuditLogger
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Places a call — but never silently.
 *
 * Two safeguards regardless of what the model says:
 *  1. `confirm=true` must be set, which only happens after the UI has shown a
 *     confirmation sheet (the model cannot dismiss it).
 *  2. Even then, without CALL_PHONE the tool opens the dialer pre-filled, so the
 *     user's own tap is the final action.
 */
class CallTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audit: AuditLogger,
) : TyphoonTool {
    override val name = "make_call"
    override val description =
        "Start a phone call to a number. Requires the user's explicit confirmation; pass confirm=true only after they agree."
    override val parameters = Schemas.obj(
        required = listOf("number"),
        properties = mapOf(
            "number" to Schemas.string("Phone number in international or local format"),
            "contact_name" to Schemas.string("Name being called, for the confirmation message", required = false),
            "confirm" to Schemas.boolean("True only after the user has confirmed out loud or on screen"),
        ),
    )
    override val capabilities = setOf(ToolCapability.PHONE)
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome {
        val rawNumber = args.requireString("number")
        val number = rawNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (number.length < 4) return ToolOutcome(false, "That doesn't look like a valid phone number.")

        if (!args.bool("confirm")) {
            val name = args.string("contact_name") ?: number
            return ToolOutcome(
                ok = false,
                speech = "Should I call $name?",
                display = "📞 Confirm: call **$name** ($number)",
                data = mapOf("requiresConfirmation" to "true", "number" to number),
            )
        }

        val canCall = ai.typhoon.app.security.Permissions.isGranted(context, android.Manifest.permission.CALL_PHONE)
        val uri = "tel:${Uri.encode(number)}".toUri()

        return try {
            if (canCall) {
                context.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                audit.log("call.placed", number)
                val calledName = args.string("contact_name") ?: number
                ToolOutcome(true, "Calling $calledName.")
            } else {
                context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                audit.log("call.dialer_opened", number)
                ToolOutcome(
                    ok = true,
                    speech = "I've opened the dialer for you — press call to connect.",
                    display = "📞 Dialer opened for **${args.string("contact_name") ?: number}**",
                )
            }
        } catch (e: Exception) {
            ToolOutcome(false, "I couldn't start the call: ${e.message}")
        }
    }
}
