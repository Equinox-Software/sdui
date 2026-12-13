package nyx.sdui.network

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerUrlTest {

    @Test
    fun `adds https for public hosts`() {
        assertEquals("https://sdui.example.com", normalizeServerUrl("sdui.example.com"))
        assertEquals("https://sdui.example.com", normalizeServerUrl("  sdui.example.com/  "))
    }

    @Test
    fun `adds http for local hosts`() {
        assertEquals("http://192.168.1.5:8080", normalizeServerUrl("192.168.1.5:8080"))
        assertEquals("http://localhost:8080", normalizeServerUrl("localhost:8080"))
        assertEquals("http://10.0.2.2", normalizeServerUrl("10.0.2.2"))
    }

    @Test
    fun `keeps an explicit scheme and path`() {
        assertEquals("http://my-server.local:8080/api", normalizeServerUrl("http://my-server.local:8080/api"))
        assertEquals("https://sdui-zeta.vercel.app", normalizeServerUrl("https://sdui-zeta.vercel.app/"))
    }

    @Test
    fun `rejects empty and invalid input`() {
        assertNull(normalizeServerUrl(""))
        assertNull(normalizeServerUrl("   "))
        assertNull(normalizeServerUrl("http://"))
        assertNull(normalizeServerUrl("https://"))
    }
}
