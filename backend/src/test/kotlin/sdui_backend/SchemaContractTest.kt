package sdui_backend

import com.networknt.schema.InputFormat
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import sdui_backend.model.BackendError
import sdui_backend.model.RouteTokenResponse
import sdui_backend.model.TokenResponse
import sdui_backend.model.UserLogin
import sdui_backend.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The backend side of the JSON Schema contract: every JSON model and HTTP
 * payload it serves matches the shared documents in the repository's schema/
 * directory (copied into test resources by Gradle).
 */
class SchemaContractTest {

    private val json = Json { encodeDefaults = true }

    private fun schema(file: String): JsonSchema {
        val text = javaClass.classLoader.getResourceAsStream("schema/$file")
            ?.bufferedReader()?.use { it.readText() }
            ?: error("schema/$file missing from test resources")
        return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(text)
    }

    private fun assertMatches(file: String, jsonText: String, what: String) {
        val errors = schema(file).validate(jsonText, InputFormat.JSON)
        assertTrue(errors.isEmpty(), "$what does not match schema/$file: ${errors.map { it.message }}\n$jsonText")
    }

    @Test
    fun `login request and token response match the shared schemas`() = testApplication {
        application { module(testDependencies()) }

        val login = json.encodeToString(UserLogin.serializer(), UserLogin("abc", "123"))
        assertMatches("sdui-login.schema.json", login, "UserLogin")

        val ok = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(login)
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        assertMatches("sdui-token.schema.json", ok.bodyAsText(), "POST /auth/login success")
    }

    @Test
    fun `login errors match the shared error schema`() = testApplication {
        application { module(testDependencies()) }

        val wrong = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"wrong"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, wrong.status)
        assertMatches("sdui-error.schema.json", wrong.bodyAsText(), "POST /auth/login wrong password")

        val unknown = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"nobody","password":"x"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, unknown.status)
        assertMatches("sdui-error.schema.json", unknown.bodyAsText(), "POST /auth/login unknown user")
    }

    @Test
    fun `profile responses match the shared profile schema`() = testApplication {
        application { module(testDependencies(profiles = InMemoryProfileRepository())) }

        val created = client.get("/profile/user-schema/createGET")
        assertEquals(HttpStatusCode.OK, created.status)
        assertMatches("sdui-user-profile.schema.json", created.bodyAsText(), "GET /profile/{id}/createGET")

        val fetched = client.get("/profile/user-schema")
        assertEquals(HttpStatusCode.OK, fetched.status)
        assertMatches("sdui-user-profile.schema.json", fetched.bodyAsText(), "GET /profile/{id}")
    }

    @Test
    fun `serialized backend models match their schemas`() {
        assertMatches(
            "sdui-token.schema.json",
            json.encodeToString(TokenResponse.serializer(), TokenResponse("jwt", listOf("admin"), 123L)),
            "TokenResponse",
        )
        assertMatches(
            "sdui-error.schema.json",
            json.encodeToString(BackendError.serializer(), BackendError(401, "nope")),
            "BackendError",
        )
        assertMatches(
            "sdui-user-profile.schema.json",
            json.encodeToString(UserProfile.serializer(), UserProfile("user-1")),
            "UserProfile",
        )
        assertMatches(
            "sdui-route-token.schema.json",
            json.encodeToString(RouteTokenResponse.serializer(), RouteTokenResponse("jwt", 123L, listOf("pos"))),
            "RouteTokenResponse",
        )
    }

    @Test
    fun `schemas reject malformed payloads`() {
        assertTrue(schema("sdui-login.schema.json").validate("""{"username":"a"}""", InputFormat.JSON).isNotEmpty())
        assertTrue(schema("sdui-token.schema.json").validate("""{"token":"t"}""", InputFormat.JSON).isNotEmpty())
        assertTrue(schema("sdui-error.schema.json").validate("""{"message":"x"}""", InputFormat.JSON).isNotEmpty())
        assertTrue(schema("sdui-user-profile.schema.json").validate("""{"id":""}""", InputFormat.JSON).isNotEmpty())
    }
}
