package sdui_backend

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import sdui_backend.model.BackendError
import sdui_backend.model.RouteTokenResponse
import sdui_backend.model.TokenResponse
import sdui_backend.model.UserLogin
import sdui_backend.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SerializationTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `backend error round trips`() {
        val error = BackendError(404, "nothing here")
        assertEquals(error, json.decodeFromString<BackendError>(json.encodeToString(error)))
    }

    @Test
    fun `backend error factory keeps the numeric status code`() {
        val error = BackendError(HttpStatusCode.NotFound, "nothing here")
        assertEquals(404, error.errorCode)
        assertEquals("nothing here", error.message)
    }

    @Test
    fun `route token response round trips`() {
        val response = RouteTokenResponse("token", 50000, listOf("a", "b"))
        assertEquals(response, json.decodeFromString<RouteTokenResponse>(json.encodeToString(response)))
    }

    @Test
    fun `user login ignores unknown keys`() {
        val login = json.decodeFromString<UserLogin>(
            """{"username":"abc","password":"123","rememberMe":true}""",
        )
        assertEquals(UserLogin("abc", "123"), login)
    }

    @Test
    fun `user profile serializes with id field`() {
        assertEquals("""{"id":"42"}""", json.encodeToString(UserProfile("42")))
    }

    @Test
    fun `default json does not ignore unknown keys`() {
        val strict = Json
        val error = runCatching { strict.decodeFromString<UserLogin>("""{"username":"a","password":"b","x":1}""") }
        assertNotEquals(null, error.exceptionOrNull())
    }

    @Test
    fun `token response fills defaults for older backends`() {
        val response = json.decodeFromString<TokenResponse>("""{"token":"t"}""")
        assertEquals(TokenResponse("t", emptyList(), 0), response)
    }

    @Test
    fun `token response keeps roles and expiry`() {
        val response = json.decodeFromString<TokenResponse>(
            """{"token":"t","roles":["admin"],"validUntil":123}""",
        )
        assertEquals(TokenResponse("t", listOf("admin"), 123), response)
    }
}
