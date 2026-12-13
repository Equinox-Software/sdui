package nyx.sdui.logging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppLogTest {

    @Test
    fun `keeps the most recent entries`() {
        repeat(600) { index ->
            AppLog.log("line $index")
        }

        val snapshot = AppLog.snapshot()

        assertEquals(500, snapshot.size)
        assertEquals("line 599", snapshot.last())
        assertTrue(AppLog.asText().startsWith("line 100"))
    }
}
