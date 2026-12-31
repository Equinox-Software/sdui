package org.eclipse.swt.widgets

import org.eclipse.swt.SWT
import org.eclipse.swt.events.Event
import org.eclipse.swt.events.Listener
import org.eclipse.swt.events.ModifyEvent
import org.eclipse.swt.events.ModifyListener
import org.eclipse.swt.events.PaintListener
import org.eclipse.swt.events.SelectionEvent
import org.eclipse.swt.events.SelectionListener
import org.eclipse.swt.events.VerifyEvent
import org.eclipse.swt.events.VerifyListener
import org.eclipse.swt.graphics.Color
import org.eclipse.swt.graphics.Font
import org.eclipse.swt.graphics.Image
import org.eclipse.swt.graphics.Point
import org.eclipse.swt.graphics.Rectangle
import org.eclipse.swt.layout.Layout
import java.time.LocalDate

/** Headless display singleton: no native handles, just a registry of shells. */
open class Display private constructor() {
    private val shellList = mutableListOf<Shell>()
    private var disposed = false
    private var active: Shell? = null

    fun dispose() {
        disposed = true
        shellList.clear()
    }

    fun isDisposed(): Boolean = disposed

    fun getShells(): Array<Shell> = shellList.toTypedArray()
    fun getActiveShell(): Shell? = active
    fun getSystemColor(id: Int): Color = Color(null, 240, 240, 240)
    fun getSystemFont(): Font = Font(this, "System", 10, 0)
    fun beep() = Unit
    fun syncExec(runnable: Runnable?) {
        runnable?.run()
    }
    fun asyncExec(runnable: Runnable?) {
        runnable?.run()
    }
    fun timerExec(milliseconds: Int, runnable: Runnable?) = Unit
    fun readAndDispatch(): Boolean = false
    fun sleep() = Unit
    fun getCursorLocation(): Point = Point()
    fun getThread(): Thread = Thread.currentThread()

    internal fun register(shell: Shell) {
        if (shell !in shellList) shellList.add(shell)
        active = shell
    }

    internal fun unregister(shell: Shell) {
        shellList.remove(shell)
        if (active === shell) active = shellList.lastOrNull()
    }

    companion object {
        private val instance = Display()

        @JvmStatic
        fun getDefault(): Display = instance
    }
}

