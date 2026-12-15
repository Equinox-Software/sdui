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

/** Show a short toast/snackbar when this action runs. */
fun CAction.toast(message: String) {
    toast = message
}

/**
 * Ask for confirmation first. [onConfirm] describes what runs after the user
 * taps confirm - usually the navigation/download of the same action chain.
 *
 * [content] builds the dialog body as a normal SDUI tree (rows, dropdowns,
 * inputs...): its widgets share the page data, so values chosen inside the
 * dialog are available to [onConfirm] (carry them there).
 */
fun CAction.dialog(
    title: String,
    message: String? = null,
    confirmText: String = "OK",
    cancelText: String = "Cancel",
    content: (UiScope.() -> Unit)? = null,
    onConfirm: CAction.() -> Unit = {},
) {
    val body = content?.let { build ->
        val ids = IdGenerator()
        val root = sdui_frontend.ui.component.AppComponent(
            id = ids.next("dialog"),
            type = sdui_frontend.ui.type.ComponentType.VERTICAL,
            style = sdui_frontend.ui.style.CStyle().apply { spacing = 8 },
        )
        UiScope(root, ids).build()
        root
    }
    dialog = sdui_frontend.ui.action.DialogSpec(
        title = title,
        message = message,
        confirmText = confirmText,
        cancelText = cancelText,
        confirm = CAction().apply(onConfirm),
        content = body,
    )
}

/** Slide up a bottom sheet with optional text and a primary action. */
fun CAction.bottomSheet(
    title: String? = null,
    message: String? = null,
    confirmText: String? = null,
    onConfirm: CAction.() -> Unit = {},
) {
    bottomSheet = sdui_frontend.ui.action.BottomSheetSpec(
        title = title,
        message = message,
        confirmText = confirmText,
        confirm = CAction().apply(onConfirm),
    )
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
