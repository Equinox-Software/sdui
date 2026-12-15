package sdui_frontend.cache

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AppCachesTest {

    @AfterTest
    fun tearDown() = AppCaches.reset()

    @Test
    fun `apps map from module names and fall back to the default policy`() {
        assertEquals("posapp", AppCaches.appForModule("pos"))
        assertEquals(null, AppCaches.appForModule(null))
        assertEquals(AppCaches.forApp("default"), AppCaches.forApp("unknownapp"))
        assertEquals(60, AppCaches.forModule("pos").clientSeconds)
        assertEquals(0, AppCaches.forModule(null).clientSeconds)
    }

    @Test
    fun `environment overrides individual policy fields per app`() {
        val policies = AppCaches.fromEnvironment(
            mapOf(
                "SDUI_CACHE_POSAPP_CLIENT_SECONDS" to "15",
                "SDUI_CACHE_DELIVERYAPP_BACKEND_SECONDS" to "0",
                "SDUI_CACHE_POSAPP_BACKEND_SECONDS" to "not-a-number",
            ),
        )

        assertEquals(AppCachePolicy(backendSeconds = 2, clientSeconds = 15), policies["posapp"])
        assertEquals(AppCachePolicy(backendSeconds = 0, clientSeconds = 120), policies["deliveryapp"])
        // Unconfigured apps keep their defaults.
        assertEquals(AppCachePolicy(backendSeconds = 5, clientSeconds = 120), policies["revenueapp"])
    }

    @Test
    fun `configure replaces policies for the given apps only`() {
        AppCaches.configure(mapOf("posapp" to AppCachePolicy(backendSeconds = 0, clientSeconds = 1)))

        assertEquals(AppCachePolicy(backendSeconds = 0, clientSeconds = 1), AppCaches.forApp("posapp"))
        assertEquals(AppCaches.forApp("default").clientSeconds, AppCaches.forApp("unknownapp").clientSeconds)
    }
}
