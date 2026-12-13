package sdui_frontend.ui.component

import kotlinx.serialization.Serializable

/**
 * Declarative client-side validation for an input component. The client shows
 * [message] (or a built-in text) when the entered value violates a rule; the
 * server always re-validates, this is purely for fast feedback.
 */
@Serializable
data class Validation(
    val required: Boolean = false,
    val minLength: Int? = null,
    val maxLength: Int? = null,
    /** Regex the value must match fully. */
    val pattern: String? = null,
    val min: Double? = null,
    val max: Double? = null,
    /** Shown instead of the built-in message when a rule fails. */
    val message: String? = null,
)
