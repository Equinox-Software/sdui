package sdui_frontend.mvvm

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * The typed input of one page request: everything the client sent along
 * (form fields it carried, navigation payloads, capability results), keyed
 * by component id.
 *
 * This is the backend counterpart of the client's `PageValue`: ViewModels
 * read it through [string]/[int]/[has] instead of reaching into raw JSON
 * (`data["x"]?.jsonPrimitive?.content`) all over the routing layer, and the
 * interpretation of each key lives in exactly one place - the ViewModel that
 * consumes it.
 */
class PageInput(
    /** The raw values, for the rare cases that genuinely need the JSON. */
    val values: Map<String, JsonElement> = emptyMap(),
) {

    /** True when the client sent [key] at all - how button "intents" are encoded. */
    fun has(key: String): Boolean = key in values

    operator fun contains(key: String): Boolean = has(key)

    fun raw(key: String): JsonElement? = values[key]

    /** The value of [key] as text, or null when it was not sent. Numbers/booleans use their JSON spelling. */
    fun stringOrNull(key: String): String? =
        (values[key] as? JsonPrimitive)?.content

    /** The value of [key] as text, or [default] when it was not sent. */
    fun string(key: String, default: String = ""): String = stringOrNull(key) ?: default

    /** The value of [key] as a (possibly blank-trimmed) non-blank string, or null. */
    fun stringOrBlank(key: String): String? = stringOrNull(key)?.takeIf { it.isNotBlank() }

    /** The value of [key] parsed as an integer (`"3"`, `"3.0"` and `3` all work - sliders send floats). */
    fun intOrNull(key: String): Int? = stringOrNull(key)?.toDoubleOrNull()?.toInt()

    /** [intOrNull], or [default] when the key is missing or not a number. */
    fun int(key: String, default: Int = 0): Int = intOrNull(key) ?: default

    /** The value of [key] as a decimal number (meter quantities like "2.5" or "2,5"). */
    fun doubleOrNull(key: String): Double? = stringOrNull(key)?.replace(",", ".")?.toDoubleOrNull()

    /** [doubleOrNull], or [default] when the key is missing or not a number. */
    fun double(key: String, default: Double = 0.0): Double = doubleOrNull(key) ?: default

    /** True when [key] was sent as `"1"` - the encoding the DSL uses for toggle-style payloads. */
    fun isOne(key: String): Boolean = stringOrNull(key) == "1"

    override fun toString(): String = "PageInput$values"

    companion object {
        val Empty = PageInput()

        /**
         * Builds an input from typed code values (used by the page-function
         * adapters and in tests). Null values are skipped, exactly like a
         * key the client never sent.
         */
        fun of(vararg pairs: Pair<String, Any?>): PageInput = PageInput(
            pairs.mapNotNull { (key, value) ->
                when (value) {
                    null -> null
                    is JsonElement -> key to value
                    is String -> key to JsonPrimitive(value)
                    is Int -> key to JsonPrimitive(value)
                    is Long -> key to JsonPrimitive(value)
                    is Boolean -> key to JsonPrimitive(value)
                    is Double -> key to JsonPrimitive(value)
                    else -> null
                }
            }.toMap(),
        )
    }
}
