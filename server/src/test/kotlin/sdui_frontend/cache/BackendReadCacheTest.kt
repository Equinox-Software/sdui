package sdui_frontend.cache

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
