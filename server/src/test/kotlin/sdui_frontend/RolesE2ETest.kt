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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.component.AppComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RolesE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content) + children.orEmpty().flatMap { it.texts() }).filter { it.isNotBlank() }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.indexTexts(roles: List<String>): List<String> {
        val page = Json.decodeFromString<AppComponent>(
            client.get("/content/index") {
                header(HttpHeaders.Authorization, "Bearer ${testToken(roles = roles)}")
            }.bodyAsText(),
        )
        return page.texts()
    }

    @Test
    fun `admin sees every app`() = testApplication {
        application { module(deps) }
        val texts = indexTexts(listOf("admin"))

        assertTrue(texts.contains("Shop and shopping cart"))
        assertTrue(texts.contains("Warehouse inventory"))
        assertTrue(texts.contains("Image loading"))
        assertTrue(texts.contains("Signed in as abc"))
    }

    @Test
    fun `shop role only sees the shop`() = testApplication {
        application { module(deps) }
        val texts = indexTexts(listOf("shop"))

        assertTrue(texts.contains("Shop and shopping cart"))
        assertFalse(texts.contains("Warehouse inventory"))
        assertFalse(texts.contains("Image loading"))
    }

    @Test
    fun `warehouse role only sees the warehouse`() = testApplication {
        application { module(deps) }
        val texts = indexTexts(listOf("warehouse"))

        assertTrue(texts.contains("Warehouse inventory"))
        assertFalse(texts.contains("Shop and shopping cart"))
    }

    @Test
    fun `anonymous users get the default apps`() = testApplication {
        application { module(deps) }
        val page = Json.decodeFromString<AppComponent>(client.get("/content/index").bodyAsText())
        val texts = page.texts()

        assertTrue(texts.contains("Image loading"))
        assertFalse(texts.contains("Shop and shopping cart"))
        assertFalse(texts.any { it.startsWith("Signed in as") })
    }

    @Test
    fun `local login returns routes for the user role`() = testApplication {
        application { module(testDependencies(backendHost = null)) }

        val login = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"warehouse","password":"warehouse"}""")
        }
        assertEquals(HttpStatusCode.OK, login.status)
        val body = Json.parseToJsonElement(login.bodyAsText()).jsonObject
        val routes = body.getValue("routes").jsonArray.map { it.jsonPrimitive.content }
        assertTrue(routes.contains("warehouse"))
        assertFalse(routes.contains("shop"))
        assertEquals("index", routes.first())
    }

    @Test
    fun `local login rejects wrong credentials`() = testApplication {
        application { module(testDependencies(backendHost = null)) }

        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"username":"admin","password":"nope"}""")
            }.status,
        )
        assertEquals(
            HttpStatusCode.BadRequest,
            client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"username":"ghost","password":"ghost"}""")
            }.status,
        )
    }

    @Test
    fun `login token grants the role apps in the index`() = testApplication {
        application { module(testDependencies(backendHost = null)) }

        val login = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"shop","password":"shop"}""")
        }
        val token = Json.parseToJsonElement(login.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content

        val page = Json.decodeFromString<AppComponent>(
            client.get("/content/index") { header(HttpHeaders.Authorization, "Bearer $token") }.bodyAsText(),
        )
        val texts = page.texts()
        assertTrue(texts.contains("Shop and shopping cart"))
        assertFalse(texts.contains("Warehouse inventory"))
    }
}
