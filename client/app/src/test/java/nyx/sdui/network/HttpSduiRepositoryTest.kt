package nyx.sdui.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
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

        val component = repository(engine).getContent(
            "a",
            mapOf("field" to JsonPrimitive("value"), "count" to JsonPrimitive(3)),
        )

        assertEquals("page", component.id)
        assertTrue(sentBody!!.isNotBlank())
        assertTrue('\n' !in sentBody!!, sentBody)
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
            """{"serverVersion":"2026.12.2","serverApi":3,"clientApi":2,"message":"This app version (2) doesn't match the server version (3, server 2026.12.2). Please update the app so everything works as expected."}""",
        )

        val error = assertFailsWith<nyx.sdui.VersionMismatchException> {
            repository(engine).getContent("a", emptyMap())
        }

        assertEquals(3, error.serverApi)
        assertEquals(2, error.clientApi)
        assertTrue(error.message!!.contains("Please update the app"))
    }

    @Test
    fun `theme is fetched from the theme route`() = runTest {
        var requestedUrl: String? = null
        val themeJson = """{"name":"Brand","light":{"primary":"#112233","onPrimary":"#FFFFFF","secondary":"#625B71","tertiary":"#7D5260","background":"#FFFBFE","onBackground":"#1C1B1F","surface":"#FFFBFE","onSurface":"#1C1B1F","error":"#B3261E","onError":"#FFFFFF"},"dark":{"primary":"#D0BCFF","onPrimary":"#381E72","secondary":"#CCC2DC","tertiary":"#EFB8C8","background":"#1C1B1F","onBackground":"#E6E1E5","surface":"#1C1B1F","onSurface":"#E6E1E5","error":"#F2B8B5","onError":"#601410"}}"""
        val engine = MockEngine { request ->
            requestedUrl = request.url.toString()
            respond(themeJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }

        val theme = repository(engine).getTheme()

        assertEquals("Brand", theme?.name)
        assertEquals("#112233", theme?.light?.primary)
        assertEquals("#D0BCFF", theme?.dark?.primary)
        assertTrue(requestedUrl!!.endsWith("/theme"))
    }

    @Test
    fun `missing theme yields null instead of failing`() = runTest {
        val engine = jsonEngine(HttpStatusCode.NotFound, "nope")

        assertEquals(null, repository(engine).getTheme())
    }

    @Test
    fun `server error exposes the request id from the response header`() = runTest {
        val engine = MockEngine {
            respond(
                """{"errorCode":500,"message":"Sorry, something went wrong on our side. Please try again in a moment.","requestId":"req-42"}""",
                HttpStatusCode.InternalServerError,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.XRequestId to listOf("req-42")),
            )
        }

        val error = assertFailsWith<nyx.sdui.network.SduiRequestException> {
            repository(engine).getContent("a", emptyMap())
        }

        assertEquals("req-42", error.requestId)
        assertEquals(500, error.statusCode)
        assertEquals("Sorry, something went wrong on our side. Please try again in a moment.", error.message)
    }

    @Test
    fun `non-json server error still carries the request id`() = runTest {
        val engine = MockEngine {
            respond(
                "boom",
                HttpStatusCode.BadGateway,
                headersOf(HttpHeaders.ContentType to listOf("text/plain"), HttpHeaders.XRequestId to listOf("req-plain")),
            )
        }

        val error = assertFailsWith<nyx.sdui.network.SduiRequestException> {
            repository(engine).getContent("a", emptyMap())
        }

        assertEquals("req-plain", error.requestId)
        assertEquals("The server had a problem just now. Please try again in a moment.", error.message)
        assertEquals(502, error.statusCode)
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

        val component = repository(engine).performClick("122", mapOf("abTuT" to JsonPrimitive("typed")))

        assertEquals("next", component.id)
        assertEquals(HttpMethod.Post, method)
        assertEquals(true, requestedUrl!!.endsWith("/click122"))
    }

    @Test
    fun `page that violates the JSON Schema is rejected with a calm error`() = runTest {
        val engine = MockEngine {
            respond(
                """{"id":"p","type":"TEXT"}""",
                HttpStatusCode.OK,
                headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    HttpHeaders.XRequestId to listOf("req-schema"),
                ),
            )
        }

        val error = assertFailsWith<SduiRequestException> {
            repository(engine).getContent("a", emptyMap())
        }

        assertTrue(error.message!!.contains("cannot display"), error.message)
        assertEquals("req-schema", error.requestId)
    }

    @Test
    fun `malformed page JSON is rejected with a calm error instead of crashing`() = runTest {
        val engine = jsonEngine(body = """{"id":"p","type":"TEXT","data":""")

        val error = assertFailsWith<SduiRequestException> {
            repository(engine).getContent("a", emptyMap())
        }

        assertTrue(error.message!!.contains("cannot display"), error.message)
    }

    @Test
    fun `click response also has to match the page schema`() = runTest {
        val engine = jsonEngine(body = """{"id":"next","type":"NOPE"}""")

        val error = assertFailsWith<SduiRequestException> {
            repository(engine).performClick("1", emptyMap())
        }

        assertTrue(error.message!!.contains("cannot display"), error.message)
    }

    @Test
    fun `theme that violates the JSON Schema is ignored like a missing theme`() = runTest {
        val invalidTheme = """{"name":"Broken","light":{},"dark":{}}"""
        val engine = jsonEngine(body = invalidTheme)

        assertEquals(null, repository(engine).getTheme())
    }
}