/** Base of every widget: text, image, style, data and listeners. */
open class Widget internal constructor(
    var parent: Composite?,
    val style: Int,
) {
    open var text: String = ""
    open var image: Image? = null
    internal val dataMap: MutableMap<String, Any?> = linkedMapOf()
    internal var disposedFlag: Boolean = false
    private val storedListeners = mutableListOf<StoredListener>()

    internal data class StoredListener(val type: Int, val listener: Any)

    open val display: Display
        get() = parent?.display ?: Display.getDefault()

    open val shell: Shell
        get() = parent?.shell ?: error("Widget has no shell")

    fun getData(): Any? = dataMap["__value__"]
    fun setData(value: Any?) {
        if (value == null) dataMap.remove("__value__") else dataMap["__value__"] = value
    }
    fun getData(key: String): Any? = dataMap[key]
    fun setData(key: String, value: Any?) {
        if (value == null) dataMap.remove(key) else dataMap[key] = value
    }
    fun isDisposed(): Boolean = disposedFlag
    fun dispose() {
        disposedFlag = true
    }

    fun getListeners(eventType: Int): Array<Any> =
        storedListeners.filter { it.type == eventType }.map { it.listener }.toTypedArray()

    fun addListener(eventType: Int, listener: Listener?) {
        if (listener != null) storedListeners.add(StoredListener(eventType, listener))
    }

    fun removeListener(eventType: Int, listener: Listener?) {
        storedListeners.removeAll { it.type == eventType && it.listener == listener }
    }

    fun addDisposeListener(listener: Listener?) = Unit
    fun removeDisposeListener(listener: Listener?) = Unit

    fun addSelectionListener(listener: SelectionListener?) {
        if (listener != null) storedListeners.add(StoredListener(SWT.Selection, listener))
    }

    fun removeSelectionListener(listener: SelectionListener?) {
        storedListeners.removeAll { it.type == SWT.Selection && it.listener == listener }
    }

    fun addModifyListener(listener: ModifyListener?) {
        if (listener != null) storedListeners.add(StoredListener(SWT.Modify, listener))
    }

    fun removeModifyListener(listener: ModifyListener?) {
        storedListeners.removeAll { it.type == SWT.Modify && it.listener == listener }
    }

    fun addVerifyListener(listener: VerifyListener?) {
        if (listener != null) storedListeners.add(StoredListener(SWT.Verify, listener))
    }

    fun removeVerifyListener(listener: VerifyListener?) {
        storedListeners.removeAll { it.type == SWT.Verify && it.listener == listener }
    }

    fun hasListener(eventType: Int): Boolean = storedListeners.any { it.type == eventType }

    fun hasSelectionListener(): Boolean =
        storedListeners.any { it.type == SWT.Selection || it.type == SWT.DefaultSelection }

    fun getListenerCount(): Int = storedListeners.size

    open fun fireSelection(): Boolean {
        val matching = storedListeners.filter { it.type == SWT.Selection || it.type == SWT.DefaultSelection }
        if (matching.isEmpty()) return false
        val event = SelectionEvent(this)
        matching.forEach { stored ->
            when (val listener = stored.listener) {
                is SelectionListener -> listener.widgetSelected(event)
                is Listener -> listener.handleEvent(event)
            }
        }
        return true
    }

    open fun fireModify(): Boolean {
        val matching = storedListeners.filter { it.type == SWT.Modify }
        if (matching.isEmpty()) return false
        val event = ModifyEvent(this)
        matching.forEach { stored ->
            when (val listener = stored.listener) {
                is ModifyListener -> listener.modifyText(event)
                is Listener -> listener.handleEvent(event)
            }
        }
        return true
    }

    fun checkSubclass() = Unit
    fun checkWidget() = Unit
    fun reskin() = Unit
}

/** Base of every visible control with bounds and colours. */
open class Control internal constructor(
    parent: Composite?,
    style: Int,
) : Widget(parent, style) {
    var bounds: Rectangle = Rectangle()
    var enabled: Boolean = true
    var visible: Boolean = true
    var toolTipText: String? = null
    var layoutData: Any? = null
    var foreground: Color? = null
    var background: Color? = null
    var font: Font? = null

    fun setBounds(x: Int, y: Int, width: Int, height: Int) {
        bounds = Rectangle(x, y, width, height)
    }
    fun setSize(width: Int, height: Int) {
        bounds = Rectangle(bounds.x, bounds.y, width, height)
    }
    fun setLocation(x: Int, y: Int) {
        bounds = Rectangle(x, y, bounds.width, bounds.height)
    }
    fun getSize(): Point = Point(bounds.width, bounds.height)
    fun getLocation(): Point = Point(bounds.x, bounds.y)
    fun pack() = Unit
    fun redraw() = Unit
    fun update() = Unit
    fun moveAbove(control: Control?) = Unit
    fun moveBelow(control: Control?) = Unit
    fun setFocus() = Unit
    fun getMonitor() = Unit
    fun setCursor(cursor: Any?) = Unit
    fun addPaintListener(listener: PaintListener?) {
        if (listener != null) addListener(SWT.Paint, Listener { listener.paintControl(it) })
    }
    fun removePaintListener(listener: PaintListener?) = Unit
}

