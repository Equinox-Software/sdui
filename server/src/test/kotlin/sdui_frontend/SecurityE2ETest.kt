package sdui_frontend

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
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
import sdui_frontend.model.BackendError
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SecurityE2ETest {

    private val deps = testDependencies()

    @Test
    fun `auth2 login returns token that grants access to hello`() = testApplication {
        application { module(deps) }

        val login = client.post("/auth2/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"123"}""")
        }
        assertEquals(HttpStatusCode.OK, login.status)
        val token = Json.parseToJsonElement(login.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content

        val hello = client.get("/hello") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, hello.status)
        assertTrue(hello.bodyAsText().startsWith("Hello, abc!"))
    }

    @Test
    fun `auth2 login with wrong password is unauthorized`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth2/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"wrong"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(401, Json.decodeFromString<BackendError>(response.bodyAsText()).errorCode)
    }

    @Test
    fun `auth2 login with unknown user is bad request`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth2/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"ghost","password":"123"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun `hello without token is unauthorized`() = testApplication {
        application { module(deps) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/hello").status)
    }

    @Test
    fun `hello with forged token is unauthorized`() = testApplication {
        application { module(deps) }
        val otherKeyPair = KeyPairGenerator.getInstance("RSA")
            .apply { initialize(2048) }
            .generateKeyPair()
        val forged = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(null, otherKeyPair.private as RSAPrivateKey))

        val response = client.get("/hello") { header(HttpHeaders.Authorization, "Bearer $forged") }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `token without expiry is rejected`() = testApplication {
        application { module(deps) }
        // Correctly signed, but without exp it would be valid forever.
        val forever = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .sign(Algorithm.RSA256(null, TestKeys.privateKey))

        val response = client.get("/hello") { header(HttpHeaders.Authorization, "Bearer $forever") }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `live event streams require a token`() = testApplication {
        application { module(deps) }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/events/notifications").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/events/warehouse").status)
    }

    @Test
    fun `the login endpoint is rate limited`() = testApplication {
        // Local auth (no backend proxy) so a wrong password is an honest 401.
        application { module(testDependencies(backendHost = null)) }

        val statuses = (1..21).map {
            client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"username":"abc","password":"wrong"}""")
            }.status
        }

        assertEquals(HttpStatusCode.Unauthorized, statuses.first())
        assertEquals(HttpStatusCode.TooManyRequests, statuses.last())
    }

    @Test
    fun `oversized request bodies are rejected before they are read`() = testApplication {
        application { module(deps) }

        val response = client.post("/content/e") {
            contentType(ContentType.Application.Json)
            setBody("{\"x\":\"" + "a".repeat(3 * 1024 * 1024) + "\"}")
        }

        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }

    @Test
    fun `jwks endpoint serves the certificate`() = testApplication {
        application { module(deps) }
        val response = client.get("/.well-known/jwks.json")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("keys"))
    }
}
