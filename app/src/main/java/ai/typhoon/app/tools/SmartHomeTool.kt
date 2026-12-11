package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Smart-home control through user-supplied webhooks.
 *
 * Rather than embedding vendor credentials or reverse-engineering hubs, the
 * user registers hook URLs (Home Assistant, Homey, IFTTT, Node-RED) in Settings,
 * and Typhoon forwards a small, well-defined JSON payload after explicit
 * consent. This keeps the app provider-neutral and keeps secrets on-device.
 *
 * Payload: {"device":"...","action":"...","value":...,"source":"typhoon"}
 */
class SmartHomeTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val secureKeyStore: ai.typhoon.app.security.SecureKeyStore,
) : TyphoonTool {
    override val name = "control_smart_home"
    override val description =
        "Control a smart-home device through the webhook the user configured (lights, plugs, thermostat, scenes)."
    override val parameters = Schemas.obj(
        required = listOf("device", "action"),
        properties = mapOf(
            "device" to Schemas.string("Device or scene name, e.g. 'living room lights'"),
            "action" to Schemas.string("turn_on, turn_off, toggle, set_brightness, set_temperature, activate"),
            "value" to Schemas.number("Optional value, e.g. brightness 0-100 or temperature in Celsius"),
        ),
    )
    override val capabilities = setOf(ToolCapability.SMART_HOME)
    override val runsOffline = false
    override val sideEffecting = true

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun execute(args: Args): ToolOutcome = withContext(Dispatchers.IO) {
        val device = args.requireString("device")
        val action = args.requireString("action").lowercase()

        val hook = secureKeyStore.get(HOOK_ALIAS)
        if (hook.isNullOrBlank()) {
            return@withContext ToolOutcome(
                ok = false,
                speech = "No smart-home hub is connected yet. You can add your webhook in settings.",
                display = "No smart-home webhook configured. Add one in Settings → Smart home.",
            )
        }
        if (!hook.startsWith("https://")) {
            return@withContext ToolOutcome(false, "The smart-home webhook must use HTTPS.")
        }

        val value = args.double("value")
        val payload = buildString {
            append("{\"device\":\"").append(device.replace("\"", "'")).append("\",")
            append("\"action\":\"").append(action.replace("\"", "'")).append("\",")
            if (value != null) append("\"value\":").append(value).append(',')
            append("\"source\":\"typhoon\"}")
        }

        val request = Request.Builder()
            .url(hook)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        runCatching {
            http.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    ToolOutcome(
                        ok = true,
                        speech = "${device.replaceFirstChar { it.uppercase() }} — ${action.replace('_', ' ')}.",
                        display = "🏠 **$device** · ${action.replace('_', ' ')}" + (value?.let { " ($it)" } ?: ""),
                    )
                } else {
                    ToolOutcome(false, "The hub responded with ${response.code}.")
                }
            }
        }.getOrElse { error ->
            ToolOutcome(false, "I couldn't reach your smart-home hub: ${error.message}")
        }
    }

    companion object {
        const val HOOK_ALIAS = "smart_home_webhook"
    }
}
