package ai.typhoon.app.plugin

import ai.typhoon.app.ai.ToolSpec
import ai.typhoon.app.core.model.ToolOutcome
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The unit of extension in Typhoon.
 *
 * A tool is self-contained: it declares its JSON schema, decides when it can
 * run locally (fast path), and executes from validated arguments. A future
 * plugin package only needs to implement this interface and be registered.
 */
interface TyphoonTool {
    /** Stable machine name used by the model, e.g. "set_timer". */
    val name: String

    /** One-line description shown to the model. */
    val description: String

    /** JSON Schema (type/object/properties/required). */
    val parameters: JsonObject

    /** Categories this tool touches; used to demand consent + permission. */
    val capabilities: Set<ToolCapability> get() = emptySet()

    /** True when the tool works with no network and no model. */
    val runsOffline: Boolean get() = true

    /** Whether the model may call this tool without the user restating intent. */
    val sideEffecting: Boolean get() = false

    suspend fun execute(args: Args): ToolOutcome

    fun spec(): ToolSpec = ToolSpec(name, description, parameters)

    /** Typed, forgiving accessor over the model's JSON arguments. */
    class Args(private val json: JsonObject) {
        fun string(key: String): String? = json[key]?.safeString()?.takeIf { it.isNotBlank() }
        fun int(key: String): Int? = json[key]?.safeString()?.toIntOrNull()
        fun long(key: String): Long? = json[key]?.safeString()?.toLongOrNull()
        fun double(key: String): Double? = json[key]?.safeString()?.toDoubleOrNull()
        fun bool(key: String, default: Boolean = false): Boolean =
            when (json[key]?.safeString()?.lowercase()) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> default
            }

        fun requireString(key: String): String =
            string(key) ?: throw IllegalArgumentException("Missing required argument '$key'")

        fun raw(): JsonObject = json

        private fun kotlinx.serialization.json.JsonElement.safeString(): String? = try {
            jsonPrimitive.content
        } catch (_: Exception) {
            null
        }

        companion object {
            val EMPTY = Args(JsonObject(emptyMap()))
            fun of(jsonString: String): Args =
                Args(runCatching { kotlinx.serialization.json.Json.parseToJsonElement(jsonString).jsonObject }
                    .getOrElse { JsonObject(emptyMap()) })
        }
    }
}

enum class ToolCapability {
    PHONE, SMS, CONTACTS, CALENDAR, NOTIFICATIONS, LOCATION, CAMERA, STORAGE, DEVICE_CONTROL, SMART_HOME, NETWORK,
}
