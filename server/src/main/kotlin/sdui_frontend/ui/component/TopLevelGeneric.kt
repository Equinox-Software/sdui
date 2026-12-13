package sdui_frontend.ui.component

import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.type.ComponentType

object TopLevelGeneric {
    fun divider(
        id: String,
        style: (CStyle.() -> Unit)? = null,
    ) = AppComponent(
        id = id,
        type = ComponentType.DIVIDER,
        style = style?.let { CStyle().apply(it) },
    )
}