/** Container of controls with an optional SWT layout. */
open class Composite @JvmOverloads constructor(
    parent: Composite? = null,
    style: Int = SWT.NONE,
) : Control(parent, style) {
    private val childList = mutableListOf<Control>()
    var layout: Layout? = null

    init {
        parent?.addChildInternal(this)
    }

    fun addChildInternal(child: Control) {
        if (child !in childList) childList.add(child)
    }

    val children: Array<Control>
        get() = childList.toTypedArray()

    fun getChildCount(): Int = childList.size
    fun indexOf(control: Control): Int = childList.indexOf(control)
    fun layout() = Unit
    fun layout(requestLayout: Boolean) = Unit
    fun setLayoutDeferred(deferred: Boolean) = Unit
    fun isLayoutDeferred(): Boolean = false
}

open class Shell @JvmOverloads constructor(
    display: Display? = Display.getDefault(),
    style: Int = SWT.NONE,
) : Composite(null, style) {
    private var opened = false

    constructor(parent: Composite?, style: Int) : this(parent?.display ?: Display.getDefault(), style)

    override val shell: Shell get() = this

    override fun fireSelection(): Boolean = false

    fun open() {
        opened = true
        display.register(this)
    }
    fun close() {
        opened = false
        display.unregister(this)
    }
    fun isVisible(): Boolean = opened
    fun setMinimized(minimized: Boolean) = Unit
    fun setMaximized(maximized: Boolean) = Unit
}

open class Group @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Composite(parent, style)

open class Label @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Control(parent, style) {
    var alignment: Int = SWT.LEFT

    init {
        parent?.addChildInternal(this)
    }
}

open class Button @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.PUSH,
) : Control(parent, style) {
    var selection: Boolean = false

    init {
        parent?.addChildInternal(this)
    }
}

open class Text @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.SINGLE,
) : Control(parent, style) {
    var message: String = ""
    var editable: Boolean = true
    var textLimit: Int = 0
    var echoChar: Char = '\u0000'

    init {
        parent?.addChildInternal(this)
    }

    fun setSelection(start: Int) = Unit
    fun setSelection(start: Int, end: Int) = Unit
    fun selectAll() = Unit
    fun append(string: String) {
        text += string
    }
    fun insert(string: String) {
        text += string
    }
    fun getLineCount(): Int = text.count { it == '\n' } + 1
    fun getLineDelimiter(): String = "\n"
}

open class Combo @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.DROP_DOWN,
) : Control(parent, style) {
    private var optionList: MutableList<String> = mutableListOf()
    private var selected: Int = -1
    var visibleItemCount: Int = 5
    var textLimit: Int = 0

    init {
        parent?.addChildInternal(this)
    }

    var items: Array<String>
        get() = optionList.toTypedArray()
        set(value) {
            optionList = value.toMutableList()
            if (selected >= optionList.size) selected = -1
        }

    override var text: String
        get() = super.text
        set(value) {
            super.text = value
            selected = optionList.indexOf(value)
        }

    fun add(item: String) {
        optionList.add(item)
    }
    fun removeAll() {
        optionList.clear()
        selected = -1
    }
    fun getItemCount(): Int = optionList.size
    fun getItem(index: Int): String = optionList[index]
    fun indexOf(string: String): Int = optionList.indexOf(string)
    fun getSelectionIndex(): Int = selected
    fun select(index: Int) {
        if (index in optionList.indices) {
            selected = index
            super.text = optionList[index]
        } else if (index == -1) {
            selected = -1
        }
    }
    fun setSelection(index: Int) = select(index)
    fun deselectAll() = Unit
}

open class CCombo @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Combo(parent, style)

