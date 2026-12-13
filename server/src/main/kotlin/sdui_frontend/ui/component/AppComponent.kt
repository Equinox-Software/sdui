package sdui_frontend.ui.component

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.type.ComponentType

/**
 * One node of a server-driven UI tree. The serialized shape is the wire contract
 * consumed by the Android client: id, type, optional data/children/action/style.
 */
@Serializable
class AppComponent(
    val id: String,
    val type: ComponentType,
    val action: CAction? = null,
    val style: CStyle? = null,
    var data: JsonElement? = null,
    val children: MutableList<@Contextual AppComponent>? = mutableListOf(),
) {
    fun text(
        id: String,
        text: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
    ) {
        children?.add(TopLevelWidget.text(id, text, action, style))
    }

    fun editText(
        id: String,
        text: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
    ) {
        children?.add(TopLevelWidget.editText(id, text, action, style))
    }

    fun image(
        id: String,
        url: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
    ) {
        children?.add(TopLevelWidget.image(id, url, action, style))
    }

    fun button(
        id: String,
        text: String,
        style: (CStyle.() -> Unit)? = null,
        action: (CAction.() -> Unit),
    ) {
        children?.add(TopLevelWidget.button(id, text, style, action))
    }

    fun lazyColumn(
        id: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
        content: AppComponent.() -> Unit,
    ) {
        children?.add(TopLevelLayout.lazyColumn(id, action, style, content))
    }

    fun lazyRow(
        id: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
        content: AppComponent.() -> Unit,
    ) {
        children?.add(TopLevelLayout.lazyRow(id, action, style, content))
    }

    fun box(
        id: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
        content: AppComponent.() -> Unit,
    ) {
        children?.add(TopLevelLayout.box(id, action, style, content))
    }

    fun column(
        id: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
        content: AppComponent.() -> Unit,
    ) {
        children?.add(TopLevelLayout.column(id, action, style, content))
    }

    fun row(
        id: String,
        action: (CAction.() -> Unit)? = null,
        style: (CStyle.() -> Unit)? = null,
        content: AppComponent.() -> Unit,
    ) {
        children?.add(TopLevelLayout.row(id, action, style, content))
    }

    fun divider(id: String, style: (CStyle.() -> Unit)? = null) {
        children?.add(TopLevelGeneric.divider(id, style))
    }
}
