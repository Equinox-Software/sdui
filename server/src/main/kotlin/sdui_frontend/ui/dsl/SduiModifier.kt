package sdui_frontend.ui.dsl

import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.style.FILL

/**
 * Style builder in the spirit of Compose's `Modifier`:
 *
 * ```
 * Column(Modifier.padding(16).fillMaxWidth().color(0xFF223344)) { ... }
 * ```
 */
class SduiModifier internal constructor(private val style: CStyle = CStyle()) {

    private var used = false

    fun padding(all: Int) = apply {
        used = true
        style.padding(all)
    }

    fun padding(vertical: Int = 0, horizontal: Int = 0) = apply {
        used = true
        style.padding(vertical, horizontal)
    }

    fun padding(start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0) = apply {
        used = true
        style.padding(start, top, end, bottom)
    }

    fun fillMaxWidth() = apply {
        used = true
        style.width = FILL
    }

    fun fillMaxHeight() = apply {
        used = true
        style.height = FILL
    }

    fun width(value: Int) = apply {
        used = true
        style.width = value
    }

    fun height(value: Int) = apply {
        used = true
        style.height = value
    }

    fun color(value: Long) = apply {
        used = true
        style.color = value
    }

    /** Text size in sp. */
    fun fontSize(value: Int) = apply {
        used = true
        style.fontSize = value
    }

    fun bold() = apply {
        used = true
        style.bold = true
    }

    /** Corner radius in dp, applied to the background color (and buttons/images). */
    fun corner(value: Int) = apply {
        used = true
        style.corner = value
    }

    /** Gap in dp between the children of a layout. */
    fun spacing(value: Int) = apply {
        used = true
        style.spacing = value
    }

    /** Share of the parent ROW/COLUMN's remaining space, e.g. to push a trailing chevron to the right edge. */
    fun weight(value: Float) = apply {
        used = true
        style.weight = value
    }

    /** Center the children inside a BOX instead of placing them at the top-start corner. */
    fun center() = apply {
        used = true
        style.center = true
    }

    internal fun toCStyle(): CStyle? = style.takeIf { used }
}

/** Compose-like entry point: `Modifier.padding(8).fillMaxWidth()`. */
val Modifier: SduiModifier get() = SduiModifier()
