package sdui_frontend.ui.action

import kotlinx.serialization.Serializable
import sdui_frontend.ui.capability.CapabilityRequest

@Serializable
data class CAction(
    var click: String? = null,
    var navigate: String? = null,
    var select: String? = null,
    var keys: List<String>? = null,
    /** Values merged into the page data sent with a navigation request. */
    var payload: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap(),
    var request: CapabilityRequest? = null,
    /** Route the client should fetch and save as a file. */
    var download: String? = null,
    /** Show this confirmation dialog first; the other fields run on confirm. */
    var dialog: DialogSpec? = null,
    /** Show a short toast/snackbar with this text. */
    var toast: String? = null,
    /** Show a bottom sheet with this content. */
    var bottomSheet: BottomSheetSpec? = null,
) {
    fun click(destination: String) {
        click = destination
    }

    fun select(destination: String) {
        select = destination
    }

    fun requestCapability(request: CapabilityRequest) {
        this.request = request
    }
}
