package me.rerere.rikkahub.data.ai.uiscript

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

internal object RisuLuaJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(value: Any?): String = json.encodeToString(JsonElement.serializer(), toJson(value))

    fun decode(text: String): Any? = fromJson(json.parseToJsonElement(text))

    private fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(value)
        is Number -> numberJson(value)
        is String -> JsonPrimitive(value)
        is Map<*, *> -> asArray(value)?.let { JsonArray(it.map(::toJson)) } ?: JsonObject(
            value.entries.associate { (k, v) -> (k?.toString() ?: "null") to toJson(v) }
        )
        is Collection<*> -> JsonArray(value.map(::toJson))
        is Array<*> -> JsonArray(value.map(::toJson))
        else -> JsonPrimitive(value.toString())
    }

    private fun numberJson(value: Number): JsonPrimitive {
        val d = value.toDouble()
        return if (!d.isNaN() && !d.isInfinite() && d == Math.floor(d) && Math.abs(d) < 1e15) {
            JsonPrimitive(d.toLong())
        } else {
            JsonPrimitive(d)
        }
    }

    private fun asArray(map: Map<*, *>): List<Any?>? {
        if (map.isEmpty()) return null
        var size = 0
        for (key in map.keys) {
            val d = (key as? Number)?.toDouble() ?: return null
            val index = d.toInt()
            if (index.toDouble() != d || index < 1) return null
            if (index > size) size = index
        }
        val items = arrayOfNulls<Any?>(size)
        for ((key, value) in map) {
            val index = (key as Number).toInt()
            if (items[index - 1] != null) return null
            items[index - 1] = value
        }
        return items.toList()
    }

    private fun fromJson(element: JsonElement): Any? = when (element) {
        is JsonNull -> null
        is JsonObject -> element.entries.associateTo(LinkedHashMap()) { (k, v) -> k to fromJson(v) }
        is JsonArray -> element.map(::fromJson)
        is JsonPrimitive -> when {
            element.isString -> element.content
            element.booleanOrNull != null -> element.booleanOrNull
            element.doubleOrNull != null -> element.doubleOrNull
            else -> element.content
        }
    }
}
