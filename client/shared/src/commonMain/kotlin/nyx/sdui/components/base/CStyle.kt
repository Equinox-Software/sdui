package nyx.sdui.components.base

import kotlinx.serialization.Serializable

@Serializable
data class CStyle(
    var padding: List<Int>? = null,
    var color: Long? = null,
    var width: Int? = null,
    var height: Int? = null,
    var fontSize: Int? = null,
    var bold: Boolean? = null,
    var corner: Int? = null,
    var spacing: Int? = null,
    var weight: Float? = null,
    var center: Boolean? = null,
)

/** Sentinel for "fill the available space". */
const val FILL = -1
