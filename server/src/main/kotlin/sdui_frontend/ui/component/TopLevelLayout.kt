package sdui_frontend.ui.component

import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.type.ComponentType

object TopLevelLayout {
    fun lazyColumn(
        id: String,
        action: CAction? = null,
        style: CStyle? = null,
        children: AppComponent.() -> Unit,
    ) = AppComponent(
        id = id,
        type = ComponentType.SCROLL_VERTICAL,
        action = action,
        style = style,
    ).apply(children)

    fun lazyRow(
        id: String,
        action: CAction? = null,
        style: CStyle? = null,
        children: AppComponent.() -> Unit,
    ) = AppComponent(
        id = id,
        type = ComponentType.SCROLL_HORIZONTAL,
        action = action,
        style = style,
    ).apply(children)

    fun box(
        id: String,
        action: CAction? = null,
        style: CStyle? = null,
        children: AppComponent.() -> Unit,
    ) = AppComponent(
        id = id,
        type = ComponentType.BOX,
        action = action,
        style = style,
    ).apply(children)

    fun column(
        id: String,
        action: CAction? = null,
        style: CStyle? = null,
        children: AppComponent.() -> Unit,
    ) = AppComponent(
        id = id,
        type = ComponentType.VERTICAL,
        action = action,
        style = style,
    ).apply(children)

    fun row(
        id: String,
        action: CAction? = null,
        style: CStyle? = null,
        children: AppComponent.() -> Unit,
    ) = AppComponent(
        id = id,
        type = ComponentType.HORIZONTAL,
        action = action,
        style = style,
    ).apply(children)
}
