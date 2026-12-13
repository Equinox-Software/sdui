package sdui_frontend.ui.style

import kotlinx.serialization.Serializable

@Serializable
data class CStyle(
    var padding: List<Int>? = null,
    var color: Long? = null,
    var width: Int? = null,
    var height: Int? = null,
) {
    fun padding(all: Int) {
        padding = List(4) { all }
    }

    fun padding(vertical: Int = 0, horizontal: Int = 0) {
        padding = listOf(vertical, horizontal, vertical, horizontal)
    }

    fun padding(start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0) {
        padding = listOf(start, top, end, bottom)
    }
}

/** Sentinel for "fill the available space". */
const val FILL = -1
