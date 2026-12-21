package sdui_frontend.cache

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppScopeTest {

    @Test
    fun `there is no app outside a content request`() = runBlocking {
        assertNull(currentApp())
    }

    @Test
    fun `the app is read from the coroutine context`() = runBlocking {
        assertEquals("posapp", withContext(AppScope("posapp")) { currentApp() })
    }

    @Test
    fun `an inner scope wins over the outer one`() = runBlocking {
        withContext(AppScope("posapp")) {
            assertEquals("posapp", currentApp())
            assertEquals("warehouseapp", withContext(AppScope("warehouseapp")) { currentApp() })
            assertEquals("posapp", currentApp())
        }
    }

    @Test
    fun `the key identifies the scope element`() {
        assertEquals(AppScope.Key, AppScope("x").key)
    }
}
