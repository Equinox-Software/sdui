package sdui_frontend.ui.component

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.type.ComponentType

object TopLevelWidget {
    fun text(id: String, text: String, action: CAction? = null, style: CStyle? = null) =
        AppComponent(
            id = id,
            type = ComponentType.TEXT,
            action = action,
            style = style,
            data = Json.encodeToJsonElement(text),
        )

    fun editText(id: String, text: String, action: CAction? = null, style: CStyle? = null, label: String? = null) =
        AppComponent(
            label = label,
            id = id,
            type = ComponentType.EDIT_TEXT,
            action = action,
            style = style,
            data = Json.encodeToJsonElement(text),
        )

    fun image(id: String, url: String, action: CAction? = null, style: CStyle? = null) =
        AppComponent(
            id = id,
            type = ComponentType.IMAGE,
            action = action,
            style = style,
            data = Json.encodeToJsonElement(url),
        )

    fun button(id: String, text: String, style: CStyle? = null, action: CAction) =
        AppComponent(
            id = id,
            type = ComponentType.BUTTON,
            action = action,
            style = style,
            data = Json.encodeToJsonElement(text),
        )
}
