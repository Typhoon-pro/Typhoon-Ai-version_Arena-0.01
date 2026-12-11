package ai.typhoon.app.plugin

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Small DSL for the JSON-Schema fragments every tool declares. */
object Schemas {

    fun string(description: String, enum: List<String>? = null, required: Boolean = true): JsonObject =
        buildJsonObject {
            put("type", "string")
            put("description", description)
            if (enum != null) {
                putJsonArray("enum") { enum.forEach { add(it) } }
            }
            // Optionality is expressed in the parent's `required` array; we
            // avoid vendor-specific keywords so any provider accepts the schema.
        }

    fun number(description: String): JsonObject = buildJsonObject {
        put("type", "number")
        put("description", description)
    }

    fun integer(description: String): JsonObject = buildJsonObject {
        put("type", "integer")
        put("description", description)
    }

    fun boolean(description: String): JsonObject = buildJsonObject {
        put("type", "boolean")
        put("description", description)
    }

    fun obj(
        required: List<String>,
        properties: Map<String, JsonObject>,
    ): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            properties.forEach { (key, schema) -> put(key, schema) }
        }
        putJsonArray("required") { required.forEach { add(it) } }
    }
}
