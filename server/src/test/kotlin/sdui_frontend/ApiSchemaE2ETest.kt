package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import sdui_frontend.plugins.SduiVersion
import sdui_frontend.schema.SduiSchemaDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The wire contract over real HTTP: GET /schema serves the bundled JSON Schema
 * documents, and every JSON payload of the server's API endpoints matches the
 * corresponding schema in `schema/`.
 */
class ApiSchemaE2ETest {

    private fun assertMatches(document: SduiSchemaDocument, json: String, what: String) {
        val errors = document.validate(json)
        assertTrue(errors.isEmpty(), "$what does not match schema/${document.file}: $errors\n$json")
    }

    @Test
    fun `serves every schema document at schema name`() = testApplication {
        application { module(testDependencies()) }

        SduiSchemaDocument.entries.forEach { document ->
            val response = client.get("/schema/${document.file}")
            assertEquals(HttpStatusCode.OK, response.status, document.file)
            assertEquals("application/schema+json", response.contentType()?.withoutParameters().toString())
            assertEquals(document.text, response.bodyAsText(), document.file)
        }

        val missing = client.get("/schema/nope.schema.json")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertMatches(SduiSchemaDocument.ERROR, missing.bodyAsText(), "unknown schema error")
    }

    @Test
    fun `version health and theme responses match their schemas`() = testApplication {
        application { module(testDependencies()) }

        assertMatches(SduiSchemaDocument.VERSION, client.get("/version").bodyAsText(), "GET /version")
        assertMatches(SduiSchemaDocument.HEALTH, client.get("/health").bodyAsText(), "GET /health")
        assertMatches(SduiSchemaDocument.THEME, client.get("/theme").bodyAsText(), "GET /theme")
    }

    @Test
    fun `login responses and errors match their schemas`() = testApplication {
        application { module(testDependencies(backendHost = null)) }

        val ok = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"123"}""")
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        assertMatches(SduiSchemaDocument.ROUTE_TOKEN, ok.bodyAsText(), "POST /auth/login success")

        val wrong = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"wrong"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, wrong.status)
        assertMatches(SduiSchemaDocument.ERROR, wrong.bodyAsText(), "POST /auth/login wrong password")

        val unknown = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"nobody","password":"x"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, unknown.status)
        assertMatches(SduiSchemaDocument.ERROR, unknown.bodyAsText(), "POST /auth/login unknown user")
    }

    @Test
    fun `version rejection matches its schema`() = testApplication {
        application { module(testDependencies()) }

        val response = client.get("/content/index") {
            header(SduiVersion.CLIENT_VERSION_HEADER, "2")
        }
        assertEquals(HttpStatusCode.UpgradeRequired, response.status)
        assertMatches(SduiSchemaDocument.VERSION_MISMATCH, response.bodyAsText(), "426 version mismatch")

        val headerId = response.headers[HttpHeaders.XRequestId]
        assertTrue(headerId != null && response.bodyAsText().contains(headerId), "the body carries the request id")
    }

    @Test
    fun `content pages match the page schema`() = testApplication {
        application { module(testDependencies()) }

        val response = client.get("/content/gallery")
        assertEquals(HttpStatusCode.OK, response.status)
        assertMatches(SduiSchemaDocument.PAGE, response.bodyAsText(), "GET /content/gallery")
    }
}
