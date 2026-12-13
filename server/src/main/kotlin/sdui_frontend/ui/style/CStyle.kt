package sdui_frontend.ui.style

import kotlinx.serialization.Serializable

@Serializable
data class CStyle(
    var padding: List<Int>? = null,
    var color: Long? = null,
    var width: Int? = null,
    var height: Int? = null,
    /** Text size in sp (TEXT components). */
    var fontSize: Int? = null,
    /** Bold text (TEXT components). */
    var bold: Boolean? = null,
    /** Corner radius in dp for backgrounds/buttons/images. */
    var corner: Int? = null,
    /** Gap in dp between children (layout components). */
    var spacing: Int? = null,
    /** Share of the remaining space along the parent layout's main axis (ROW/COLUMN children). */
    var weight: Float? = null,
    /** Center children inside a BOX (icon tiles, avatars). */
    var center: Boolean? = null,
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
