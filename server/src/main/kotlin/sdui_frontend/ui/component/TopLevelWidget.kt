package sdui_frontend.ui.component

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.type.ComponentType

object TopLevelWidget {
    fun text(
        id: String,
        text: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
    ) = AppComponent(
        id = id,
        type = ComponentType.TEXT,
        action = action?.let { CAction().apply(it) },
        style = style?.let { CStyle().apply(it) },
        data = Json.encodeToJsonElement(text),
    )

    fun editText(
        id: String,
        text: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
    ) = AppComponent(
        id = id,
        type = ComponentType.EDIT_TEXT,
        action = action?.let { CAction().apply(it) },
        style = style?.let { CStyle().apply(it) },
        data = Json.encodeToJsonElement(text),
    )

    fun image(
        id: String,
        url: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
    ) = AppComponent(
        id = id,
        type = ComponentType.IMAGE,
        action = action?.let { CAction().apply(it) },
        style = style?.let { CStyle().apply(it) },
        data = Json.encodeToJsonElement(url),
    )

    fun button(
        id: String,
        text: String,
        style: (CStyle.() -> Unit)? = null,
        action: (CAction.() -> Unit),
    ) = AppComponent(
        id = id,
        type = ComponentType.BUTTON,
        action = CAction().apply(action),
        style = style?.let { CStyle().apply(it) },
        data = Json.encodeToJsonElement(text),
    )
}
