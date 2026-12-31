package sdui_frontend.swtbridge

import sdui_frontend.pages.C_BLUE
import sdui_frontend.pages.C_BROWN
import sdui_frontend.pages.C_CARD
import sdui_frontend.pages.C_GHOST
import sdui_frontend.pages.C_INK
import sdui_frontend.pages.C_LAVENDER
import sdui_frontend.pages.C_MUTED
import sdui_frontend.pages.C_PRIMARY
import sdui_frontend.pages.C_PRIMARY_DARK
import sdui_frontend.pages.C_SUCCESS
import sdui_frontend.pages.C_TEAL
import sdui_frontend.pages.accentButton
import sdui_frontend.pages.card
import sdui_frontend.pages.emptyState
import sdui_frontend.pages.pageHeader
import sdui_frontend.pages.pageRoot
import sdui_frontend.pages.sectionTitle
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.TableColumn
import sdui_frontend.ui.component.TableRow
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Grid
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.SduiModifier
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.download
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.toast
import org.eclipse.swt.SWT
import kotlin.math.roundToInt

data class SwtRenderOptions(
    val route: String = "swt",
    val cacheSeconds: Int? = null,
    val refreshSeconds: Int? = null,
    val imageBaseUrl: String? = null,
    val inputPrefix: String = "swt-",
    val extraInputKeys: List<String> = emptyList(),
    val renderHeader: Boolean = true,
)

/** Compiles an SWT/Tabris widget tree into the native SDUI wire tree. */
fun SwtPage.toSdui(options: SwtRenderOptions = SwtRenderOptions()): AppComponent =
    SwtToSduiCompiler(this, options).compile()

fun SwtNode.toSdui(
    title: String,
    route: String = "swt",
    options: SwtRenderOptions = SwtRenderOptions(route = route),
): AppComponent = SwtPage(title = title, route = route, root = this).toSdui(options)

