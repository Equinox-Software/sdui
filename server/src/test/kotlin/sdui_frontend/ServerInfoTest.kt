package sdui_frontend

import sdui_frontend.plugins.ServerRuntime
import sdui_frontend.plugins.SduiVersion
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServerInfoTest {

    private val start = Instant.parse("2026-12-21T10:00:00Z")

    @Test
    fun `start time is formatted in UTC`() {
        assertEquals("2026-12-21 10:00 UTC", ServerRuntime(start).startedAtText())
    }

    @Test
    fun `uptime shows minutes and seconds under an hour`() {
        assertEquals("0m 0s", ServerRuntime(start).uptimeText(start))
        assertEquals("5m 7s", ServerRuntime(start).uptimeText(start.plusSeconds(307)))
        assertEquals("59m 59s", ServerRuntime(start).uptimeText(start.plusSeconds(3599)))
    }

    @Test
    fun `uptime shows hours and minutes under a day`() {
        assertEquals("1h 0m", ServerRuntime(start).uptimeText(start.plusSeconds(3600)))
        assertEquals("1h 2m", ServerRuntime(start).uptimeText(start.plusSeconds(3720)))
        assertEquals("23h 59m", ServerRuntime(start).uptimeText(start.plusSeconds(86399)))
    }

    @Test
    fun `uptime shows days hours and minutes`() {
        assertEquals("1d 0h 0m", ServerRuntime(start).uptimeText(start.plusSeconds(86400)))
        assertEquals("2d 3h 4m", ServerRuntime(start).uptimeText(start.plusSeconds(2 * 86400 + 3 * 3600 + 4 * 60 + 5)))
    }

    @Test
    fun `info carries version runtime and demo flag`() {
        val info = ServerRuntime(start).info(demoData = true)

        assertEquals(SduiVersion.SERVER, info.serverVersion)
        assertEquals(SduiVersion.API, info.apiVersion)
        assertEquals("2026-12-21 10:00 UTC", info.startedAt)
        assertEquals(true, info.demoData)
        assertTrue(info.uptime.isNotBlank())
    }
}
