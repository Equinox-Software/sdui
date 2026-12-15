package sdui_frontend

import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The web client's SSE subscription sends cache/reconnect headers
 * (`Cache-Control`, `Last-Event-ID`, `X-Requested-With`) that a plain fetch
 * never sends. If CORS does not allow them, the preflight for the events
 * endpoints fails with 403 and no `Access-Control-Allow-Origin`, and the browser
 * silently blocks live notifications. Pin the preflight contract here.
 */
class CorsPreflightTest {

    @Test
    fun `sse preflight with cache and reconnect headers is allowed`() = testApplication {
        application { module(testDependencies()) }

        val response = client.options("/events/notifications") {
            header(HttpHeaders.Origin, "http://localhost:5173")
            header(HttpHeaders.AccessControlRequestMethod, "GET")
            header(
                HttpHeaders.AccessControlRequestHeaders,
                "cache-control, last-event-id, x-requested-with",
            )
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertNotNull(response.headers[HttpHeaders.AccessControlAllowOrigin])
        val allowHeaders = response.headers[HttpHeaders.AccessControlAllowHeaders].orEmpty().lowercase()
        assertTrue(allowHeaders.contains("last-event-id"), allowHeaders)
        assertTrue(allowHeaders.contains("x-requested-with"), allowHeaders)
        assertTrue(allowHeaders.contains("cache-control"), allowHeaders)
    }

    @Test
    fun `content preflight with sdui headers is allowed`() = testApplication {
        application { module(testDependencies()) }

        val response = client.options("/content/pos") {
            header(HttpHeaders.Origin, "http://localhost:5173")
            header(HttpHeaders.AccessControlRequestMethod, "POST")
            header(
                HttpHeaders.AccessControlRequestHeaders,
                "authorization, content-type, x-request-id, x-sdui-client-version, x-sdui-viewport",
            )
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertNotNull(response.headers[HttpHeaders.AccessControlAllowOrigin])
    }
}
