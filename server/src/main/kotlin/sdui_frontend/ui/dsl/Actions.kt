package sdui_frontend.ui.dsl

import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import sdui_frontend.ui.capability.CapabilityRequest

/** Navigation: go to another server route. */
fun CAction.navigate(destination: String) {
    navigate = destination
}

/** Navigation with data: the pairs are merged into the page data sent with the request. */
fun CAction.navigate(destination: String, vararg data: Pair<String, Any>) {
    navigate = destination
    if (data.isNotEmpty()) {
        payload = payload + data.associate { (key, value) -> key to value.toJsonElement() }
    }
}

private fun Any.toJsonElement(): JsonElement = when (this) {
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Int -> JsonPrimitive(this)
    is Long -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Double -> JsonPrimitive(this)
    else -> JsonPrimitive(toString())
}

/** Data stream: send only these page-data keys with the next request. */
fun CAction.carry(vararg keys: String) {
    this.keys = (this.keys.orEmpty() + keys).distinct()
}

/** Data stream: send every key registered in the page data so far. */
fun CAction.carryAll() {
    keys = null
}

/** Behavior: fetch the route and save the response as a file. */
fun CAction.download(route: String) {
    download = route
}

/** Behavior: ask the client to run a hardware capability. */
fun CAction.requestCapability(
    capability: Capability,
    parameters: Map<String, String> = emptyMap(),
    resultKey: String? = "capability-${capability.name.lowercase()}",
) {
    request = CapabilityRequest(
        id = capability.name.lowercase(),
        capability = capability,
        parameters = parameters,
        resultKey = resultKey,
    )
}
