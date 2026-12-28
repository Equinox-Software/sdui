package sdui_frontend.pages

import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import sdui_frontend.i18n.Language
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNotEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class PageCacheTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `cached page holds the json of the component`() {
        val component = AppComponent(id = "root", type = ComponentType.TEXT)
            .apply { data = JsonPrimitive("hello ünïcode") }
        val page = CachedPage(component)

        val decoded = json.decodeFromString<AppComponent>(page.bytes.decodeToString())
        assertEquals(component.id, decoded.id)
        assertEquals(component.type, decoded.type)
        assertEquals(component.data, decoded.data)
    }

    @Test
    fun `cached page rejects a component that violates the page schema`() {
        val invalid = AppComponent(id = "root", type = ComponentType.TEXT)
        val error = assertFailsWith<IllegalStateException> { CachedPage(invalid) }
        assertTrue(error.message.orEmpty().contains("sdui-page.schema.json"))
        assertTrue(error.message.orEmpty().contains("data"))
    }

    @Test
    fun `localized pages build once per language`() {
        val page = LocalizedPage { messages ->
            AppComponent(id = "root", type = ComponentType.TEXT)
                .apply { data = JsonPrimitive(messages["index.subtitle"]) }
        }

        assertSame(page.forLanguage(Language.EN), page.forLanguage(Language.EN))
        assertSame(page.forLanguage(Language.DE), page.forLanguage(Language.DE))
        assertNotEquals(
            page.forLanguage(Language.EN).bytes.decodeToString(),
            page.forLanguage(Language.DE).bytes.decodeToString(),
        )
    }

    @Test
    fun `page data is empty without a body`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/page-data") { call.respondText(JsonObject(call.pageData()).toString()) }
            }
        }

        assertEquals("{}", client.post("/page-data").bodyAsText())
    }

    @Test
    fun `page data parses a json body`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/page-data") { call.respondText(JsonObject(call.pageData()).toString()) }
            }
        }

        val response = client.post("/page-data") {
            contentType(ContentType.Application.Json)
            setBody("""{"sku":"A-1","qty":2}""")
        }

        assertEquals("""{"sku":"A-1","qty":2}""", response.bodyAsText())
    }

    @Test
    fun `page data ignores a malformed body`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/page-data") { call.respondText(JsonObject(call.pageData()).toString()) }
            }
        }

        val response = client.post("/page-data") {
            contentType(ContentType.Application.Json)
            setBody("""{"sku":""")
        }

        assertEquals("{}", response.bodyAsText())
    }
}
