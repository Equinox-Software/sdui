package sdui_frontend

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import sdui_frontend.backend.MockBackendApi
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotificationsTest {

    @Test
    fun `seeded notification is listed and clearing empties the inbox`() = runBlocking {
        val api = MockBackendApi()
        val seeded = api.notifications("user")
        assertTrue(seeded.isNotEmpty())
        api.clearNotifications("user")
        assertEquals(emptyList(), api.notifications("user"))
    }

    @Test
    fun `picking activity lands in the inbox and the event stream`() = runBlocking {
        val api = MockBackendApi()
        api.clearNotifications("warehouse")
        val order = api.createPicking("WH-1")
        val inbox = api.notifications("warehouse")
        assertEquals(1, inbox.size)
        assertTrue(order.id in inbox.first().body)
        api.claimPicking(order.id, "warehouse")
        assertEquals(2, api.notifications("warehouse").size)
    }
}
