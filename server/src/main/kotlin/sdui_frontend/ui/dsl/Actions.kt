package sdui_frontend.ui.dsl

import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.capability.CapabilityRequest

/** Navigation: go to another server route. */
fun CAction.navigate(destination: String) {
    navigate = destination
}

/** Data stream: send only these page-data keys with the next request. */
fun CAction.carry(vararg keys: String) {
    this.keys = (this.keys.orEmpty() + keys).distinct()
}

/** Data stream: send every key registered in the page data so far. */
fun CAction.carryAll() {
    keys = null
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
