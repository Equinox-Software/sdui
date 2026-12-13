package nyx.sdui.components.base

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import nyx.sdui.hardware.CapabilityRequest

@Serializable
data class CAction(
    val click: String? = null,
    val navigate: String? = null,
    val select: String? = null,
    val keys: List<String>? = null,
    /** Values merged into the page data sent with the navigation request. */
    val payload: Map<String, JsonElement> = emptyMap(),
    val request: CapabilityRequest? = null,
)
