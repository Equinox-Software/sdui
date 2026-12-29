package sdui_frontend

import sdui_frontend.plugins.newRequestId
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RequestIdTest {

    private val uuidV4 = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun `generated request ids are valid unique version 4 uuids`() {
        val ids = (0 until 1_000).map { newRequestId() }
        assertEquals(1_000, ids.toSet().size)
        for (id in ids) {
            assertTrue(uuidV4.matches(id), id)
            val parsed = UUID.fromString(id)
            assertEquals(4, parsed.version())
            assertEquals(2, parsed.variant())
        }
    }

    @Test
    fun `concurrent request id generation stays unique`() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 8).map {
                Callable { (0 until 500).map { newRequestId() } }
            }
            val ids = pool.invokeAll(tasks).flatMap { it.get() }
            assertEquals(4_000, ids.size)
            assertEquals(4_000, ids.toSet().size)
        } finally {
            pool.shutdownNow()
        }
    }
}
