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
import sdui_frontend.security.authenticatedUserOrNull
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
        val renderer = PageRenderer(backend, maxEntries = 8)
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

        // Clock-independent pages stay cached across wall-clock second boundaries.
        Thread.sleep(1_050)
        assertEquals(first, client.post("/content/pos") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText())
        assertEquals(1, renderer.renderCountForTests())

        // A backend mutation bumps the revision and is visible immediately.
        backend.adjustStock("sofa-lennart", -1, "test")
        val changed = client.post("/content/pos") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertNotEquals(first, changed)
        assertEquals(2, renderer.renderCountForTests())
        assertTrue(changed.contains("stock 5"), changed)
    }

    @Test
    fun `page renderer isolates language viewport identity and input`() = testApplication {
        val renderer = PageRenderer(MockBackendApi())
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
        val renderer = PageRenderer(backend)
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
        val renderer = PageRenderer(fake)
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
    fun `page renderer keys content type and shares empty body spellings`() = testApplication {
        val renderer = PageRenderer(MockBackendApi())
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/ct") {
                    call.respondPageCached(renderer) {
                        val name = call.pageData()["name"]?.let { (it as? JsonPrimitive)?.content }
                        Text(name ?: "missing")
                    }
                }
            }
        }

        suspend fun request(contentType: ContentType, body: String): String =
            client.post("/content/ct") {
                contentType(contentType)
                setBody(body)
            }.bodyAsText()

        val json = request(ContentType.Application.Json, """{"name":"hello"}""")
        val plain = request(ContentType.Text.Plain, """{"name":"hello"}""")
        assertTrue(json.contains("hello"), json)
        assertTrue(plain.contains("missing"), plain)
        assertNotEquals(json, plain)
        assertEquals(2, renderer.renderCountForTests())

        // Same inputs hit; charset parameter still counts as JSON; no-body and "{}" share.
        assertEquals(json, request(ContentType.parse("application/json; charset=UTF-8"), """{"name":"hello"}"""))
        assertEquals(2, renderer.renderCountForTests())
        val emptyNoBody = client.post("/content/ct") { contentType(ContentType.Application.Json) }.bodyAsText()
        val emptyObject = request(ContentType.Application.Json, "{}")
        assertEquals(emptyNoBody, emptyObject)
        assertEquals(3, renderer.renderCountForTests())
        assertEquals(emptyNoBody, client.post("/content/ct") { contentType(ContentType.Application.Json) }.bodyAsText())
        assertEquals(3, renderer.renderCountForTests())
    }

    @Test
    fun `page renderer caches by variant and bypasses large bodies with app scope`() = testApplication {
        val backend = MockBackendApi()
        val renderer = PageRenderer(backend)
        var variant = "first"
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/index") {
                    call.respondPageCached(renderer, variant = variant) {
                        Text("variant $variant")
                    }
                }
                post("/content/pos") {
                    call.respondPageCached(renderer) {
                        Text("scope " + (sdui_frontend.cache.currentApp() ?: "none"))
                    }
                }
                post("/content/pos/direct") {
                    call.withPageAppScope {
                        call.respondPage(sdui_frontend.ui.dsl.Text("direct " + (sdui_frontend.cache.currentApp() ?: "none")))
                    }
                }
            }
        }

        val first = client.post("/content/index") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertEquals(first, client.post("/content/index") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText())
        assertEquals(1, renderer.renderCountForTests())
        variant = "second"
        val second = client.post("/content/index") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertNotEquals(first, second)
        assertEquals(2, renderer.renderCountForTests())

        // Bodies over the cache cap bypass the response cache but still run in the app scope.
        val huge = """{"_b":"""" + "x".repeat(600) + """"}"""
        val bypass = client.post("/content/pos") { contentType(ContentType.Application.Json); setBody(huge) }.bodyAsText()
        assertTrue(bypass.contains("posapp"), bypass)
        assertEquals(2, renderer.renderCountForTests())

        val direct = client.post("/content/pos/direct") { contentType(ContentType.Application.Json); setBody("{}") }.bodyAsText()
        assertTrue(direct.contains("direct posapp"), direct)
    }

    @Test
    fun `page renderer stays bounded under unique-input churn`() = testApplication {
        val renderer = PageRenderer(MockBackendApi(), maxEntries = 8)
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/churn") {
                    call.respondPageCached(renderer) {
                        Text("value " + (call.pageData()["n"]?.toString() ?: "none"))
                    }
                }
            }
        }

        repeat(40) { index ->
            val body = """{"n":$index}"""
            val first = client.post("/content/churn") { contentType(ContentType.Application.Json); setBody(body) }.bodyAsText()
            val second = client.post("/content/churn") { contentType(ContentType.Application.Json); setBody(body) }.bodyAsText()
            assertEquals(first, second)
            assertTrue(renderer.cacheSizeForTests() <= 8)
        }
        assertTrue(renderer.renderCountForTests() >= 40)
    }

    @Test
    fun `page renderer retains hot entries across one generation rotation`() = testApplication {
        val renderer = PageRenderer(MockBackendApi(), maxEntries = 4)
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/retain") {
                    call.respondPageCached(renderer) {
                        Text("value " + (call.pageData()["n"]?.toString() ?: "none"))
                    }
                }
            }
        }

        suspend fun get(n: Int): String = client.post("/content/retain") {
            contentType(ContentType.Application.Json)
            setBody("""{"n":$n}""")
        }.bodyAsText()

        val v0 = get(0)
        get(1)
        assertEquals(v0, get(0))
        assertEquals(2, renderer.renderCountForTests())
        get(2) // rotates generation 0 -> previous
        assertEquals(v0, get(0)) // still served from previous generation
        assertEquals(3, renderer.renderCountForTests())
        get(3)
        get(4) // rotates again, dropping the old previous generation
        assertEquals(v0, get(0)) // now a miss
        assertEquals(6, renderer.renderCountForTests())
        assertTrue(renderer.cacheSizeForTests() <= 4)
    }

    @Test
    fun `page renderer cache key uses structured auth identity`() = testApplication {
        val renderer = PageRenderer(MockBackendApi())
        application {
            install(ContentNegotiation) { json() }
            routing {
                post("/content/identity") {
                    val header = call.request.headers["Authorization"]
                    if (header != null) {
                        val roles = when (header) {
                            "roles-ab" -> setOf("a,b")
                            "roles-a-b" -> setOf("a", "b")
                            else -> setOf("same")
                        }
                        call.attributes.put(
                            sdui_frontend.security.authenticatedUserKey,
                            sdui_frontend.security.AuthenticatedUser("ana", roles, emptySet(), Long.MAX_VALUE),
                        )
                    }
                    call.respondPageCached(renderer) {
                        Text("roles=" + (call.authenticatedUserOrNull()?.roles?.toString() ?: "anon"))
                    }
                }
            }
        }

        suspend fun get(header: String?): String = client.post("/content/identity") {
            contentType(ContentType.Application.Json)
            setBody("{}")
            if (header != null) header("Authorization", header)
        }.bodyAsText()

        val anon = get(null)
        val ab = get("roles-ab")
        val aB = get("roles-a-b")
        assertEquals(anon, get(null))
        assertNotEquals(ab, aB)
        assertEquals(3, renderer.renderCountForTests())
        // Different raw headers with the same verified claims share the cached page.
        val sameFirst = get("same-1")
        assertNotEquals(ab, sameFirst)
        assertEquals(sameFirst, get("same-2"))
        assertEquals(4, renderer.renderCountForTests())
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
