package nyx.sdui.state

import nyx.sdui.components.base.Component

/**
 * Last successfully loaded page per route, used to show a saved copy when the
 * server becomes unreachable. A route's own `cacheSeconds` metadata decides
 * how long its entry may be shown (see [isUsable]).
 *
 * Bounded like an LRU cache: a long session that visits many routes must not
 * keep every page tree in memory forever. Insertion order of the map is the
 * recency order (oldest first), which works on every target - unlike
 * subclassing `LinkedHashMap`, which is final outside the JVM.
 */
class PageCache(private val maxEntries: Int = DEFAULT_MAX_ENTRIES) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive (was $maxEntries)" }
    }

    data class Entry(val page: Component, val loadedAtMillis: Long)

    private val entries = mutableMapOf<String, Entry>()

    fun put(route: String, page: Component, nowMillis: Long) {
        entries.remove(route)
        entries[route] = Entry(page, nowMillis)
        evictIfFull()
    }

    operator fun get(route: String): Entry? {
        val entry = entries.remove(route) ?: return null
        // Re-insert at the end: the map's order is the recency order.
        entries[route] = entry
        return entry
    }

    /** True when [route] has a cached page that is still within its cacheSeconds window. */
    fun isUsable(route: String, nowMillis: Long): Boolean {
        val entry = get(route) ?: return false
        val allowedSeconds = entry.page.cacheSeconds ?: return false
        return allowedSeconds > 0 && nowMillis - entry.loadedAtMillis <= allowedSeconds * 1000L
    }

    fun clear() = entries.clear()

    private fun evictIfFull() {
        while (entries.size > maxEntries) {
            entries.remove(entries.keys.first())
        }
    }

    companion object {
        /** Enough for a deep navigation session without keeping old trees forever. */
        const val DEFAULT_MAX_ENTRIES = 32
    }
}
