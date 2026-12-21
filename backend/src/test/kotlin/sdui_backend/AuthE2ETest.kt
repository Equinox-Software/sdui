package sdui_backend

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
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_backend.model.BackendError
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AuthE2ETest {

    private val deps = testDependencies()

    private suspend fun ApplicationTestBuilder.loginToken(body: String): String {
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content
    }

    @Test
    fun `valid login grants access to protected hello`() = testApplication {
        application { module(deps) }
        val token = loginToken("""{"username":"abc","password":"123"}""")

        val hello = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }

        assertEquals(HttpStatusCode.OK, hello.status)
        assertTrue(hello.bodyAsText().startsWith("Hello, abc!"))
    }

    @Test
    fun `unknown json fields in login payload are ignored`() = testApplication {
        application { module(deps) }
        loginToken("""{"username":"abc","password":"123","rememberMe":true}""")
    }

    @Test
    fun `hello without token is unauthorized`() = testApplication {
        application { module(deps) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/hello").status)
    }

    @Test
    fun `hello with garbage token is unauthorized`() = testApplication {
        application { module(deps) }
        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer not-a-jwt")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `hello with token signed by another key is unauthorized`() = testApplication {
        application { module(deps) }
        val otherKeyPair = java.security.KeyPairGenerator.getInstance("RSA")
            .apply { initialize(2048) }
            .generateKeyPair()
        val forged = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(null, otherKeyPair.private as java.security.interfaces.RSAPrivateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $forged")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `hello with expired token is unauthorized`() = testApplication {
        application { module(deps) }
        val expired = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .withExpiresAt(Date(System.currentTimeMillis() - 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $expired")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `wrong password returns unauthorized with backend error`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"wrong"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        val error = Json.decodeFromString<BackendError>(response.bodyAsText())
        assertEquals(401, error.errorCode)
        assertEquals("Incorrect Password.", error.message)
    }

    @Test
    fun `unknown user returns bad request with backend error`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"ghost","password":"123"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        val error = Json.decodeFromString<BackendError>(response.bodyAsText())
        assertEquals(400, error.errorCode)
        assertTrue(error.message.contains("ghost"))
    }

    @Test
    fun `jwks endpoint serves the certificate`() = testApplication {
        application { module(deps) }
        val response = client.get("/.well-known/jwks.json")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("keys"))
    }

    @Test
    fun `token without an expiry is rejected`() = testApplication {
        application { module(deps) }
        // No withExpiresAt: the validator refuses it, otherwise it would be valid forever.
        val eternal = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $eternal")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `token without a username claim is rejected`() = testApplication {
        application { module(deps) }
        val anonymous = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $anonymous")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `token with a blank username claim is rejected`() = testApplication {
        application { module(deps) }
        val blank = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "  ")
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $blank")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `token for another audience is rejected`() = testApplication {
        application { module(deps) }
        val elsewhere = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience("https://other-service.local/hello")
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $elsewhere")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `token from another issuer is rejected`() = testApplication {
        application { module(deps) }
        val elsewhere = JWT.create()
            .withIssuer("https://another-issuer.local")
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "abc")
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val response = client.get("/hello") {
            header(HttpHeaders.Authorization, "Bearer $elsewhere")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `login is rate limited after the configured budget`() = testApplication {
        application { module(deps) }
        val statuses = (1..21).map {
            client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"username":"abc","password":"123"}""")
            }.status
        }
        // 20 requests per minute by default; the 21st is refused.
        assertEquals(20, statuses.count { it == HttpStatusCode.OK })
        assertEquals(HttpStatusCode.TooManyRequests, statuses.last())
    }

    @Test
    fun `login response carries roles and expiry`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"123"}""")
        }
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals(listOf("abc"), body.getValue("roles").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(body.getValue("validUntil").jsonPrimitive.content.toLong() > System.currentTimeMillis())
    }
}
