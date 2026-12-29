package sdui_frontend.pages

import io.ktor.client.request.header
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
import sdui_frontend.backend.BackendApi
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.language
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertNotEquals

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
    fun `page renderer caches identical requests and invalidates on backend changes`() = testApplication {
        val backend = MockBackendApi()
        var nowSeconds = 1_000L
        val renderer = PageRenderer(backend, maxEntries = 8, clockSeconds = { nowSeconds })
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/pos") {
                    call.respondPageCached(renderer) {
                        Text("stock " + backend.inventoryItem("sofa-lennart")!!.onHand)
                    }
                }
            }
        }

        val first = client.post("/content/pos") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        val second = client.post("/content/pos") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertEquals(first, second)
        assertEquals(1, renderer.renderCountForTests())
        assertTrue(renderer.cacheSizeForTests() <= 8)

        // A new time bucket renders once more.
        nowSeconds++
        assertEquals(first, client.post("/content/pos") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText())
        assertEquals(2, renderer.renderCountForTests())

        // A backend mutation bumps the revision and is visible immediately.
        backend.adjustStock("sofa-lennart", -1, "test")
        val changed = client.post("/content/pos") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertNotEquals(first, changed)
        assertEquals(3, renderer.renderCountForTests())
        assertTrue(changed.contains("stock 5"), changed)
    }

    @Test
    fun `page renderer isolates language viewport identity and input`() = testApplication {
        val renderer = PageRenderer(MockBackendApi(), clockSeconds = { 1_000L })
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/probe") {
                    call.respondPageCached(renderer) {
                        val input = call.pageData().toString()
                        Text(
                            call.language().code + "|" +
                                call.request.headers["X-SDUI-Viewport"] + "|" +
                                call.request.headers["Authorization"] + "|" + input,
                        )
                    }
                }
            }
        }

        suspend fun probe(language: String = "en", viewport: String? = null, auth: String? = null, body: String = "{}"): String =
            client.post("/content/probe") {
                contentType(ContentType.Application.Json)
                header("Accept-Language", language)
                if (viewport != null) header("X-SDUI-Viewport", viewport)
                if (auth != null) header("Authorization", auth)
                setBody(body)
            }.bodyAsText()

        val base = probe()
        assertEquals(base, probe())
        assertEquals(1, renderer.renderCountForTests())
        // A non-empty body is part of the cache key and repeated identical bodies hit.
        val withInput = probe(body = """{"a":1}""")
        assertEquals(withInput, probe(body = """{"a":1}"""))
        assertEquals(2, renderer.renderCountForTests())
        assertEquals(base, probe())
        assertEquals(2, renderer.renderCountForTests())
        assertNotEquals(base, probe(language = "de"))
        assertEquals(3, renderer.renderCountForTests())
        assertNotEquals(base, probe(viewport = "expanded"))
        assertEquals(4, renderer.renderCountForTests())
        assertNotEquals(base, probe(auth = "Bearer one"))
        assertEquals(5, renderer.renderCountForTests())
        assertNotEquals(base, probe(auth = "Bearer two"))
        assertEquals(6, renderer.renderCountForTests())
        assertNotEquals(base, probe(body = """{"a":2}"""))
        assertEquals(7, renderer.renderCountForTests())
        // Cached variants are reused on repeated requests.
        probe(language = "de")
        probe(language = "en")
        assertEquals(7, renderer.renderCountForTests())
    }

    @Test
    fun `page renderer never caches a request that mutates the backend`() = testApplication {
        val backend = MockBackendApi()
        val renderer = PageRenderer(backend, clockSeconds = { 1_000L })
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/mutate") {
                    call.respondPageCached(renderer) {
                        backend.adjustStock("sofa-lennart", 1, "test")
                        Text("stock " + backend.inventoryItem("sofa-lennart")!!.onHand)
                    }
                }
            }
        }

        val first = client.post("/content/mutate") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        val second = client.post("/content/mutate") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertNotEquals(first, second)
        assertEquals(2, renderer.renderCountForTests())
        assertEquals(0, renderer.cacheSizeForTests())
        assertTrue(second.contains("stock 8"), second)
    }

    @Test
    fun `page renderer bypasses caching for backends without revisions`() = testApplication {
        val fake = object : BackendApi by MockBackendApi() {
            override val stateRevision: Long get() = -1L
        }
        val renderer = PageRenderer(fake, clockSeconds = { 1_000L })
        var builds = 0
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/nocache") {
                    call.respondPageCached(renderer) {
                        builds++
                        Text("page")
                    }
                }
            }
        }

        repeat(2) {
            client.post("/content/nocache") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        }
        assertEquals(2, builds)
        assertEquals(0, renderer.cacheSizeForTests())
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
    fun `page data treats an empty json object body as empty`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/page-data") { call.respondText(JsonObject(call.pageData()).toString()) }
            }
        }

        val response = client.post("/page-data") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals("{}", response.bodyAsText())
    }

    @Test
    fun `page data ignores a body with a non-json content type`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/page-data") { call.respondText(JsonObject(call.pageData()).toString()) }
            }
        }

        val response = client.post("/page-data") {
            contentType(ContentType.Text.Plain)
            setBody("""{"sku":"A-1"}""")
        }
        assertEquals("{}", response.bodyAsText())
    }

    @Test
    fun `page data ignores a non-object json body`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/page-data") { call.respondText(JsonObject(call.pageData()).toString()) }
            }
        }

        val response = client.post("/page-data") {
            contentType(ContentType.Application.Json)
            setBody("[1,2,3]")
        }
        assertEquals("{}", response.bodyAsText())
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
