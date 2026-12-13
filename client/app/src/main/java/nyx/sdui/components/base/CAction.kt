package nyx.sdui.components.base

import kotlinx.serialization.Serializable
import nyx.sdui.hardware.CapabilityRequest

@Serializable
data class CAction(
    val click: String? = null,
    val navigate: String? = null,
    val select: String? = null,
    val keys: List<String>? = null,
    val request: CapabilityRequest? = null,
)
