package nyx.sdui.state

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.serialization.json.JsonElement

/**
 * The page's form state: every value entered in a widget or returned by a
 * capability, keyed by component id.
 *
 * Backed by a Compose snapshot map, so widgets bound to a key update live;
 * [snapshot] turns the selected keys into the typed JSON body of the next
 * server request.
 */
class PageDataStore {

    private val values = mutableStateMapOf<String, PageValue>()

    operator fun get(key: String): PageValue? = values[key]

    /** String form of [key] - what widgets and visibility rules compare. */
    fun string(key: String): String? = values[key]?.asString()

    fun put(key: String, value: PageValue) {
        values[key] = value
    }

    fun put(key: String, value: String) = put(key, PageValue.Text(value))

    /** Stores a code-produced value; silently ignores types the protocol can't carry. */
    fun put(key: String, value: Any) {
        PageValue.from(value)?.let { put(key, it) }
    }

    fun entries(): Map<String, PageValue> = values.toMap()

    /** The request body for [keys] (all keys when null), already typed as JSON. */
    fun snapshot(keys: Set<String>? = null): Map<String, JsonElement> {
        val current = values
        return buildMap {
            current.forEach { (key, value) ->
                if (keys == null || key in keys) put(key, value.toJson())
            }
        }
    }

    fun clear() {
        values.clear()
    }
}
