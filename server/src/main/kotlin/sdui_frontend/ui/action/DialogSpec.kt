package sdui_frontend.ui.action

import kotlinx.serialization.Serializable
import sdui_frontend.ui.component.AppComponent

/** A confirmation dialog the client shows before running [confirm]. */
@Serializable
data class DialogSpec(
    val title: String,
    val message: String? = null,
    val confirmText: String = "OK",
    val cancelText: String = "Cancel",
    /** Action run when the user confirms; null just closes the dialog. */
    val confirm: CAction? = null,
    /** Rich body (inputs, rows, dropdowns...) rendered inside the dialog. */
    val content: AppComponent? = null,
)

/** A bottom sheet the client slides up, with an optional primary action. */
@Serializable
data class BottomSheetSpec(
    val title: String? = null,
    val message: String? = null,
    val confirmText: String? = null,
    val confirm: CAction? = null,
)
