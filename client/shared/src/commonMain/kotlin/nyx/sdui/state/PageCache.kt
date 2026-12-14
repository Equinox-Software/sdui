package nyx.sdui.state

import nyx.sdui.components.base.Component

/**
 * Last successfully loaded page per route, used to show a saved copy when the
 * server becomes unreachable. A route's own `cacheSeconds` metadata decides
 * how long its entry may be shown (see [isUsable]).
 */
class PageCache {

    data class Entry(val page: Component, val loadedAtMillis: Long)

    private val entries = mutableMapOf<String, Entry>()

    fun put(route: String, page: Component, nowMillis: Long) {
        entries[route] = Entry(page, nowMillis)
    }

    operator fun get(route: String): Entry? = entries[route]

    /** True when [route] has a cached page that is still within its cacheSeconds window. */
    fun isUsable(route: String, nowMillis: Long): Boolean {
        val entry = entries[route] ?: return false
        val allowedSeconds = entry.page.cacheSeconds ?: return false
        return allowedSeconds > 0 && nowMillis - entry.loadedAtMillis <= allowedSeconds * 1000L
    }

    fun clear() = entries.clear()
}
