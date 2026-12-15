package nyx.sdui.state

import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageCacheTest {

    private fun page(cacheSeconds: Int?) =
        Component(id = "page", type = ComponentType.TEXT, cacheSeconds = cacheSeconds)

    @Test
    fun `entries are kept per route`() {
        val cache = PageCache()
        cache.put("a", page(60), nowMillis = 1_000)
        cache.put("b", page(60), nowMillis = 2_000)

        assertEquals(1_000, cache["a"]?.loadedAtMillis)
        assertEquals(2_000, cache["b"]?.loadedAtMillis)
        assertNull(cache["c"])
    }

    @Test
    fun `a cached page is usable only inside its cache window`() {
        val cache = PageCache()
        cache.put("a", page(cacheSeconds = 5), nowMillis = 10_000)

        assertTrue(cache.isUsable("a", nowMillis = 10_000))
        assertTrue(cache.isUsable("a", nowMillis = 14_999))
        assertFalse(cache.isUsable("a", nowMillis = 15_001))
    }

    @Test
    fun `pages without cacheSeconds are never shown from cache`() {
        val cache = PageCache()
        cache.put("a", page(cacheSeconds = null), nowMillis = 0)
        cache.put("b", page(cacheSeconds = 0), nowMillis = 0)

        assertFalse(cache.isUsable("a", nowMillis = 0))
        assertFalse(cache.isUsable("b", nowMillis = 0))
        assertFalse(cache.isUsable("missing", nowMillis = 0))
    }

    @Test
    fun `a newer entry replaces the old one and clear drops everything`() {
        val cache = PageCache()
        cache.put("a", page(60), nowMillis = 1)
        cache.put("a", page(60), nowMillis = 2)
        assertEquals(2, cache["a"]?.loadedAtMillis)

        cache.clear()
        assertNull(cache["a"])
    }

    @Test
    fun `the cache is bounded and drops the least recently used page`() {
        val cache = PageCache(maxEntries = 3)
        cache.put("a", page(60), nowMillis = 1)
        cache.put("b", page(60), nowMillis = 2)
        cache.put("c", page(60), nowMillis = 3)
        // Using "a" again makes "b" the oldest entry.
        cache["a"]
        cache.put("d", page(60), nowMillis = 4)

        assertNull(cache["b"])
        assertEquals(1, cache["a"]?.loadedAtMillis)
        assertEquals(3, cache["c"]?.loadedAtMillis)
        assertEquals(4, cache["d"]?.loadedAtMillis)
    }

    @Test
    fun `a non-positive capacity is rejected`() {
        assertFailsWith<IllegalArgumentException> { PageCache(maxEntries = 0) }
    }
}
