package nyx.sdui.components.base

import kotlinx.serialization.Serializable

@Serializable
data class CStyle(
    var padding: List<Int>? = null,
    var color: Long = 0xFF000000,
    var width: Int? = null,
    var height: Int? = null,
)

/** Sentinel for "fill the available space". */
const val FILL = -1
