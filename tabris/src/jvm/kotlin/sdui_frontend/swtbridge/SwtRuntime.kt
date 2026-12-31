package sdui_frontend.swtbridge

import org.eclipse.swt.SWT
import org.eclipse.swt.custom.ScrolledComposite
import org.eclipse.swt.widgets.Button
import org.eclipse.swt.widgets.Combo
import org.eclipse.swt.widgets.Composite
import org.eclipse.swt.widgets.DateTime
import org.eclipse.swt.widgets.List as SwtList
import org.eclipse.swt.widgets.Scale
import org.eclipse.swt.widgets.Shell
import org.eclipse.swt.widgets.Slider
import org.eclipse.swt.widgets.Spinner
import org.eclipse.swt.widgets.TabFolder
import org.eclipse.swt.widgets.Text
import org.eclipse.swt.widgets.Widget
import sdui_frontend.mvvm.PageInput
import sdui_frontend.ui.component.AppComponent
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Executes a headless SWT/Tabris page for one request: applies the submitted
 * page data to the widget tree, dispatches a server-side selection event when
 * the client clicked an event widget, and translates the resulting widget tree
 * to a native SDUI page. Works with plain widget builders as well as compiled
 * Java/Tabris AbstractPage subclasses.
 */
object SwtRuntime {
    private data class Entry(
        val widget: Widget,
        val path: String,
        val kind: SwtKind,
        val inputKey: String?,
        val eventId: String?,
    )

    fun render(
        route: String,
        input: PageInput,
        options: SwtRenderOptions = SwtRenderOptions(route = route),
        title: String? = null,
        subtitle: String? = null,
        build: () -> Shell,
    ): AppComponent {
        val prefix = options.inputPrefix
        val root = build()
        val beforeEntries = scan(root, prefix)
        applyInput(beforeEntries, input)
        val eventToken = input.stringOrNull("__swt_event")
        val beforeTree = SwtNodeMapper.fromWidget(root)
        var dispatched = false
        if (!eventToken.isNullOrBlank()) {
            val target = beforeEntries.firstOrNull { it.eventId == sanitize(eventToken) }
            if (target != null) {
                dispatched = target.widget.fireSelection()
            }
        }
        val afterTree = if (dispatched) SwtNodeMapper.fromWidget(root) else beforeTree
        // A listener that mutated model state (but not the widget tree) needs a
        // fresh build; a classic SWT listener that changed widgets directly is
        // already visible in the current tree.
        val finalRoot: Shell
        val finalTree: SwtNode
        if (eventToken != null && afterTree == beforeTree) {
            finalRoot = build()
            applyInput(scan(finalRoot, prefix), input)
            finalTree = SwtNodeMapper.fromWidget(finalRoot)
        } else {
            finalRoot = root
            finalTree = afterTree
        }
        val pageTitle = title?.takeIf { it.isNotBlank() }
            ?: finalRoot.text.takeIf { it.isNotBlank() }
            ?: finalRoot.getData("sdui-title")?.toString()
            ?: "SWT page"
        val pageSubtitle = subtitle?.takeIf { it.isNotBlank() }
            ?: finalRoot.getData("sdui-subtitle")?.toString()
        val actions = pageActionsOf(finalRoot)
        val page = SwtPage(
            title = pageTitle,
            subtitle = pageSubtitle,
            route = route,
            root = finalTree,
            actions = actions,
        )
        return page.toSdui(options.copy(route = route))
    }

    fun applyInput(root: Shell, input: PageInput, inputPrefix: String = "swt-") {
        applyInput(scan(root, inputPrefix), input)
    }

    fun dispatchEvent(root: Shell, eventId: String, inputPrefix: String = "swt-"): Boolean {
        val target = scan(root, inputPrefix).firstOrNull { it.eventId == sanitize(eventId) } ?: return false
        return target.widget.fireSelection()
    }

    private fun applyInput(entries: List<Entry>, input: PageInput) {
        for (entry in entries) {
            val key = entry.inputKey ?: continue
            if (!input.has(key)) continue
            val value = input.stringOrNull(key) ?: continue
            val widget = entry.widget
            when (widget) {
                is Text -> widget.text = value
                is Combo -> {
                    val found = widget.items.indexOf(value)
                    if (found >= 0) widget.select(found) else if (value.isNotBlank()) widget.text = value
                }
                is Button -> {
                    if (widget.style and (SWT.CHECK or SWT.RADIO or SWT.TOGGLE) != 0) {
                        widget.selection = value == "true" || value == "1" || value == "on"
                    }
                }
                is Scale -> {
                    val number = value.toFloatOrNull()?.roundToInt() ?: continue
                    widget.selection = number.coerceIn(minOf(widget.minimum, widget.maximum), maxOf(widget.minimum, widget.maximum))
                }
                is Spinner -> {
                    val number = value.toFloatOrNull()?.roundToInt() ?: continue
                    widget.selection = number.coerceIn(minOf(widget.minimum, widget.maximum), maxOf(widget.minimum, widget.maximum))
                }
                is DateTime -> {
                    runCatching { LocalDate.parse(value) }.getOrNull()?.let(widget::setDate)
                }
                is SwtList -> {
                    val index = widget.getItems().indexOf(value).takeIf { it >= 0 } ?: value.toIntOrNull() ?: -1
                    widget.setSelection(index)
                }
                else -> Unit
            }
        }
    }

