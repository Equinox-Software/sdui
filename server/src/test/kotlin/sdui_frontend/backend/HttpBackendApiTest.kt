package sdui_frontend.backend

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import sdui_frontend.network.createBackendClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HttpBackendApiTest {

    private fun api(engine: MockEngine) = HttpBackendApi(createBackendClient(engine), "https://backend.test/")

    private fun json(body: String, status: HttpStatusCode = HttpStatusCode.OK) = MockEngine {
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    @Test
    fun `products are fetched from the backend route`() = runTest {
        val engine = MockEngine { request ->
            assertEquals("/api/pos/products", request.url.encodedPath)
            respond(
                """[{"id":"p1","name":"Espresso","priceCents":249,"imageUrl":"https://img"}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val products = api(engine).products()

        assertEquals("p1", products.single().id)
        assertEquals("2.49 €", products.single().price)
    }

    @Test
    fun `checkout posts the payment method`() = runTest {
        var body: String? = null
        val engine = MockEngine { request ->
            body = (request.body as io.ktor.http.content.TextContent).text
            respond(
                """{"id":"O-1","lines":[],"totalCents":0,"payment":"on-delivery"}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val order = api(engine).checkout("on-delivery")

        assertEquals("O-1", order.id)
        assertTrue(body!!.contains("on-delivery"))
    }

    @Test
    fun `put away failure is captured in the result`() = runTest {
        val result = api(json("boom", HttpStatusCode.InternalServerError)).putAway("P-1", "A-01-1")

        assertTrue(result.isFailure)
    }

    @Test
    fun `locations are decoded`() = runTest {
        val engine = json("""[{"code":"A-01-1","capacity":2,"pallets":["P-1"]}]""")

        val location = api(engine).locations().single()

        assertEquals("A-01-1", location.code)
        assertEquals(1, location.free)
    }
}