open class DateTime @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.DATE,
) : Control(parent, style) {
    private var value: LocalDate = LocalDate.of(2026, 1, 1)

    init {
        parent?.addChildInternal(this)
    }

    fun getYear(): Int = value.year
    fun getMonth(): Int = value.monthValue - 1
    fun getDay(): Int = value.dayOfMonth
    fun setDate(year: Int, month: Int, day: Int) {
        value = runCatching { LocalDate.of(year, month + 1, day) }.getOrDefault(value)
    }
    fun setDate(date: LocalDate) {
        value = date
    }
    fun getDate(): LocalDate = value
    fun getDayOfWeek(): Int = value.dayOfWeek.value
    fun setDay(day: Int) {
        value = value.withDayOfMonth(day.coerceIn(1, value.lengthOfMonth()))
    }
    fun setMonth(month: Int) {
        value = value.withMonth((month + 1).coerceIn(1, 12))
    }
    fun setYear(year: Int) {
        value = value.withYear(year)
    }
    fun setTime(hours: Int, minutes: Int, seconds: Int) = Unit
    fun getHours(): Int = 0
    fun getMinutes(): Int = 0
    fun getSeconds(): Int = 0
    fun setFormat(format: String) = Unit
}

open class Scale @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.HORIZONTAL,
) : Control(parent, style) {
    var minimum: Int = 0
    var maximum: Int = 100
    var selection: Int = 0
    var increment: Int = 1
    var pageIncrement: Int = 10
    var digits: Int = 0

    init {
        parent?.addChildInternal(this)
    }
}

open class Slider @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.HORIZONTAL,
) : Scale(parent, style) {
    var thumb: Int = 10
}

open class Spinner @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.SINGLE,
) : Control(parent, style) {
    var minimum: Int = 0
    var maximum: Int = 100
    var selection: Int = 0
        set(value) {
            field = value
            text = value.toString()
        }
    var increment: Int = 1
    var pageIncrement: Int = 10
    var digits: Int = 0

    init {
        parent?.addChildInternal(this)
    }

    fun setValues(minimum: Int, maximum: Int, increment: Int, pageIncrement: Int, digits: Int) {
        this.minimum = minimum
        this.maximum = maximum
        this.increment = increment
        this.pageIncrement = pageIncrement
        this.digits = digits
        if (selection !in minimum..maximum) selection = minimum
        text = selection.toString()
    }
}

open class ProgressBar @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.HORIZONTAL,
) : Control(parent, style) {
    var minimum: Int = 0
    var maximum: Int = 100
    var selection: Int = 0
    var state: Int = 0

    init {
        parent?.addChildInternal(this)
    }
}

open class List @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.SINGLE,
) : Control(parent, style) {
    private var itemList: MutableList<String> = mutableListOf()
    private var selectedIndex: Int = -1
    var topIndex: Int = 0

    init {
        parent?.addChildInternal(this)
    }

    fun getItems(): Array<String> = itemList.toTypedArray()
    fun setItems(items: Array<String>) {
        itemList = items.toMutableList()
        selectedIndex = -1
    }
    fun add(item: String) {
        itemList.add(item)
    }
    fun add(item: String, index: Int) {
        itemList.add(index, item)
    }
    fun removeAll() {
        itemList.clear()
        selectedIndex = -1
    }
    fun getItemCount(): Int = itemList.size
    fun getItem(index: Int): String = itemList[index]
    fun indexOf(string: String): Int = itemList.indexOf(string)
    fun getSelectionIndex(): Int = selectedIndex
    fun setSelection(index: Int) {
        if (index in itemList.indices || index == -1) selectedIndex = index
    }
    fun select(index: Int) = setSelection(index)
    fun deselect(index: Int) {
        if (selectedIndex == index) selectedIndex = -1
    }
    fun deselectAll() {
        selectedIndex = -1
    }
    fun selectAll() = Unit
    fun getSelectionIndices(): IntArray = if (selectedIndex >= 0) intArrayOf(selectedIndex) else intArrayOf()
    fun getSelection(): Array<String> = if (selectedIndex in itemList.indices) arrayOf(itemList[selectedIndex]) else emptyArray()
    fun showSelection() = Unit
    fun setMultiple(multiple: Boolean) = Unit
}

