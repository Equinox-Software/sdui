package sdui_frontend.swtbridge

import kotlinx.serialization.Serializable
import org.eclipse.swt.SWT
import org.eclipse.swt.custom.CLabel
import org.eclipse.swt.custom.ScrolledComposite
import org.eclipse.swt.graphics.Font
import org.eclipse.swt.graphics.Image
import org.eclipse.swt.graphics.Rectangle
import org.eclipse.swt.layout.FillLayout
import org.eclipse.swt.layout.FormData
import org.eclipse.swt.layout.FormLayout
import org.eclipse.swt.layout.GridData
import org.eclipse.swt.layout.GridLayout
import org.eclipse.swt.layout.RowData
import org.eclipse.swt.layout.RowLayout
import org.eclipse.swt.layout.StackLayout
import org.eclipse.swt.widgets.Button
import org.eclipse.swt.widgets.Canvas
import org.eclipse.swt.widgets.Combo
import org.eclipse.swt.widgets.Composite
import org.eclipse.swt.widgets.Control
import org.eclipse.swt.widgets.DateTime
import org.eclipse.swt.widgets.Group
import org.eclipse.swt.widgets.Label
import org.eclipse.swt.widgets.Link
import org.eclipse.swt.widgets.List as SwtList
import org.eclipse.swt.widgets.ProgressBar
import org.eclipse.swt.widgets.Scale
import org.eclipse.swt.widgets.Separator
import org.eclipse.swt.widgets.Shell
import org.eclipse.swt.widgets.Slider
import org.eclipse.swt.widgets.Spinner
import org.eclipse.swt.widgets.TabFolder
import org.eclipse.swt.widgets.Table
import org.eclipse.swt.widgets.Text
import org.eclipse.swt.widgets.Widget

@Serializable
enum class SwtKind {
    COMPOSITE, SHELL, GROUP, SCROLLED, LABEL, CLABEL, BUTTON, TEXT, COMBO, DATETIME,
    SCALE, SLIDER, SPINNER, PROGRESS, LIST, TABLE, TAB_FOLDER, TAB_ITEM, SEPARATOR,
    CANVAS, LINK,
}

@Serializable
enum class SwtLayoutKind { NONE, GRID, ROW, FILL, STACK, FORM }

@Serializable
data class SwtLayout(
    val kind: SwtLayoutKind = SwtLayoutKind.NONE,
    val numColumns: Int = 1,
    val equalWidth: Boolean = false,
    val horizontal: Boolean = true,
    val wrap: Boolean = false,
    val fill: Boolean = true,
    val marginLeft: Int = 0,
    val marginRight: Int = 0,
    val marginTop: Int = 0,
    val marginBottom: Int = 0,
    val horizontalSpacing: Int = 0,
    val verticalSpacing: Int = 0,
    val topControlIndex: Int? = null,
)

@Serializable
enum class SwtLayoutDataKind { NONE, GRID, ROW, FORM }

