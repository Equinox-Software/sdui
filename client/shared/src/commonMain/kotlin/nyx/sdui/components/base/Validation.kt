package nyx.sdui.components.base

import kotlinx.serialization.Serializable

/** Declarative client-side validation for an input component (mirrors the server model). */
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
) {
    internal val compiledPattern: Regex? by lazy { pattern?.let(::Regex) }
}

/**
 * The validation failure for [value], or null when it passes. Empty optional
 * values pass; [Validation.message] wins over the built-in wording.
 */
fun Validation.errorFor(value: String): String? {
    if (value.isBlank()) return if (required) message ?: "Required" else null
    minLength?.let { if (value.length < it) return message ?: "At least $it characters" }
    maxLength?.let { if (value.length > it) return message ?: "At most $it characters" }
    pattern?.let { if (!compiledPattern!!.matches(value)) return message ?: "Invalid format" }
    if (min != null || max != null) {
        val number = value.toDoubleOrNull() ?: return message ?: "Not a number"
        min?.let { if (number < it) return message ?: "Must be at least $it" }
        max?.let { if (number > it) return message ?: "Must be at most $it" }
    }
    return null
}