open class TableColumn @JvmOverloads constructor(
    parent: Table?,
    style: Int = SWT.NONE,
) : Widget(parent, style) {
    var width: Int = 100
    var alignment: Int = SWT.LEFT
    var toolTipText: String? = null
    var resizable: Boolean = true

    init {
        parent?.addColumn(this)
    }
}

open class TableItem @JvmOverloads constructor(
    parent: Table?,
    style: Int = SWT.NONE,
) : Widget(parent, style) {
    private val cells: MutableList<String> = mutableListOf()
    var checked: Boolean = false

    init {
        parent?.addItem(this)
    }
    fun getText(index: Int): String = cells.getOrNull(index).orEmpty()
    fun getCellTexts(): Array<String> = cells.toTypedArray()
    fun setText(index: Int, value: String) {
        while (cells.size <= index) cells.add("")
        cells[index] = value
        text = cells.firstOrNull().orEmpty()
    }
    fun setText(values: Array<String>) {
        cells.clear()
        cells.addAll(values)
        text = cells.firstOrNull().orEmpty()
    }
}

open class Table @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Composite(parent, style) {
    private val columnList = mutableListOf<TableColumn>()
    private val itemList = mutableListOf<TableItem>()
    var headerVisible: Boolean = false
    var linesVisible: Boolean = false

    internal fun addColumn(column: TableColumn) {
        if (column !in columnList) columnList.add(column)
    }
    internal fun addItem(item: TableItem) {
        if (item !in itemList) itemList.add(item)
    }
    fun getColumns(): Array<TableColumn> = columnList.toTypedArray()
    fun getColumnCount(): Int = columnList.size
    fun getColumn(index: Int): TableColumn = columnList[index]
    fun getItems(): Array<TableItem> = itemList.toTypedArray()
    fun getItemCount(): Int = itemList.size
    fun getItem(index: Int): TableItem = itemList[index]
    fun indexOf(column: TableColumn): Int = columnList.indexOf(column)
    fun indexOf(item: TableItem): Int = itemList.indexOf(item)
    fun setItemCount(count: Int) = Unit
    fun clearAll() {
        itemList.clear()
    }
    fun removeAll() {
        itemList.clear()
    }
    fun clear(index: Int) = Unit
    fun getSelection(): Array<TableItem> = emptyArray()
    fun getSelectionIndex(): Int = -1
    fun setSelection(index: Int) = Unit
    fun select(index: Int) = Unit
    fun deselectAll() = Unit
    fun showSelection() = Unit
    fun showItem(item: TableItem?) = Unit
    fun setRedraw(redraw: Boolean) = Unit
}

open class TabItem @JvmOverloads constructor(
    parent: TabFolder?,
    style: Int = SWT.NONE,
) : Widget(parent, style) {
    var control: Control? = null

    init {
        parent?.addTab(this)
    }
    fun setToolTipText(value: String?) = Unit
}

open class TabFolder @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Composite(parent, style) {
    private val tabList = mutableListOf<TabItem>()
    private var selected: Int = 0

    internal fun addTab(item: TabItem) {
        if (item !in tabList) tabList.add(item)
    }
    fun getItems(): Array<TabItem> = tabList.toTypedArray()
    fun getItemCount(): Int = tabList.size
    fun getItem(index: Int): TabItem = tabList[index]
    fun indexOf(item: TabItem): Int = tabList.indexOf(item)
    fun getSelectionIndex(): Int = selected
    fun setSelection(index: Int) {
        if (index in tabList.indices) selected = index
    }
    fun getSelection(): Array<TabItem> = tabList.getOrNull(selected)?.let { arrayOf(it) } ?: emptyArray()
}

open class Separator @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.HORIZONTAL,
) : Control(parent, style) {
    init {
        parent?.addChildInternal(this)
    }
}

open class Canvas @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Composite(parent, style)

open class Link @JvmOverloads constructor(
    parent: Composite?,
    style: Int = SWT.NONE,
) : Control(parent, style) {
    init {
        parent?.addChildInternal(this)
    }
}
