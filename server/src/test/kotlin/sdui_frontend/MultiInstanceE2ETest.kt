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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.config.Instance
import sdui_frontend.model.HealthResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The server is meant to run as several replicas behind a load balancer:
 * a health probe per instance and tokens that every instance accepts.
 */
class MultiInstanceE2ETest {

    private val deps = testDependencies()

    @Test
    fun `health answers without auth and names the instance`() = testApplication {
        application { module(deps) }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(Instance.id, response.headers["X-SDUI-Instance"])
        val health = Json.decodeFromString<HealthResponse>(response.bodyAsText())
        assertEquals("ok", health.status)
        assertEquals(Instance.id, health.instance)
        assertTrue(health.server.isNotBlank())
    }

    @Test
    fun `a token from one instance is accepted by another`() {
        var token = ""

        testApplication {
            application { module(testDependencies(backendHost = null)) }
            val login = client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"username":"admin","password":"admin"}""")
            }
            assertEquals(HttpStatusCode.OK, login.status)
            token = Json.parseToJsonElement(login.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content
        }

        // A second, independent instance with the same shared configuration.
        testApplication {
            application { module(testDependencies(backendHost = null)) }
            val index = client.post("/content/index") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
            assertEquals(HttpStatusCode.OK, index.status)
        }
    }
}
