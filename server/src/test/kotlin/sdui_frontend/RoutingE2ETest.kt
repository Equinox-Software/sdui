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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.model.BackendError
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoutingE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.flatten(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.flatten() }

    @Test
    fun `root responds with greeting`() = testApplication {
        application { module(deps) }
        assertEquals("Hello World!", client.get("/").bodyAsText())
    }

    @Test
    fun `location routes use defaults and query arguments`() = testApplication {
        application { module(deps) }
        assertEquals("Location: name=foo, arg1=42, arg2=default", client.get("/location/foo").bodyAsText())
        assertEquals("Location: name=foo, arg1=7, arg2=bar", client.get("/location/foo?arg1=7&arg2=bar").bodyAsText())
    }

    @Test
    fun `nested location routes are resolved`() = testApplication {
        application { module(deps) }
        assertEquals("Inside Edit(type=Type(name=t))", client.get("/type/t/edit").bodyAsText())
        assertEquals("Inside List(type=Type(name=t), page=3)", client.get("/type/t/list/3").bodyAsText())
    }

    @Test
    fun `content pages return component trees`() = testApplication {
        application { module(deps) }
        for (route in listOf("a", "b", "c", "d")) {
            val response = client.get("/content/$route")
            assertEquals(HttpStatusCode.OK, response.status, "route $route")
            val component = Json.decodeFromString<AppComponent>(response.bodyAsText())
            assertTrue(component.children.orEmpty().isNotEmpty(), "route $route should have children")
        }
    }

    @Test
    fun `content a carries style and navigation action`() = testApplication {
        application { module(deps) }
        val component = Json.decodeFromString<AppComponent>(client.get("/content/a").bodyAsText())

        assertEquals(ComponentType.VERTICAL, component.type)
        val all = component.flatten()
        assertTrue(all.any { it.id == "abTpuT" && it.type == ComponentType.EDIT_TEXT })
        val navigation = all.single { it.action?.navigate == "e" }
        assertEquals(listOf("abTpuT"), navigation.action?.keys)
        assertEquals(listOf(0, 50, 0, 0), all.first { it.id == "abTuT" }.style?.padding)
    }

    @Test
    fun `content e echoes received data`() = testApplication {
        application { module(deps) }
        val response = client.get("/content/e") {
            contentType(ContentType.Application.Json)
            setBody("""{"abTpuT":"carried over"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val component = Json.decodeFromString<AppComponent>(response.bodyAsText())
        assertEquals(ComponentType.TEXT, component.type)
        assertEquals("carried over", component.data?.jsonPrimitive?.content)
    }

    @Test
    fun `click routes resolve known ids`() = testApplication {
        application { module(deps) }

        val edit = Json.decodeFromString<AppComponent>(client.post("/click122").bodyAsText())
        assertEquals(ComponentType.VERTICAL, edit.type)
        assertTrue(
            edit.flatten().any {
                it.type == ComponentType.BUTTON && it.data?.jsonPrimitive?.content == "-- click after entering text"
            },
        )

        val submitted = Json.decodeFromString<AppComponent>(
            client.post("/click666") {
                contentType(ContentType.Application.Json)
                setBody("""{"abTuT":"typed text"}""")
            }.bodyAsText(),
        )
        assertTrue(submitted.flatten().any { it.data?.jsonPrimitive?.content == "typed text" })

        val database = Json.decodeFromString<AppComponent>(
            client.post("/click777") {
                contentType(ContentType.Application.Json)
                setBody("""{"abTuT":"from db"}""")
            }.bodyAsText(),
        )
        assertTrue(database.flatten().any { it.data?.jsonPrimitive?.content == "from db" })

        val list = Json.decodeFromString<AppComponent>(client.post("/click112").bodyAsText())
        assertEquals(ComponentType.SCROLL_VERTICAL, list.type)
    }

    @Test
    fun `capabilities page offers every capability`() = testApplication {
        application { module(deps) }
        val component = Json.decodeFromString<AppComponent>(client.get("/content/capabilities").bodyAsText())

        val requests = component.flatten().mapNotNull { it.action?.request }

        assertEquals(Capability.entries.toSet(), requests.map { it.capability }.toSet())
        assertEquals("capability-nfc", requests.first { it.capability == Capability.NFC }.resultKey)
    }

    @Test
    fun `capability results are echoed back`() = testApplication {
        application { module(deps) }
        val response = client.post("/capability-result") {
            contentType(ContentType.Application.Json)
            setBody("""{"capability-nfc":"04a2b3"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("04a2b3"))
    }

    @Test
    fun `theme endpoint serves the theme read at server start`() = testApplication {
        application { module(deps) }
        val response = client.get("/theme")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals("SDUI Default", body.getValue("name").jsonPrimitive.content)
        val light = body.getValue("light").jsonObject
        val dark = body.getValue("dark").jsonObject
        assertTrue(light.getValue("primary").jsonPrimitive.content.startsWith("#"))
        assertTrue(dark.getValue("secondary").jsonPrimitive.content.startsWith("#"))
    }

    @Test
    fun `every response carries a request id and a supplied one is echoed`() = testApplication {
        application { module(deps) }

        val generated = client.get("/")
        val generatedId = generated.headers[HttpHeaders.XRequestId].orEmpty()
        assertTrue(generatedId.isNotBlank())

        val supplied = client.get("/") { header(HttpHeaders.XRequestId, "req-supplied-1") }
        assertEquals("req-supplied-1", supplied.headers[HttpHeaders.XRequestId])
    }

    @Test
    fun `unhandled errors return a friendly message with the request id`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("{not json")
        }
        assertEquals(HttpStatusCode.InternalServerError, response.status)

        val error = Json.decodeFromString<BackendError>(response.bodyAsText())
        assertEquals("Sorry, something went wrong on our side. Please try again in a moment.", error.message)
        assertEquals(response.headers[HttpHeaders.XRequestId], error.requestId)
        assertTrue(error.requestId!!.isNotBlank())
    }

    @Test
    fun `mismatched client version is rejected and carries the request id`() = testApplication {
        application { module(deps) }
        val response = client.get("/content/index") { header("X-SDUI-Client-Version", "1") }
        assertEquals(HttpStatusCode.UpgradeRequired, response.status)

        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals(response.headers[HttpHeaders.XRequestId], body["requestId"]?.jsonPrimitive?.content)
        assertTrue(body.getValue("message").jsonPrimitive.content.contains("Please update the app"))
    }

    @Test
    fun `unknown click id is not found`() = testApplication {
        application { module(deps) }
        assertEquals(HttpStatusCode.NotFound, client.post("/click999").status)
    }

    @Test
    fun `auth login proxies backend token`() = testApplication {
        application { module(deps) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"123"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals("backend-token", body.getValue("token").jsonPrimitive.content)
        assertEquals(123456789L, body.getValue("validUntil").jsonPrimitive.content.toLong())
        assertEquals(listOf("index", "pos", "revenue", "customers", "contract", "inventory", "service", "info", "notifications"), Json.decodeFromString<List<String>>(body.getValue("routes").toString()))
    }

    @Test
    fun `auth login maps backend bad request to wrong mail`() = testApplication {
        application { module(testDependencies(jsonEngine(HttpStatusCode.BadRequest, """{"error":"unknown"}"""))) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"ghost","password":"123"}""")
        }
        assertEquals(400_001, Json.decodeFromString<BackendError>(response.bodyAsText()).errorCode)
    }

    @Test
    fun `auth login maps backend unauthorized to wrong password`() = testApplication {
        application { module(testDependencies(jsonEngine(HttpStatusCode.Unauthorized, """{"error":"bad password"}"""))) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"wrong"}""")
        }
        assertEquals(401_001, Json.decodeFromString<BackendError>(response.bodyAsText()).errorCode)
    }

    @Test
    fun `auth login turns backend failure into server error`() = testApplication {
        application { module(testDependencies(jsonEngine(HttpStatusCode.InternalServerError, "boom"))) }
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"abc","password":"123"}""")
        }
        assertEquals(HttpStatusCode.InternalServerError, response.status)
    }
}
