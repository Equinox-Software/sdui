package sdui_frontend.cache

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import sdui_frontend.cache.AppCachePolicy
import sdui_frontend.cache.AppCaches
import sdui_frontend.cache.BackendReadCache
import sdui_frontend.cache.AppScope
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BackendReadCacheTest {

    private var now = 0L
    private val cache = BackendReadCache(clock = { now })
    private var loads = 0

    private suspend fun read(): Int = cache.cached("products") {
        loads++
        loads
    }

    @AfterTest
    fun tearDown() = AppCaches.reset()

    @Test
    fun `reads are cached per app within the ttl`() = runBlocking {
        AppCaches.configure(mapOf("posapp" to AppCachePolicy(backendSeconds = 5)))

        withContext(AppScope("posapp")) {
            assertEquals(1, read())
            assertEquals(1, read())
            now = 5_001
            assertEquals(2, read())
        }
    }

    @Test
    fun `apps do not share entries`() = runBlocking {
        withContext(AppScope("posapp")) { assertEquals(1, read()) }
        withContext(AppScope("deliveryapp")) { assertEquals(2, read()) }
        withContext(AppScope("posapp")) { assertEquals(1, read()) }
    }

    @Test
    fun `argument keys are structured and cannot collide`() = runBlocking {
        AppCaches.configure(mapOf("posapp" to AppCachePolicy(backendSeconds = 5)))
        withContext(AppScope("posapp")) {
            assertEquals(1, cache.cached("m", listOf("a|b")) { 1 })
            assertEquals(2, cache.cached("m", listOf("a", "b")) { 2 })
            assertEquals(3, cache.cached("m", listOf(null)) { 3 })
            assertEquals(4, cache.cached("m", listOf("null")) { 4 })
            assertEquals(1, cache.cached("m", listOf("a|b")) { 99 })
        }
    }

    @Test
    fun `ttl starts after a slow load finishes`() = runBlocking {
        AppCaches.configure(mapOf("posapp" to AppCachePolicy(backendSeconds = 5)))
        now = 1_000
        withContext(AppScope("posapp")) {
            var loadCount = 0
            assertEquals(42, cache.cached("slow") {
                now += 4_000
                loadCount++
                42
            })
            assertEquals(42, cache.cached("slow") {
                loadCount++
                99
            })
            assertEquals(1, loadCount)
            now = 1_000 + 4_000 + 5_001
            assertEquals(99, cache.cached("slow") {
                loadCount++
                99
            })
            assertEquals(2, loadCount)
        }
    }

    @Test
    fun `without an app or with caching disabled every read hits the backend`() = runBlocking {
        assertEquals(1, read())
        assertEquals(2, read())

        AppCaches.configure(mapOf("posapp" to AppCachePolicy(backendSeconds = 0)))
        withContext(AppScope("posapp")) {
            assertEquals(3, read())
            assertEquals(4, read())
        }
    }
}
