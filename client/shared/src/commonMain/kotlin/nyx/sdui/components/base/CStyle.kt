package nyx.sdui.components.base

import kotlinx.serialization.Serializable

@Serializable
data class CStyle(
    var padding: List<Int>? = null,
    var color: Long? = null,
    var width: Int? = null,
    var height: Int? = null,
)

/** Sentinel for "fill the available space". */
const val FILL = -1
