package sdui_frontend

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import sdui_frontend.network.requestAndCatch
import kotlin.test.Test
import kotlin.test.assertEquals

class NetworkClientTest {

    @Test
    fun `requestAndCatch returns the block result on success`() = runBlocking {
        val client = mockBackendClient(MockEngine { respond("ok") })

        val result = client.requestAndCatch(
            block = { get("/anything").status.value.toString() },
            errorHandler = { "error" },
        )

        assertEquals("200", result)
    }

    @Test
    fun `requestAndCatch delegates response exceptions to the error handler`() = runBlocking {
        val client = mockBackendClient(
            MockEngine {
                respond(
                    content = "nope",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, "text/plain"),
                )
            },
        )

        val result = client.requestAndCatch(
            block = {
                get("/anything")
                "unreachable"
            },
            errorHandler = { "handled ${response.status.value}" },
        )

        assertEquals("handled 401", result)
    }
}
