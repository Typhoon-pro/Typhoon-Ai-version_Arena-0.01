package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import ai.typhoon.app.security.AuditLogger
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import androidx.core.net.toUri
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Sends an SMS only with an explicit confirmation flag.
 *
 * When SEND_SMS is not granted we hand off to the user's messaging app with the
 * recipient and body pre-filled — the message is the user's to send, not ours.
 * Either way the action is written to the audit log (number redacted).
 */
class SmsTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audit: AuditLogger,
) : TyphoonTool {
    override val name = "send_sms"
    override val description =
        "Send a text message. Requires explicit user confirmation: pass confirm=true only after they approve the recipient and the exact message."
    override val parameters = Schemas.obj(
        required = listOf("number", "message"),
        properties = mapOf(
            "number" to Schemas.string("Recipient phone number"),
            "message" to Schemas.string("Exact message body"),
            "recipient_name" to Schemas.string("Recipient's name for the confirmation", required = false),
            "confirm" to Schemas.boolean("True only after the user confirms"),
        ),
    )
    override val capabilities = setOf(ToolCapability.SMS)
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome {
        val number = args.requireString("number").filter { it.isDigit() || it == '+' }
        val message = args.requireString("message")
        if (number.length < 5) return ToolOutcome(false, "That doesn't look like a valid phone number.")
        if (message.isBlank()) return ToolOutcome(false, "The message is empty.")
        if (message.length > 1600) return ToolOutcome(false, "That message is too long for a text.")

        val recipient = args.string("recipient_name") ?: number
        if (!args.bool("confirm")) {
            return ToolOutcome(
                ok = false,
                speech = "Should I send this to $recipient: $message?",
                display = "✉️ Confirm SMS to **$recipient**\n\n$message",
                data = mapOf("requiresConfirmation" to "true"),
            )
        }

        return try {
            if (ai.typhoon.app.security.Permissions.isGranted(context, android.Manifest.permission.SEND_SMS)) {
                val manager = context.getSystemService(SmsManager::class.java)
                manager.sendTextMessage(number, null, message, null, null)
                audit.log("sms.sent", number)
                ToolOutcome(true, "Sent to $recipient.")
            } else {
                val intent = Intent(Intent.ACTION_SENDTO, "smsto:$number".toUri()).apply {
                    putExtra("sms_body", message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                audit.log("sms.draft_opened", number)
                ToolOutcome(
                    ok = true,
                    speech = "I've drafted the message — review it and send when you're ready.",
                    display = "✉️ Draft ready for **$recipient**",
                )
            }
        } catch (e: Exception) {
            ToolOutcome(false, "I couldn't send that message: ${e.message}")
        }
    }
}
