package nyx.sdui.state

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * A typed value entered on the current page: form fields, toggles, sliders,
 * dropdowns, signatures and capability results.
 *
 * The wire format is JSON, but inside the app every value keeps its type -
 * no `Map<String, Any>` - so sending it back to the server (and reading it in
 * visibility rules or bound widgets) is explicit and lossless.
 */
sealed interface PageValue {

    /** The string form widgets and visibility conditions compare against. */
    fun asString(): String

    /** The JSON form sent back to the server. */
    fun toJson(): JsonElement

    data class Text(val value: String) : PageValue {
        override fun asString(): String = value
        override fun toJson(): JsonElement = JsonPrimitive(value)
    }

    data class Number(val value: Double) : PageValue {
        override fun asString(): String =
            if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

        override fun toJson(): JsonElement = JsonPrimitive(value)
    }

    data class Flag(val value: Boolean) : PageValue {
        override fun asString(): String = value.toString()
        override fun toJson(): JsonElement = JsonPrimitive(value)
    }

    /** Any other JSON the server sent (objects, arrays, nulls). */
    data class Raw(val value: JsonElement) : PageValue {
        override fun asString(): String =
            if (value is JsonPrimitive) value.content else value.toString()

        override fun toJson(): JsonElement = value
    }

    companion object {
        /** Converts a value produced in code (e.g. a capability result); null when unsupported. */
        fun from(value: Any): PageValue? = when (value) {
            is PageValue -> value
            is String -> Text(value)
            is Boolean -> Flag(value)
            is Int -> Number(value.toDouble())
            is Long -> Number(value.toDouble())
            is Float -> Number(value.toDouble())
            is Double -> Number(value)
            is JsonElement -> Raw(value)
            else -> null
        }

        /** Reads a value received from the server, keeping string/number/boolean types. */
        fun fromJson(element: JsonElement): PageValue = when (element) {
            is JsonNull -> Text("")
            is JsonPrimitive -> when {
                element.isString -> Text(element.content)
                element.content == "true" || element.content == "false" -> Flag(element.content == "true")
                element.doubleOrNull != null -> Number(element.content.toDouble())
                else -> Text(element.content)
            }

            else -> Raw(element)
        }
    }
}
