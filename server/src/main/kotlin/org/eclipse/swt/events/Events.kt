package org.eclipse.swt.events

import org.eclipse.swt.widgets.Widget

open class Event {
    var widget: Widget? = null
    var text: String? = null
    var detail: Int = 0
    var button: Int = 0
    var keyCode: Int = 0
    var character: Char = '\u0000'
    var doit: Boolean = true
    var x: Int = 0
    var y: Int = 0
    var data: Any? = null
}

fun interface Listener {
    fun handleEvent(event: Event)
}

open class SelectionEvent(widget: Widget?) : Event() {
    var item: Any? = null
    var stateMask: Int = 0
    var start: Int = 0
    var end: Int = 0

    init {
        this.widget = widget
    }
}

interface SelectionListener {
    fun widgetSelected(event: SelectionEvent)
    fun widgetDefaultSelected(event: SelectionEvent)
}

open class SelectionAdapter : SelectionListener {
    override fun widgetSelected(event: SelectionEvent) = Unit
    override fun widgetDefaultSelected(event: SelectionEvent) = Unit
}

open class ModifyEvent(widget: Widget?) : Event() {
    init {
        this.widget = widget
    }
}

fun interface ModifyListener {
    fun modifyText(event: ModifyEvent)
}

open class VerifyEvent(widget: Widget?) : Event() {
    var start: Int = 0
    var end: Int = 0

    init {
        this.widget = widget
    }
}

fun interface VerifyListener {
    fun verifyText(event: VerifyEvent)
}

fun interface PaintListener {
    fun paintControl(event: Event)
}
