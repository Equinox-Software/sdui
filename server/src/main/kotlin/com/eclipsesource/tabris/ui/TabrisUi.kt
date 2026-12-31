package com.eclipsesource.tabris.ui

import org.eclipse.swt.widgets.Composite

/** Headless Tabris page data store. */
open class PageData {
    private val values = linkedMapOf<String, Any?>()

    fun <T> get(key: String, type: Class<T>): T? = values[key]?.let { type.cast(it) }
    fun get(key: String): Any? = values[key]
    @Suppress("UNCHECKED_CAST")
    fun <T> get(key: String, defaultValue: T): T = (values[key] as? T) ?: defaultValue
    fun put(key: String, value: Any?): Any? = values.put(key, value)
    fun remove(key: String): Any? = values.remove(key)
    fun clear() = values.clear()
    fun isEmpty(): Boolean = values.isEmpty()
    fun hasKey(key: String): Boolean = values.containsKey(key)
    fun keys(): Set<String> = values.keys
}

/** Tabris page base class: createContent builds the SWT widget tree on the backend. */
abstract class AbstractPage {
    open var title: String? = null
    open fun createContent(parent: Composite, data: PageData) {
        createContent(parent)
    }
    open fun createContent(parent: Composite) = Unit
    open fun onShow() = Unit
    open fun onHide() = Unit
    open fun onDispose() = Unit
}

interface Page {
    fun createContent(parent: Composite, data: PageData)
}

open class PageConfiguration {
    var id: String? = null
    var title: String? = null
    var pageClass: Class<out AbstractPage>? = null
    var image: String? = null
}

open class ActionConfiguration {
    var id: String? = null
    var title: String? = null
    var image: String? = null
    var visible: Boolean = true
    var enabled: Boolean = true
}

open class UIConfiguration {
    var pageTitle: String? = null
    private val actions = mutableListOf<ActionConfiguration>()

    fun getActions(): List<ActionConfiguration> = actions
    fun addActionConfiguration(configuration: ActionConfiguration) {
        actions.add(configuration)
    }
    fun addPageConfiguration(configuration: PageConfiguration) = Unit
}

open class UI {
    val pageData: PageData = PageData()
    fun getUiConfiguration(): UIConfiguration = UIConfiguration()
    fun openPage(id: String) = Unit
    fun openPage(id: String, data: PageData) = Unit
    fun closePage() = Unit
}
