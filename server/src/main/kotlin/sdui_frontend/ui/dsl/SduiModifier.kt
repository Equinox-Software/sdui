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

    internal fun toCStyle(): CStyle? = style.takeIf { used }
}

/** Compose-like entry point: `Modifier.padding(8).fillMaxWidth()`. */
val Modifier: SduiModifier get() = SduiModifier()