    private fun scan(root: Shell, prefix: String): List<Entry> {
        val entries = mutableListOf<Entry>()
        val usedInputs = linkedSetOf<String>()
        val usedEvents = linkedSetOf<String>()

        fun dataOf(widget: Widget): Map<String, String> {
            val result = linkedMapOf<String, String>()
            widget.dataMap.forEach { (key, value) -> if (value != null) result[key] = value.toString() }
            return result
        }

        fun rawKind(widget: Widget): SwtKind = when (widget) {
            is Shell -> SwtKind.SHELL
            is org.eclipse.swt.widgets.Group -> SwtKind.GROUP
            is ScrolledComposite -> SwtKind.SCROLLED
            is TabFolder -> SwtKind.TAB_FOLDER
            is org.eclipse.swt.widgets.Canvas -> SwtKind.CANVAS
            is org.eclipse.swt.widgets.Table -> SwtKind.TABLE
            is org.eclipse.swt.widgets.Composite -> SwtKind.COMPOSITE
            is org.eclipse.swt.widgets.Label -> SwtKind.LABEL
            is Button -> SwtKind.BUTTON
            is Text -> SwtKind.TEXT
            is Combo -> SwtKind.COMBO
            is DateTime -> SwtKind.DATETIME
            is Slider -> SwtKind.SLIDER
            is Scale -> SwtKind.SCALE
            is Spinner -> SwtKind.SPINNER
            is org.eclipse.swt.widgets.ProgressBar -> SwtKind.PROGRESS
            is SwtList -> SwtKind.LIST
            is org.eclipse.swt.widgets.Separator -> SwtKind.SEPARATOR
            is org.eclipse.swt.widgets.Link -> SwtKind.LINK
            else -> SwtKind.COMPOSITE
        }

        fun isInput(widget: Widget, kind: SwtKind): Boolean = when (kind) {
            SwtKind.TEXT, SwtKind.COMBO, SwtKind.DATETIME, SwtKind.SCALE, SwtKind.SLIDER,
            SwtKind.SPINNER, SwtKind.LIST, SwtKind.TABLE -> true
            SwtKind.BUTTON -> widget.style and (SWT.CHECK or SWT.RADIO or SWT.TOGGLE) != 0
            else -> false
        }

        fun visit(widget: Widget, path: String) {
            val kind = rawKind(widget)
            val data = dataOf(widget)
            val inputKey = if (isInput(widget, kind)) {
                val raw = data["sdui-key"] ?: data["key"] ?: data["sdui-id"] ?: data["id"]
                    ?: "$prefix${kind.name.lowercase().replace('_', '-')}-${path.replace('.', '-')}"
                var key = sanitize(raw)
                var suffix = 2
                while (key in usedInputs) key = sanitize(raw) + "-" + suffix++
                usedInputs.add(key)
                key
            } else {
                null
            }
            val eventId = if (kind != SwtKind.SHELL) {
                val raw = data["sdui-event"] ?: data["sdui-id"] ?: data["id"]
                    ?: "swt-${path.replace('.', '-')}"
                var id = sanitize(raw)
                var suffix = 2
                while (id in usedEvents) id = sanitize(raw) + "-" + suffix++
                usedEvents.add(id)
                id
            } else {
                null
            }
            entries.add(Entry(widget, path, kind, inputKey, eventId))
            when (widget) {
                is TabFolder -> {
                    widget.getItems().forEachIndexed { tabIndex, tab ->
                        val tabPath = "$path.$tabIndex"
                        // TabItem is part of the neutral tree too; keep event ids aligned.
                        val raw = "swt-${tabPath.replace('.', '-')}"
                        var id = sanitize(raw)
                        var suffix = 2
                        while (id in usedEvents) id = sanitize(raw) + "-" + suffix++
                        usedEvents.add(id)
                        tab.control?.let { visit(it, "$tabPath.0") }
                    }
                }
                is ScrolledComposite -> {
                    val content = widget.content ?: widget.children.firstOrNull()
                    if (content != null) visit(content, "$path.0")
                    else widget.children.forEachIndexed { index, child -> visit(child, "$path.$index") }
                }
                is org.eclipse.swt.widgets.Table -> Unit
                is Composite -> widget.children.forEachIndexed { index, child -> visit(child, "$path.$index") }
                else -> Unit
            }
        }

        visit(root, "0")
        return entries
    }

    private fun pageActionsOf(root: Shell): List<SwtPageAction> {
        val raw = root.getData("sdui-actions") ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        val list = raw as? List<SwtPageAction> ?: return emptyList()
        return list.filter { it.visible }
    }

    internal fun sanitize(raw: String): String {
        val cleaned = raw.trim().map { ch ->
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_') ch else '-'
        }.joinToString("").trim('-')
        return cleaned.ifBlank { "swt-item" }
    }
}
