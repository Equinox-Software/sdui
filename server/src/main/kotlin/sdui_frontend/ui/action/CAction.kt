package sdui_frontend.ui.action

import kotlinx.serialization.Serializable
import sdui_frontend.ui.capability.CapabilityRequest

@Serializable
data class CAction(
    var click: String? = null,
    var navigate: String? = null,
    var select: String? = null,
    var keys: List<String>? = null,
    var request: CapabilityRequest? = null,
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
