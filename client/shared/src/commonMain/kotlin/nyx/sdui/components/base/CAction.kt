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
    /** Route to fetch and save as a file (the response carries the file). */
    val download: String? = null,
    /** Show this confirmation dialog first; the other fields run on confirm. */
    val dialog: DialogSpec? = null,
    /** Show a short toast/snackbar with this text. */
    val toast: String? = null,
    /** Show a bottom sheet with this content. */
    val bottomSheet: BottomSheetSpec? = null,
)

/** A confirmation dialog shown before its [confirm] action runs. */
@Serializable
data class DialogSpec(
    val title: String,
    val message: String? = null,
    val confirmText: String = "OK",
    val cancelText: String = "Cancel",
    val confirm: CAction? = null,
    /** Rich body (inputs, rows, dropdowns...) rendered inside the dialog. */
    val content: Component? = null,
)

/** A bottom sheet shown by the client. */
@Serializable
data class BottomSheetSpec(
    val title: String? = null,
    val message: String? = null,
    val confirmText: String? = null,
    val confirm: CAction? = null,
)
