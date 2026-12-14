package nyx.sdui.ui

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import nyx.sdui.components.base.Component
import nyx.sdui.network.sduiJson

/**
 * Typed access to a component's wire `data`. The payload is one JSON value
 * whose meaning depends on the component type; these helpers keep reading it
 * explicit instead of sprinkling `jsonPrimitive.content` casts through the
 * renderers and custom widgets.
 */
fun Component.stringData(): String = when (val value = data) {
    null, JsonNull -> ""
    is JsonPrimitive -> value.content
    else -> value.toString()
}

fun Component.floatData(default: Float = 0f): Float = stringData().toFloatOrNull() ?: default

fun Component.intData(default: Int = 0): Int = stringData().toDoubleOrNull()?.toInt() ?: default

fun Component.booleanData(default: Boolean = false): Boolean =
    stringData().toBooleanStrictOrNull() ?: default

/** Decodes the payload into [T] (e.g. a structured custom-component config). */
inline fun <reified T> Component.decodeData(): T? = data?.let { sduiJson.decodeFromJsonElement<T>(it) }