private class SwtToSduiCompiler(
    private val page: SwtPage,
    private val options: SwtRenderOptions,
) {
    private val inputKeyByPath = linkedMapOf<String, String>()
    private val allInputKeys = linkedSetOf<String>()
    private val eventIdByPath = linkedMapOf<String, String>()
    private val routeBase = options.route.substringBefore('?').substringBefore('/').ifBlank { "swt" }
    private val title = page.title.ifBlank { page.root.text }.ifBlank { "SWT page" }
    private val subtitle = page.subtitle ?: page.root.data["sdui-subtitle"]

    fun compile(): AppComponent {
        collect(page.root, "0")
        options.extraInputKeys.forEach { allInputKeys.add(it) }
        val root = pageRoot(
            title = title,
            refreshSeconds = options.refreshSeconds,
            cacheSeconds = options.cacheSeconds,
        ) {
            if (options.renderHeader) {
                pageHeader(
                    title = title,
                    subtitle = subtitle,
                    route = routeBase,
                )
            }
            if (page.actions.isNotEmpty()) emitPageActions(page.actions)
            emitNode(page.root, "0", isRoot = true)
        }
        return root
    }

    private fun collect(node: SwtNode, path: String) {
        if (isInput(node)) {
            val raw = node.data["sdui-key"]
                ?: node.data["key"]
                ?: node.data["sdui-id"]
                ?: node.data["id"]
                ?: "${options.inputPrefix}${node.kind.name.lowercase().replace('_', '-')}-${path.replace('.', '-')}"
            var key = sanitize(raw)
            var suffix = 2
            while (key in allInputKeys) key = sanitize(raw) + "-" + suffix++
            inputKeyByPath[path] = key
            allInputKeys.add(key)
        }
        if (node.kind != SwtKind.SHELL) {
            val raw = node.data["sdui-event"] ?: node.id ?: "swt-${path.replace('.', '-')}"
            var id = sanitize(raw)
            var suffix = 2
            while (id in eventIdByPath.values) id = sanitize(raw) + "-" + suffix++
            eventIdByPath[path] = id
        }
        node.children.forEachIndexed { index, child -> collect(child, "$path.$index") }
    }

    private fun isInput(node: SwtNode): Boolean = when (node.kind) {
        SwtKind.TEXT, SwtKind.COMBO, SwtKind.DATETIME, SwtKind.SCALE, SwtKind.SLIDER,
        SwtKind.SPINNER, SwtKind.LIST, SwtKind.TABLE -> true
        SwtKind.BUTTON -> node.style and (SWT.CHECK or SWT.RADIO or SWT.TOGGLE) != 0
        else -> false
    }

    private fun isFieldLike(node: SwtNode): Boolean = when (node.kind) {
        SwtKind.TEXT, SwtKind.COMBO, SwtKind.DATETIME, SwtKind.SCALE, SwtKind.SLIDER, SwtKind.SPINNER -> true
        else -> false
    }

    private fun sanitize(raw: String): String {
        val cleaned = raw.trim().map { ch ->
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_') ch else '-'
        }.joinToString("").trim('-')
        return cleaned.ifBlank { "swt-item" }
    }

    private fun eventAction(node: SwtNode, path: String, keys: List<String> = allInputKeys.toList()): CAction.() -> Unit = {
        if (keys.isNotEmpty()) carry(*keys.toTypedArray())
        val data = node.data
        val route = data["sdui-route"]
        val downloadTarget = data["sdui-download"]
        val toastText = data["sdui-toast"]
        val action = data["sdui-action"]
        when {
            downloadTarget != null -> download(downloadTarget)
            route != null -> navigate(route)
            toastText != null -> toast(toastText)
            action != null && action.startsWith("toast:") -> toast(action.removePrefix("toast:"))
            action != null && action.startsWith("navigate:") -> navigate(action.removePrefix("navigate:"))
            action != null && action.startsWith("download:") -> download(action.removePrefix("download:"))
            else -> navigate(
                options.route,
                "__swt_event" to (eventIdByPath[path] ?: node.id ?: sanitize("swt-${path.replace('.', '-')}")),
            )
        }
    }

    private fun UiScope.emitPageActions(actions: List<SwtPageAction>) {
        Grid(
            phoneColumns = 2,
            tabletColumns = 3,
            expandedColumns = 4,
            modifier = Modifier.fillMaxWidth().spacing(8),
        ) {
            actions.forEach { action ->
                accentButton(action.title, Modifier.fillMaxWidth(), C_PRIMARY_DARK) {
                    if (allInputKeys.isNotEmpty()) carry(*allInputKeys.toTypedArray())
                    when {
                        action.route != null -> navigate(action.route)
                        action.download != null -> download(action.download)
                        action.toast != null -> toast(action.toast)
                        else -> navigate(
                            options.route,
                            "__swt_event" to sanitize(action.eventId ?: action.id),
                        )
                    }
                }
            }
        }
    }

    private fun UiScope.emitNode(
        node: SwtNode,
        path: String,
        labelOverride: String? = null,
        isRoot: Boolean = false,
    ) {
        if (!node.visible) return
        when (node.kind) {
            SwtKind.SHELL, SwtKind.COMPOSITE -> {
                if (!isRoot) {
                    val background = node.background
                    if (background != null || node.data["sdui-card"] == "true") {
                        card(background = background ?: C_CARD) {
                            if (node.text.isNotBlank()) sectionTitle(node.text)
                            emitLayoutBody(node, path)
                        }
                    } else {
                        emitLayoutBody(node, path)
                    }
                } else {
                    emitLayoutBody(node, path)
                }
            }
            SwtKind.GROUP -> {
                card(background = node.background ?: C_CARD) {
                    if (node.text.isNotBlank()) sectionTitle(node.text)
                    emitLayoutBody(node, path)
                }
            }
            SwtKind.SCROLLED -> emitLayoutBody(node, path)
            SwtKind.TAB_FOLDER -> {
                if (node.children.isEmpty()) return
                Column(Modifier.fillMaxWidth().spacing(12)) {
                    node.children.forEachIndexed { index, tab ->
                        val tabPath = "$path.$index"
                        if (tab.kind == SwtKind.TAB_ITEM) {
                            if (tab.text.isNotBlank()) sectionTitle(tab.text)
                            tab.children.forEachIndexed { childIndex, child ->
                                emitNode(child, "$tabPath.$childIndex")
                            }
                        } else {
                            emitNode(tab, tabPath)
                        }
                    }
                }
            }
            SwtKind.TAB_ITEM -> node.children.forEachIndexed { index, child -> emitNode(child, "$path.$index") }
            SwtKind.LABEL, SwtKind.CLABEL -> emitLabel(node, path)
            SwtKind.TEXT -> emitTextField(node, path, labelOverride)
            SwtKind.COMBO -> emitCombo(node, path, labelOverride)
            SwtKind.DATETIME -> emitDate(node, path, labelOverride)
            SwtKind.SCALE, SwtKind.SLIDER, SwtKind.SPINNER -> emitSlider(node, path, labelOverride)
            SwtKind.PROGRESS -> emitProgress(node)
            SwtKind.BUTTON -> emitButton(node, path, labelOverride)
            SwtKind.LIST -> emitList(node, path, labelOverride)
            SwtKind.TABLE -> emitTable(node, path)
            SwtKind.SEPARATOR -> Divider(Modifier.fillMaxWidth())
            SwtKind.CANVAS -> {
                if (node.children.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().spacing(8)) {
                        node.children.forEachIndexed { index, child -> emitNode(child, "$path.$index") }
                    }
                } else {
                    val height = (node.height ?: node.imageHeight ?: 80).coerceIn(48, 320)
                    val src = node.imageUrl ?: node.data["sdui-src"]
                    if (!src.isNullOrBlank()) {
                        Image(resolveImage(src), Modifier.fillMaxWidth().height(height).corner(16))
                    } else {
                        Box(Modifier.fillMaxWidth().height(height).color(C_CARD).corner(16)) {}
                    }
                }
            }
            SwtKind.LINK -> {
                if (node.text.isNotBlank()) {
                    Text(
                        node.text,
                        Modifier.color(C_PRIMARY).fontSize(15).bold(),
                        action = eventAction(node, path),
                    )
                }
            }
        }
    }

    private fun resolveImage(src: String): String {
        val base = options.imageBaseUrl?.trimEnd('/')
        return if (src.startsWith("http://") || src.startsWith("https://") || base == null) src else "$base/${src.trimStart('/')}"
    }

    private fun UiScope.emitLayoutBody(node: SwtNode, path: String) {
        val layout = node.layout
        when (layout?.kind) {
            SwtLayoutKind.GRID -> emitGrid(node, path, layout)
            SwtLayoutKind.ROW -> emitRow(node, path, layout)
            SwtLayoutKind.FILL -> emitFill(node, path, layout)
            SwtLayoutKind.STACK -> {
                val index = layout.topControlIndex ?: 0
                val child = node.children.getOrNull(index) ?: node.children.firstOrNull()
                if (child != null) emitNode(child, "$path.$index")
            }
            SwtLayoutKind.FORM, SwtLayoutKind.NONE, null -> emitColumn(node, path, 8)
        }
    }

    private fun UiScope.emitColumn(node: SwtNode, path: String, spacing: Int) {
        if (node.children.isEmpty()) return
        Column(Modifier.fillMaxWidth().spacing(spacing.coerceIn(4, 16))) {
            node.children.forEachIndexed { index, child -> emitNode(child, "$path.$index") }
        }
    }

    private fun UiScope.emitGrid(node: SwtNode, path: String, layout: SwtLayout) {
        val children = node.children.filter { it.visible && it.layoutData?.exclude != true }
        if (children.isEmpty()) return
        val columns = layout.numColumns.coerceAtLeast(1)
        val vSpacing = layout.verticalSpacing.coerceIn(4, 16).let { if (it < 8) 8 else it }
        val hSpacing = layout.horizontalSpacing.coerceIn(4, 16).let { if (it < 8) 8 else it }
        val spans = children.map { it.layoutData?.horizontalSpan?.coerceAtLeast(1) ?: 1 }
        val hasSpans = spans.any { it > 1 }
        val uniform = columns >= 2 && !hasSpans && children.none { isFieldLike(it) || it.kind == SwtKind.LABEL }
        if (columns == 1) {
            Column(Modifier.fillMaxWidth().spacing(vSpacing)) {
                node.children.forEachIndexed { index, child ->
                    if (child.visible && child.layoutData?.exclude != true) emitNode(child, "$path.$index")
                }
            }
            return
        }
        if (uniform && children.size > 1) {
            val phone = columns.coerceIn(1, 2)
            val tablet = columns.coerceIn(1, 3)
            val expanded = columns.coerceIn(1, 6)
            Grid(
                phoneColumns = phone,
                tabletColumns = tablet,
                expandedColumns = expanded,
                modifier = Modifier.fillMaxWidth().spacing(hSpacing),
            ) {
                node.children.forEachIndexed { index, child ->
                    if (child.visible && child.layoutData?.exclude != true) emitNode(child, "$path.$index")
                }
            }
            return
        }
        // Form-like grids: pair a label cell with the field beside it, otherwise lay rows out with weights.
        val rows = mutableListOf<MutableList<Pair<Int, SwtNode>>>()
        var row = mutableListOf<Pair<Int, SwtNode>>()
        var used = 0
        node.children.forEachIndexed { index, child ->
            if (!child.visible || child.layoutData?.exclude == true) return@forEachIndexed
            val span = (child.layoutData?.horizontalSpan ?: 1).coerceIn(1, columns)
            if (used > 0 && used + span > columns) {
                rows.add(row)
                row = mutableListOf()
                used = 0
            }
            row.add(index to child)
            used += span
            if (used >= columns) {
                rows.add(row)
                row = mutableListOf()
                used = 0
            }
        }
        if (row.isNotEmpty()) rows.add(row)

        Column(Modifier.fillMaxWidth().spacing(vSpacing)) {
            rows.forEach { cells ->
                if (cells.size == 2 &&
                    cells[0].second.kind == SwtKind.LABEL &&
                    isFieldLike(cells[1].second) &&
                    (cells[0].second.text.isNotBlank() || cells[1].second.data["label"] != null)
                ) {
                    val label = cells[0].second.text.ifBlank { cells[1].second.data["label"].orEmpty() }
                    emitNode(cells[1].second, "$path.${cells[1].first}", labelOverride = label)
                } else if (cells.size == 1 || cells.sumOf { (_, child) -> (child.layoutData?.horizontalSpan ?: 1).coerceAtLeast(1) } >= columns) {
                    cells.forEach { (index, child) -> emitNode(child, "$path.$index") }
                } else {
                    Row(Modifier.fillMaxWidth().spacing(hSpacing)) {
                        cells.forEach { (index, child) ->
                            val span = (child.layoutData?.horizontalSpan ?: 1).coerceAtLeast(1)
                            Column(Modifier.weight(span.toFloat()).fillMaxWidth()) {
                                emitNode(child, "$path.$index")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun UiScope.emitRow(node: SwtNode, path: String, layout: SwtLayout) {
        val children = node.children.filter { it.visible }
        if (children.isEmpty()) return
        val spacing = (if (layout.horizontal) layout.horizontalSpacing else layout.verticalSpacing).coerceIn(4, 16)
            .let { if (it < 8) 8 else it }
        if (!layout.horizontal) {
            Column(Modifier.fillMaxWidth().spacing(spacing)) {
                node.children.forEachIndexed { index, child ->
                    if (child.visible) emitNode(child, "$path.$index")
                }
            }
            return
        }
        if (layout.wrap || children.size > 3) {
            Grid(
                phoneColumns = 2.coerceAtMost(children.size),
                tabletColumns = 3.coerceAtMost(children.size),
                expandedColumns = 4.coerceAtMost(children.size),
                modifier = Modifier.fillMaxWidth().spacing(spacing),
            ) {
                node.children.forEachIndexed { index, child ->
                    if (child.visible) emitNode(child, "$path.$index")
                }
            }
            return
        }
        Row(Modifier.fillMaxWidth().spacing(spacing)) {
            node.children.forEachIndexed { index, child ->
                if (!child.visible) return@forEachIndexed
                val width = child.layoutData
                if (width?.widthHint != null) {
                    Column(Modifier.width(width.widthHint.coerceIn(48, 360))) { emitNode(child, "$path.$index") }
                } else {
                    Column(Modifier.weight(1f).fillMaxWidth()) { emitNode(child, "$path.$index") }
                }
            }
        }
    }

    private fun UiScope.emitFill(node: SwtNode, path: String, layout: SwtLayout) {
        val children = node.children.filter { it.visible }
        if (children.isEmpty()) return
        val spacing = layout.horizontalSpacing.coerceIn(4, 16).let { if (it < 8) 8 else it }
        if (layout.horizontal && children.size > 1) {
            Row(Modifier.fillMaxWidth().spacing(spacing)) {
                node.children.forEachIndexed { index, child ->
                    if (child.visible) {
                        Column(Modifier.weight(1f).fillMaxWidth()) { emitNode(child, "$path.$index") }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().spacing(spacing)) {
                node.children.forEachIndexed { index, child ->
                    if (child.visible) emitNode(child, "$path.$index")
                }
            }
        }
    }

    private fun UiScope.emitLabel(node: SwtNode, path: String) {
        if (node.style and SWT.SEPARATOR != 0) {
            Divider(Modifier.fillMaxWidth())
            return
        }
        val image = node.imageUrl
        if (image != null && node.text.isBlank()) {
            emitImage(node, image)
            return
        }
        if (node.text.isBlank()) return
        var modifier: SduiModifier = Modifier.fillMaxWidth().color(
            node.foreground ?: if (node.data["sdui-muted"] == "true") C_MUTED else C_INK,
        )
        val role = node.data["sdui-role"]
        val size = when {
            role == "title" -> 18
            role == "caption" -> 12
            node.fontSize != null -> (node.fontSize * 4f / 3f).roundToInt().coerceIn(11, 28)
            else -> 15
        }
        modifier = modifier.fontSize(size)
        if (node.bold || node.style and SWT.BOLD != 0 || role == "title" || role == "section") {
            modifier = modifier.bold()
        }
        val action = if (node.hasSelectionListener || node.data.containsKey("sdui-event")) eventAction(node, path) else null
        Text(
            node.text,
            modifier,
            action = action,
        )
    }

    private fun UiScope.emitImage(node: SwtNode, src: String) {
        val height = (node.imageHeight ?: node.height ?: 160).coerceIn(48, 320)
        Image(
            resolveImage(src),
            Modifier.fillMaxWidth().height(height).corner(16),
        )
    }

    private fun UiScope.emitTextField(node: SwtNode, path: String, labelOverride: String?) {
        val key = inputKeyByPath[path] ?: return
        val label = labelOverride?.ifBlank { null }
            ?: node.data["sdui-label"]?.takeIf { it.isNotBlank() }
            ?: node.data["label"]?.takeIf { it.isNotBlank() }
            ?: node.message.takeIf { it.isNotBlank() }
            ?: node.tooltip?.takeIf { it.isNotBlank() }
            ?: "Input"
        val validation = node.data["required"]?.toBooleanStrictOrNull()?.let { required ->
            if (required) Validation(required = true, message = node.data["sdui-required-message"]) else null
        }
        TextField(
            key = key,
            value = node.text,
            modifier = Modifier.fillMaxWidth(),
            label = label,
            validation = validation,
        )
    }

    private fun UiScope.emitCombo(node: SwtNode, path: String, labelOverride: String?) {
        val key = inputKeyByPath[path] ?: return
        val label = labelOverride?.ifBlank { null }
            ?: node.data["sdui-label"]?.takeIf { it.isNotBlank() }
            ?: node.data["label"]?.takeIf { it.isNotBlank() }
            ?: node.tooltip?.takeIf { it.isNotBlank() }
            ?: "Choose"
        val options = node.items.filter { it.isNotBlank() }
        if (options.isEmpty()) {
            TextField(key, value = node.text, modifier = Modifier.fillMaxWidth(), label = label)
            return
        }
        val selected = node.text.takeIf { it in options }
            ?: options.getOrNull(node.selectedIndex)
            ?: options.first()
        Dropdown(
            key = key,
            options = options,
            selected = selected,
            label = label,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    private fun UiScope.emitDate(node: SwtNode, path: String, labelOverride: String?) {
        val key = inputKeyByPath[path] ?: return
        val label = labelOverride?.ifBlank { null }
            ?: node.data["sdui-label"]?.takeIf { it.isNotBlank() }
            ?: node.data["label"]?.takeIf { it.isNotBlank() }
            ?: node.tooltip?.takeIf { it.isNotBlank() }
            ?: "Date"
        DatePicker(
            key = key,
            label = label,
            value = node.date.orEmpty(),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    private fun UiScope.emitSlider(node: SwtNode, path: String, labelOverride: String?) {
        val key = inputKeyByPath[path] ?: return
        val label = labelOverride?.ifBlank { null }
            ?: node.data["sdui-label"]?.takeIf { it.isNotBlank() }
            ?: node.data["label"]?.takeIf { it.isNotBlank() }
            ?: ""
        var min = node.minimum ?: 0f
        var max = node.maximum ?: 100f
        if (min >= max) max = min + 1f
        val value = (node.value ?: min).coerceIn(min, max)
        val step = node.increment?.takeIf { it > 0f } ?: if (node.digits == 0) 1f else 0.1f
        Slider(
            key = key,
            min = min,
            max = max,
            value = value,
            label = label,
            step = step,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    private fun UiScope.emitProgress(node: SwtNode) {
        val min = node.minimum ?: 0f
        val max = node.maximum ?: 100f
        val value = node.value ?: min
        val fraction = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f
        Progress(fraction, Modifier.fillMaxWidth())
    }

    private fun UiScope.emitButton(node: SwtNode, path: String, labelOverride: String?) {
        val style = node.style
        val key = inputKeyByPath[path]
        val text = node.text.ifBlank { labelOverride.orEmpty() }.ifBlank { node.data["sdui-label"].orEmpty() }
        when {
            style and SWT.CHECK != 0 -> {
                Checkbox(key ?: return, label = text, checked = node.selection, modifier = Modifier.fillMaxWidth())
            }
            style and SWT.TOGGLE != 0 -> {
                Switch(key ?: return, label = text, on = node.selection, modifier = Modifier.fillMaxWidth())
            }
            style and SWT.RADIO != 0 -> {
                RadioGroup(
                    key = key ?: return,
                    options = listOf(text.ifBlank { "Option" }),
                    selected = if (node.selection) text.ifBlank { "Option" } else null,
                    label = null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = eventAction(node, path),
                )
            }
            else -> {
                val label = text.ifBlank { "Button" }
                val color = node.background ?: C_PRIMARY
                accentButton(label, Modifier.fillMaxWidth(), color, eventAction(node, path))
            }
        }
    }

    private fun UiScope.emitList(node: SwtNode, path: String, labelOverride: String?) {
        val key = inputKeyByPath[path] ?: return
        val items = node.items.filter { it.isNotBlank() }
        if (items.isEmpty()) {
            emptyState(node.data["empty"] ?: "No items", "📋", C_PRIMARY)
            return
        }
        val label = labelOverride?.ifBlank { null }
            ?: node.data["sdui-label"]?.takeIf { it.isNotBlank() }
            ?: node.data["label"]?.takeIf { it.isNotBlank() }
        if (node.style and SWT.MULTI != 0) {
            Column(Modifier.fillMaxWidth().spacing(6)) {
                items.forEachIndexed { index, item ->
                    Checkbox("$key-$index", label = item, checked = node.selectedIndex == index)
                }
            }
        } else {
            RadioGroup(
                key = key,
                options = items,
                selected = items.getOrNull(node.selectedIndex),
                label = label,
                modifier = Modifier.fillMaxWidth(),
                onClick = if (node.hasSelectionListener) eventAction(node, path) else null,
            )
        }
    }

    private fun UiScope.emitTable(node: SwtNode, path: String) {
        val columns = node.columns.ifEmpty {
            val width = node.rows.maxOfOrNull { it.size } ?: 0
            (0 until width).map { "Column ${it + 1}" }
        }
        if (columns.isEmpty() || node.rows.isEmpty()) {
            emptyState(node.data["empty"] ?: "No rows", "📋", C_PRIMARY)
            return
        }
        Table(
            columns = columns.mapIndexed { index, title ->
                TableColumn("col-${index + 1}", title.ifBlank { "Column ${index + 1}" })
            },
            rows = node.rows.mapIndexed { rowIndex, cells ->
                val values = linkedMapOf<String, String>()
                columns.indices.forEach { columnIndex ->
                    values["col-${columnIndex + 1}"] = cells.getOrNull(columnIndex).orEmpty()
                }
                TableRow("row-${rowIndex + 1}", values)
            },
            selectionKey = node.data["sdui-selection"],
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