@Serializable
data class SwtLayoutData(
    val kind: SwtLayoutDataKind = SwtLayoutDataKind.NONE,
    val horizontalAlignment: Int? = null,
    val verticalAlignment: Int? = null,
    val grabHorizontal: Boolean = false,
    val grabVertical: Boolean = false,
    val horizontalSpan: Int = 1,
    val verticalSpan: Int = 1,
    val widthHint: Int? = null,
    val heightHint: Int? = null,
    val exclude: Boolean = false,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class SwtNode(
    val kind: SwtKind,
    val id: String? = null,
    val text: String = "",
    val style: Int = 0,
    val message: String = "",
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val tooltip: String? = null,
    val items: List<String> = emptyList(),
    val selectedIndex: Int = -1,
    val selection: Boolean = false,
    val value: Float? = null,
    val minimum: Float? = null,
    val maximum: Float? = null,
    val increment: Float? = null,
    val digits: Int? = null,
    val date: String? = null,
    val imageUrl: String? = null,
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val foreground: Long? = null,
    val background: Long? = null,
    val fontSize: Int? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val layout: SwtLayout? = null,
    val layoutData: SwtLayoutData? = null,
    val data: Map<String, String> = emptyMap(),
    val hasSelectionListener: Boolean = false,
    val hasModifyListener: Boolean = false,
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val children: List<SwtNode> = emptyList(),
)

@Serializable
data class SwtPageAction(
    val id: String,
    val title: String,
    val imageUrl: String? = null,
    val visible: Boolean = true,
    val enabled: Boolean = true,
    val inMenu: Boolean = false,
    val route: String? = null,
    val eventId: String? = null,
    val download: String? = null,
    val toast: String? = null,
)

@Serializable
data class SwtPage(
    val title: String = "",
    val subtitle: String? = null,
    val route: String = "swt",
    val root: SwtNode,
    val actions: List<SwtPageAction> = emptyList(),
)

internal object SwtNodeMapper {
    private val interestingDataKeys = listOf(
        "sdui-id", "sdui-key", "sdui-event", "sdui-route", "sdui-download", "sdui-toast",
        "sdui-label", "sdui-subtitle", "sdui-muted", "sdui-src", "sdui-action", "key", "id", "label",
    )

    fun fromWidget(widget: Widget): SwtNode {
        if (widget is Shell) return compositeNode(widget, SwtKind.SHELL)
        if (widget is Group) return compositeNode(widget, SwtKind.GROUP)
        if (widget is ScrolledComposite) {
            val content = widget.content ?: widget.children.firstOrNull()
            return nodeOf(widget, SwtKind.SCROLLED).copy(
                children = content?.let { listOf(fromWidget(it)) } ?: widget.children.map(::fromWidget),
            )
        }
        if (widget is TabFolder) {
            val tabs = widget.getItems().map { tab ->
                SwtNode(
                    kind = SwtKind.TAB_ITEM,
                    text = tab.text,
                    data = dataOf(tab),
                    children = tab.control?.let { listOf(fromWidget(it)) } ?: emptyList(),
                )
            }
            return nodeOf(widget, SwtKind.TAB_FOLDER).copy(children = tabs)
        }
        if (widget is Canvas) return compositeNode(widget, SwtKind.CANVAS)
        if (widget is Table) return tableNode(widget)
        if (widget is org.eclipse.swt.widgets.Composite) return compositeNode(widget, SwtKind.COMPOSITE)
        if (widget is Label || widget is CLabel) return baseNode(widget, SwtKind.LABEL)
        if (widget is Button) return baseNode(widget, SwtKind.BUTTON).copy(selection = widget.selection)
        if (widget is Text) {
            return baseNode(widget, SwtKind.TEXT).copy(
                message = widget.message,
                enabled = widget.enabled,
            )
        }
        if (widget is Combo) {
            return baseNode(widget, SwtKind.COMBO).copy(
                items = widget.items.toList(),
                selectedIndex = widget.getSelectionIndex(),
                text = widget.text,
            )
        }
        if (widget is DateTime) {
            return baseNode(widget, SwtKind.DATETIME).copy(date = widget.getDate().toString())
        }
        if (widget is Slider) {
            return baseNode(widget, SwtKind.SLIDER).copy(
                minimum = widget.minimum.toFloat(),
                maximum = widget.maximum.toFloat(),
                value = widget.selection.toFloat(),
                increment = widget.increment.toFloat().takeIf { it > 0f },
            )
        }
        if (widget is Scale) {
            return baseNode(widget, SwtKind.SCALE).copy(
                minimum = widget.minimum.toFloat(),
                maximum = widget.maximum.toFloat(),
                value = widget.selection.toFloat(),
                increment = widget.increment.toFloat().takeIf { it > 0f },
            )
        }
        if (widget is Spinner) {
            return baseNode(widget, SwtKind.SPINNER).copy(
                minimum = widget.minimum.toFloat(),
                maximum = widget.maximum.toFloat(),
                value = widget.selection.toFloat(),
                increment = widget.increment.toFloat().takeIf { it > 0f },
                digits = widget.digits,
                text = widget.text,
            )
        }
        if (widget is ProgressBar) {
            return baseNode(widget, SwtKind.PROGRESS).copy(
                minimum = widget.minimum.toFloat(),
                maximum = widget.maximum.toFloat(),
                value = widget.selection.toFloat(),
            )
        }
        if (widget is SwtList) {
            return baseNode(widget, SwtKind.LIST).copy(
                items = widget.getItems().toList(),
                selectedIndex = widget.getSelectionIndex(),
            )
        }
        if (widget is Separator) return baseNode(widget, SwtKind.SEPARATOR)
        if (widget is Link) return baseNode(widget, SwtKind.LINK)
        return baseNode(widget, SwtKind.COMPOSITE)
    }

    private fun compositeNode(composite: Composite, kind: SwtKind): SwtNode =
        nodeOf(composite, kind).copy(
            layout = layoutOf(composite),
            children = composite.children.filter { it.visible }.map(::fromWidget),
        )

    private fun tableNode(table: Table): SwtNode =
        baseNode(table, SwtKind.TABLE).copy(
            columns = table.getColumns().map { it.text },
            rows = table.getItems().map { item ->
                val count = maxOf(table.getColumnCount(), item.getCellTexts().size, 1)
                (0 until count).map { column -> item.getText(column) }
            },
        )

    private fun baseNode(widget: Widget, kind: SwtKind): SwtNode {
        val control = widget as? Control
        val bounds = control?.bounds ?: Rectangle()
        val image = widget.image
        val font = control?.font
        val data = dataOf(widget)
        return SwtNode(
            kind = kind,
            id = data["sdui-id"] ?: data["id"],
            text = widget.text,
            style = widget.style,
            enabled = control?.enabled ?: true,
            visible = control?.visible ?: true,
            tooltip = control?.toolTipText,
            imageUrl = image?.filename,
            imageWidth = image?.width?.takeIf { it > 0 } ?: bounds.width.takeIf { it > 0 },
            imageHeight = image?.height?.takeIf { it > 0 } ?: bounds.height.takeIf { it > 0 },
            width = bounds.width.takeIf { it > 0 && kind != SwtKind.LABEL },
            height = bounds.height.takeIf { it > 0 && kind != SwtKind.LABEL },
            foreground = control?.foreground?.argb,
            background = control?.background?.argb,
            fontSize = font?.height,
            bold = font?.data?.bold == true || (widget.style and SWT.BOLD) != 0,
            italic = font?.data?.italic == true || (widget.style and SWT.ITALIC) != 0,
            layoutData = layoutDataOf(control?.layoutData),
            data = data,
            hasSelectionListener = widget.hasSelectionListener(),
            hasModifyListener = widget.hasListener(SWT.Modify),
        )
    }

    private fun nodeOf(widget: Widget, kind: SwtKind): SwtNode = baseNode(widget, kind)

    private fun dataOf(widget: Widget): Map<String, String> {
        val result = linkedMapOf<String, String>()
        widget.dataMap.forEach { (key, value) ->
            if (value != null) result[key] = value.toString()
        }
        for (key in interestingDataKeys) {
            if (key !in result) widget.getData(key)?.let { result[key] = it.toString() }
        }
        return result
    }

    private fun layoutOf(composite: Composite): SwtLayout? {
        val layout = composite.layout ?: return null
        return when (layout) {
            is GridLayout -> SwtLayout(
                kind = SwtLayoutKind.GRID,
                numColumns = layout.numColumns,
                equalWidth = layout.makeColumnsEqualWidth,
                marginLeft = layout.marginLeft,
                marginRight = layout.marginRight,
                marginTop = layout.marginTop,
                marginBottom = layout.marginBottom,
                horizontalSpacing = layout.horizontalSpacing,
                verticalSpacing = layout.verticalSpacing,
            )
            is RowLayout -> SwtLayout(
                kind = SwtLayoutKind.ROW,
                horizontal = (layout.type and SWT.VERTICAL) == 0,
                wrap = layout.wrap,
                fill = layout.fill,
                marginLeft = layout.marginLeft,
                marginRight = layout.marginRight,
                marginTop = layout.marginTop,
                marginBottom = layout.marginBottom,
                horizontalSpacing = layout.spacing,
                verticalSpacing = layout.spacing,
            )
            is FillLayout -> SwtLayout(
                kind = SwtLayoutKind.FILL,
                horizontal = (layout.type and SWT.VERTICAL) == 0,
                marginLeft = layout.marginWidth,
                marginRight = layout.marginWidth,
                marginTop = layout.marginHeight,
                marginBottom = layout.marginHeight,
                horizontalSpacing = layout.spacing,
                verticalSpacing = layout.spacing,
            )
            is StackLayout -> SwtLayout(
                kind = SwtLayoutKind.STACK,
                marginLeft = layout.marginWidth,
                marginRight = layout.marginWidth,
                marginTop = layout.marginHeight,
                marginBottom = layout.marginHeight,
                topControlIndex = layout.topControl?.let { composite.children.indexOf(it).takeIf { i -> i >= 0 } },
            )
            is FormLayout -> SwtLayout(
                kind = SwtLayoutKind.FORM,
                marginLeft = layout.marginLeft,
                marginRight = layout.marginRight,
                marginTop = layout.marginTop,
                marginBottom = layout.marginBottom,
                horizontalSpacing = layout.spacing,
                verticalSpacing = layout.spacing,
            )
            else -> SwtLayout(kind = SwtLayoutKind.NONE)
        }
    }

    private fun layoutDataOf(data: Any?): SwtLayoutData? = when (data) {
        is GridData -> SwtLayoutData(
            kind = SwtLayoutDataKind.GRID,
            horizontalAlignment = data.horizontalAlignment,
            verticalAlignment = data.verticalAlignment,
            grabHorizontal = data.grabExcessHorizontalSpace,
            grabVertical = data.grabExcessVerticalSpace,
            horizontalSpan = data.horizontalSpan.coerceAtLeast(1),
            verticalSpan = data.verticalSpan.coerceAtLeast(1),
            widthHint = data.widthHint.takeIf { it > 0 },
            heightHint = data.heightHint.takeIf { it > 0 },
            exclude = data.exclude,
        )
        is RowData -> SwtLayoutData(
            kind = SwtLayoutDataKind.ROW,
            widthHint = data.width.takeIf { it > 0 },
            heightHint = data.height.takeIf { it > 0 },
            exclude = data.exclude,
        )
        is FormData -> SwtLayoutData(
            kind = SwtLayoutDataKind.FORM,
            widthHint = data.width.takeIf { it > 0 },
            heightHint = data.height.takeIf { it > 0 },
        )
        else -> null
    }

    /**
     * Reads a real or third-party SWT/Tabris widget tree through reflection,
     * so backend code built against actual SWT/Tabris objects can be rendered
     * without putting SWT on the server classpath.
     */
    fun fromExternal(root: Any): SwtNode = externalNode(root) ?: error("Unsupported widget ${root::class.java.name}")

    private fun externalNode(value: Any?): SwtNode? {
        if (value == null) return null
        if (value is Widget) return fromWidget(value)
        val cls = value::class.java
        val simple = cls.simpleName
        val kind = when {
            simple == "Shell" -> SwtKind.SHELL
            simple == "Group" -> SwtKind.GROUP
            simple == "ScrolledComposite" -> SwtKind.SCROLLED
            simple == "TabFolder" -> SwtKind.TAB_FOLDER
            simple == "Canvas" -> SwtKind.CANVAS
            simple == "Table" -> SwtKind.TABLE
            simple == "Label" || simple == "CLabel" -> SwtKind.LABEL
            simple == "Button" -> SwtKind.BUTTON
            simple == "Text" -> SwtKind.TEXT
            simple == "Combo" || simple == "CCombo" -> SwtKind.COMBO
            simple == "DateTime" -> SwtKind.DATETIME
            simple == "Slider" -> SwtKind.SLIDER
            simple == "Scale" -> SwtKind.SCALE
            simple == "Spinner" -> SwtKind.SPINNER
            simple == "ProgressBar" -> SwtKind.PROGRESS
            simple == "List" -> SwtKind.LIST
            simple == "Separator" -> SwtKind.SEPARATOR
            simple == "Link" -> SwtKind.LINK
            simple == "Composite" || simple == "Display" -> SwtKind.COMPOSITE
            else -> if (hasMethod(cls, "getChildren")) SwtKind.COMPOSITE else return null
        }
        fun call(name: String): Any? = runCatching {
            cls.getMethod(name).also { it.isAccessible = true }.invoke(value)
        }.getOrNull()
        fun bool(name: String, fallback: Boolean): Boolean = (call(name) as? Boolean) ?: fallback
        val style = (call("getStyle") as? Int) ?: 0
        val text = (call("getText") as? String).orEmpty()
        val children = mutableListOf<SwtNode>()
        if (kind == SwtKind.TAB_FOLDER) {
            val tabs = (call("getItems") as? Array<*>) ?: emptyArray<Any>()
            tabs.forEach { tab ->
                val tabCls = tab!!::class.java
                val control = runCatching { tabCls.getMethod("getControl").invoke(tab) }.getOrNull()
                children += SwtNode(
                    kind = SwtKind.TAB_ITEM,
                    text = runCatching { tabCls.getMethod("getText").invoke(tab) as? String }.getOrNull().orEmpty(),
                    children = externalNode(control)?.let { listOf(it) } ?: emptyList(),
                )
            }
        } else if (kind == SwtKind.SCROLLED) {
            val content = call("getContent")
            if (content != null) externalNode(content)?.let { children += it }
        }
        if (children.isEmpty()) {
            val childrenValue = call("getChildren") as? Array<*> ?: emptyArray<Any>()
            childrenValue.forEach { child -> externalNode(child)?.let { children += it } }
        }
        val widgetData = mutableMapOf<String, String>()
        val dataObj = runCatching { cls.getMethod("getData").invoke(value) }.getOrNull()
        if (dataObj is Map<*, *>) {
            dataObj.forEach { (k, v) -> if (k != null && v != null) widgetData[k.toString()] = v.toString() }
        }
        for (key in interestingDataKeys) {
            if (key !in widgetData) {
                runCatching { cls.getMethod("getData", String::class.java).invoke(value, key) }
                    .getOrNull()?.let { widgetData[key] = it.toString() }
            }
        }
        var node = SwtNode(
            kind = kind,
            id = widgetData["sdui-id"] ?: widgetData["id"],
            text = text,
            style = style,
            enabled = bool("getEnabled", true),
            visible = bool("getVisible", true),
            tooltip = call("getToolTipText") as? String,
            bold = style and SWT.BOLD != 0,
            italic = style and SWT.ITALIC != 0,
            data = widgetData,
            hasSelectionListener = kind == SwtKind.BUTTON || kind == SwtKind.LINK ||
                widgetData.containsKey("sdui-event"),
            children = children,
        )
        if (call("getLayout") != null) node = node.copy(layout = externalLayout(call("getLayout"), children.size))
        if (call("getLayoutData") != null) node = node.copy(layoutData = externalLayoutData(call("getLayoutData")))
        val image = call("getImage")
        if (image != null) {
            val imgCls = image::class.java
            val src = runCatching { imgCls.getMethod("getFilename").invoke(image) as? String }.getOrNull()
                ?: runCatching { imgCls.getMethod("getUrl").invoke(image) as? String }.getOrNull()
                ?: image.toString()
            node = node.copy(imageUrl = src)
        }
        node = when (kind) {
            SwtKind.BUTTON -> node.copy(selection = bool("getSelection", false))
            SwtKind.COMBO -> node.copy(
                items = (call("getItems") as? Array<*>)?.map { it.toString() } ?: emptyList(),
                selectedIndex = (call("getSelectionIndex") as? Int) ?: -1,
            )
            SwtKind.LIST -> node.copy(
                items = (call("getItems") as? Array<*>)?.map { it.toString() } ?: emptyList(),
                selectedIndex = (call("getSelectionIndex") as? Int) ?: -1,
            )
            SwtKind.TEXT -> node.copy(message = (call("getMessage") as? String).orEmpty())
            SwtKind.SCALE, SwtKind.SLIDER, SwtKind.SPINNER, SwtKind.PROGRESS -> node.copy(
                minimum = (call("getMinimum") as? Number)?.toFloat(),
                maximum = (call("getMaximum") as? Number)?.toFloat(),
                value = (call("getSelection") as? Number)?.toFloat(),
                increment = (call("getIncrement") as? Number)?.toFloat(),
                digits = call("getDigits") as? Int,
            )
            SwtKind.DATETIME -> node.copy(
                date = externalDate(value),
            )
            SwtKind.TABLE -> {
                val cols = (call("getColumns") as? Array<*>)?.map { column ->
                    runCatching { column!!::class.java.getMethod("getText").invoke(column) as? String }.getOrNull().orEmpty()
                } ?: emptyList()
                val rows = (call("getItems") as? Array<*>)?.map { item ->
                    val count = maxOf(cols.size, 1)
                    (0 until count).map { index ->
                        runCatching {
                            item!!::class.java.getMethod("getText", Int::class.javaPrimitiveType).invoke(item, index) as? String
                        }.getOrNull().orEmpty()
                    }
                } ?: emptyList()
                node.copy(columns = cols, rows = rows)
            }
            else -> node
        }
        val control = value as? Control
        if (control != null) {
            node = node.copy(
                width = control.bounds.width.takeIf { it > 0 },
                height = control.bounds.height.takeIf { it > 0 },
                foreground = control.foreground?.argb,
                background = control.background?.argb,
                fontSize = control.font?.height,
            )
        } else {
            val bounds = call("getBounds")
            if (bounds != null) {
                val w = (member(bounds, "width") as? Number)?.toInt()
                val h = (member(bounds, "height") as? Number)?.toInt()
                if (w != null && h != null) node = node.copy(width = w.takeIf { it > 0 }, height = h.takeIf { it > 0 })
            }
            externalArgb(call("getForeground"))?.let { node = node.copy(foreground = it) }
            externalArgb(call("getBackground"))?.let { node = node.copy(background = it) }
            val font = call("getFont")
            if (font != null) {
                val data = member(font, "getFontData") as? Array<*>
                val first = data?.firstOrNull()
                if (first != null) {
                    val height = (member(first, "height") as? Number)?.toInt()
                    val fontStyle = (member(first, "style") as? Number)?.toInt() ?: 0
                    node = node.copy(
                        fontSize = height ?: node.fontSize,
                        bold = node.bold || (fontStyle and 1) != 0,
                        italic = node.italic || (fontStyle and 2) != 0,
                    )
                }
            }
        }
        return node
    }

    private fun member(obj: Any, name: String): Any? {
        val cls = obj::class.java
        runCatching {
            cls.getMethod(name).also { it.isAccessible = true }.invoke(obj)
        }.getOrNull()?.let { return it }
        val getter = "get" + name.replaceFirstChar { it.uppercase() }
        runCatching {
            cls.getMethod(getter).also { it.isAccessible = true }.invoke(obj)
        }.getOrNull()?.let { return it }
        runCatching {
            cls.getField(name).also { it.isAccessible = true }.get(obj)
        }.getOrNull()?.let { return it }
        return null
    }

    private fun externalArgb(color: Any?): Long? {
        if (color == null) return null
        val rgb = member(color, "getRGB") ?: color
        val red = (member(rgb, "red") as? Number)?.toInt() ?: return null
        val green = (member(rgb, "green") as? Number)?.toInt() ?: return null
        val blue = (member(rgb, "blue") as? Number)?.toInt() ?: return null
        return org.eclipse.swt.graphics.RGB(red, green, blue).toArgb()
    }

    private fun externalDate(value: Any): String? = runCatching {
        val cls = value::class.java
        val year = cls.getMethod("getYear").invoke(value) as Int
        val month = cls.getMethod("getMonth").invoke(value) as Int
        val day = cls.getMethod("getDay").invoke(value) as Int
        java.time.LocalDate.of(year, month + 1, day).toString()
    }.getOrNull()

    private fun externalLayout(layout: Any?, childCount: Int): SwtLayout? {
        if (layout == null) return null
        val cls = layout::class.java
        fun call(name: String): Any? = member(layout, name)
        fun int(name: String, fallback: Int): Int = (call(name) as? Number)?.toInt() ?: fallback
        fun bool(name: String, fallback: Boolean): Boolean = (call(name) as? Boolean) ?: fallback
        val simple = cls.simpleName
        return when (simple) {
            "GridLayout" -> SwtLayout(
                kind = SwtLayoutKind.GRID,
                numColumns = int("numColumns", 1),
                equalWidth = bool("makeColumnsEqualWidth", false),
                marginLeft = int("marginLeft", int("marginWidth", 5)),
                marginRight = int("marginRight", int("marginWidth", 5)),
                marginTop = int("marginTop", int("marginHeight", 5)),
                marginBottom = int("marginBottom", int("marginHeight", 5)),
                horizontalSpacing = int("horizontalSpacing", 5),
                verticalSpacing = int("verticalSpacing", 5),
            )
            "RowLayout" -> SwtLayout(
                kind = SwtLayoutKind.ROW,
                horizontal = int("type", SWT.HORIZONTAL) and SWT.VERTICAL == 0,
                wrap = bool("wrap", false),
                fill = bool("fill", true),
                marginLeft = int("marginLeft", int("marginWidth", 5)),
                marginRight = int("marginRight", int("marginWidth", 5)),
                marginTop = int("marginTop", int("marginHeight", 5)),
                marginBottom = int("marginBottom", int("marginHeight", 5)),
                horizontalSpacing = int("spacing", 3),
                verticalSpacing = int("spacing", 3),
            )
            "FillLayout" -> SwtLayout(
                kind = SwtLayoutKind.FILL,
                horizontal = int("type", SWT.HORIZONTAL) and SWT.VERTICAL == 0,
                marginLeft = int("marginWidth", 0),
                marginRight = int("marginWidth", 0),
                marginTop = int("marginHeight", 0),
                marginBottom = int("marginHeight", 0),
                horizontalSpacing = int("spacing", 0),
                verticalSpacing = int("spacing", 0),
            )
            "StackLayout" -> SwtLayout(kind = SwtLayoutKind.STACK, topControlIndex = null)
            "FormLayout" -> SwtLayout(
                kind = SwtLayoutKind.FORM,
                marginLeft = int("marginLeft", int("marginWidth", 0)),
                marginRight = int("marginRight", int("marginWidth", 0)),
                marginTop = int("marginTop", int("marginHeight", 0)),
                marginBottom = int("marginBottom", int("marginHeight", 0)),
                horizontalSpacing = int("spacing", 0),
                verticalSpacing = int("spacing", 0),
            )
            else -> null
        }
    }

    private fun externalLayoutData(data: Any?): SwtLayoutData? {
        if (data == null) return null
        val cls = data::class.java
        fun call(name: String): Any? = member(data, name)
        fun int(name: String, fallback: Int): Int = (call(name) as? Number)?.toInt() ?: fallback
        fun bool(name: String, fallback: Boolean): Boolean = (call(name) as? Boolean) ?: fallback
        return when (cls.simpleName) {
            "GridData" -> SwtLayoutData(
                kind = SwtLayoutDataKind.GRID,
                horizontalAlignment = call("horizontalAlignment") as? Int ?: (call("getHorizontalAlignment") as? Int),
                verticalAlignment = call("verticalAlignment") as? Int ?: (call("getVerticalAlignment") as? Int),
                grabHorizontal = bool("grabExcessHorizontalSpace", false),
                grabVertical = bool("grabExcessVerticalSpace", false),
                horizontalSpan = int("horizontalSpan", 1),
                verticalSpan = int("verticalSpan", 1),
                widthHint = int("widthHint", -1).takeIf { it > 0 },
                heightHint = int("heightHint", -1).takeIf { it > 0 },
                exclude = bool("exclude", false),
            )
            "RowData" -> SwtLayoutData(
                kind = SwtLayoutDataKind.ROW,
                widthHint = int("width", -1).takeIf { it > 0 },
                heightHint = int("height", -1).takeIf { it > 0 },
                exclude = bool("exclude", false),
            )
            "FormData" -> SwtLayoutData(
                kind = SwtLayoutDataKind.FORM,
                widthHint = int("width", -1).takeIf { it > 0 },
                heightHint = int("height", -1).takeIf { it > 0 },
            )
            else -> null
        }
    }

    private fun hasMethod(cls: Class<*>, name: String): Boolean =
        runCatching { cls.getMethod(name) }.isSuccess
}
