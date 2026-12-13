package nyx.sdui.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import nyx.sdui.FakeCredentialsStore
import nyx.sdui.model.UserLogin
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HttpSduiRepositoryTest {

    private val credentials = FakeCredentialsStore()
    private val settings = InMemoryServerSettingsStore()

    private fun repository(engine: MockEngine) = HttpSduiRepository(createHttpClient(engine), credentials, settings)

    private fun jsonEngine(status: HttpStatusCode = HttpStatusCode.OK, body: String) = MockEngine {
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    @Test
    fun `login success returns the token response`() = runTest {
        val engine = jsonEngine(body = """{"token":"t","validUntil":5,"routes":["a","b"]}""")

        val result = repository(engine).logIn(UserLogin("abc", "123"))

        val success = assertIs<AuthResult.Success>(result)
        assertEquals("t", success.response.token)
        assertEquals(listOf("a", "b"), success.response.routes)
    }

    @Test
    fun `login with backend error returns the error`() = runTest {
        val engine = jsonEngine(
            HttpStatusCode.Unauthorized,
            """{"errorCode":401001,"message":"Incorrect Password."}""",
        )

        val result = repository(engine).logIn(UserLogin("abc", "wrong"))

        val rejected = assertIs<AuthResult.Rejected>(result)
        assertEquals(401001, rejected.error.errorCode)
    }

    @Test
    fun `login network failure is captured`() = runTest {
        val engine = MockEngine { throw IOException("no network") }

        val result = repository(engine).logIn(UserLogin("abc", "123"))

        val failure = assertIs<AuthResult.Failure>(result)
        assertEquals("no network", failure.cause.message)
    }

    @Test
    fun `sign up persists the credentials before the request`() = runTest {
        val engine = jsonEngine(body = """{"token":"t","validUntil":5,"routes":[]}""")

        repository(engine).signUp(UserLogin("abc", "123"))

        assertEquals(UserLogin("abc", "123"), credentials.user)
    }

    @Test
    fun `content request sends page data as json and decodes the component`() = runTest {
        var sentBody: String? = null
        val engine = MockEngine { request ->
            sentBody = (request.body as io.ktor.http.content.TextContent).text
            respond(
                """{"id":"page","type":"TEXT","data":"hello"}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val component = repository(engine).getContent("a", mapOf("field" to "value", "count" to 3, "unsupported" to Any()))

        assertEquals("page", component.id)
        val body = Json.parseToJsonElement(sentBody!!).jsonObject
        assertEquals("value", body.getValue("field").jsonPrimitive.content)
        assertEquals(3, body.getValue("count").jsonPrimitive.content.toInt())
        assertEquals(setOf("field", "count"), body.keys)
    }

    @Test
    fun `requests use the configured server url`() = runTest {
        var requestedUrl: String? = null
        val engine = MockEngine { request ->
            requestedUrl = request.url.toString()
            respond(
                """{"id":"p","type":"TEXT","data":"hi"}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val configured = InMemoryServerSettingsStore(ServerSettings(serverUrl = "https://my-server.example"))

        HttpSduiRepository(createHttpClient(engine), credentials, configured).getContent("a", emptyMap())

        assertEquals("https://my-server.example/content/a", requestedUrl)
    }

    @Test
    fun `content requests carry the token and the selected language`() = runTest {
        val credentials = FakeCredentialsStore().apply { token = "jwt-token" }
        val settings = InMemoryServerSettingsStore(ServerSettings(serverUrl = "https://s.example", language = "de"))
        var authorization: String? = null
        var acceptLanguage: String? = null
        val engine = MockEngine { request ->
            authorization = request.headers[HttpHeaders.Authorization]
            acceptLanguage = request.headers[HttpHeaders.AcceptLanguage]
            respond(
                """{"id":"p","type":"TEXT","data":"hi"}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        HttpSduiRepository(createHttpClient(engine), credentials, settings).getContent("a", emptyMap())

        assertEquals("Bearer jwt-token", authorization)
        assertEquals("de", acceptLanguage)
    }

    @Test
    fun `incompatible server version raises a version mismatch with both versions`() = runTest {
        val engine = jsonEngine(
            HttpStatusCode.UpgradeRequired,
            """{"serverVersion":"2026.12.1","serverApi":3,"clientApi":2,"message":"App API version 2 is not compatible with server API version 3. This will cause failures."}""",
        )

        val error = assertFailsWith<nyx.sdui.VersionMismatchException> {
            repository(engine).getContent("a", emptyMap())
        }

        assertEquals(3, error.serverApi)
        assertEquals(2, error.clientApi)
        assertTrue(error.message!!.contains("will cause failures"))
    }

    @Test
    fun `click posts to the click route`() = runTest {
        var requestedUrl: String? = null
        var method: HttpMethod? = null
        val engine = MockEngine { request ->
            requestedUrl = request.url.toString()
            method = request.method
            respond(
                """{"id":"next","type":"TEXT","data":"after click"}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val component = repository(engine).performClick("122", mapOf("abTuT" to "typed"))

        assertEquals("next", component.id)
        assertEquals(HttpMethod.Post, method)
        assertEquals(true, requestedUrl!!.endsWith("/click122"))
    }
}
