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
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.domain.WarehouseEvent
import sdui_frontend.plugins.SduiVersion
import sdui_frontend.plugins.VersionMismatch
import sdui_frontend.ui.component.AppComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PickingAndVersioningE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull((data as? kotlinx.serialization.json.JsonPrimitive)?.content) +
            children.orEmpty().flatMap { it.texts() })
            .filter { it.isNotBlank() }

    @Test
    fun `picking order can be created, claimed and completed by scanning`() = testApplication {
        application { module(deps) }

        val created = Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse") {
                contentType(ContentType.Application.Json)
                setBody("""{"warehouse":"WH-1","create":"1"}""")
            }.bodyAsText(),
        )
        val orderId = created.texts().first { it.startsWith("A-") }.substringBefore(":")
        assertTrue(created.texts().contains("Waiting to be picked up"))

        val claimed = Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse") {
                contentType(ContentType.Application.Json)
                setBody("""{"warehouse":"WH-1","claim":"$orderId"}""")
            }.bodyAsText(),
        )
        assertTrue(claimed.texts().any { it.startsWith(orderId) })
        assertTrue(claimed.texts().any { it.contains("Picked up") })

        val sku = claimed.texts().first { it.startsWith(orderId) }.substringAfter(": ").substringBefore(" x")

        val done = Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse") {
                contentType(ContentType.Application.Json)
                setBody("""{"warehouse":"WH-1","complete":"$orderId","scan":"$sku"}""")
            }.bodyAsText(),
        )
        assertTrue(done.texts().contains("Order $orderId done"))
    }

    @Test
    fun `wrong scan code is rejected`() = testApplication {
        application { module(deps) }

        client.get("/content/warehouse") {
            contentType(ContentType.Application.Json)
            setBody("""{"warehouse":"WH-1","claim":"A-1001"}""")
        }

        val page = Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse") {
                contentType(ContentType.Application.Json)
                setBody("""{"warehouse":"WH-1","complete":"A-1001","scan":"WRONG"}""")
            }.bodyAsText(),
        )

        assertTrue(page.texts().any { it.contains("does not match") })
    }

    @Test
    fun `content pages also answer POST because browsers reject GET bodies`() = testApplication {
        application { module(deps) }

        val page = Json.decodeFromString<AppComponent>(
            client.post("/content/warehouse") {
                contentType(ContentType.Application.Json)
                setBody("""{"warehouse":"WH-1","create":"1"}""")
            }.bodyAsText(),
        )
        assertTrue(page.texts().any { it.startsWith("A-") })
    }

    @Test
    fun `warehouse page subscribes to the event stream`() = testApplication {
        application { module(deps) }
        val page = Json.decodeFromString<AppComponent>(client.get("/content/warehouse").bodyAsText())

        assertEquals("/events/warehouse?warehouse=WH-1", page.live)
    }

    @Test
    fun `claiming emits a warehouse event`() = runTest {
        val api = MockBackendApi()
        val events = mutableListOf<WarehouseEvent>()
        backgroundScope.launch { api.warehouseEvents("WH-1").take(1).toList(events) }
        runCurrent()

        api.claimPicking("A-1001", "anna")
        runCurrent()

        assertEquals("claimed", events.single().type)
        assertEquals("WH-1", events.single().warehouse)
    }

    @Test
    fun `events are scoped to the warehouse`() = runTest {
        val api = MockBackendApi()
        val events = mutableListOf<WarehouseEvent>()
        backgroundScope.launch { api.warehouseEvents("WH-2").take(1).toList(events) }
        runCurrent()

        api.claimPicking("A-1001", "anna") // WH-1
        api.claimPicking("A-1003", "anna") // WH-2
        runCurrent()

        assertEquals("A-1003", events.single().orderId)
    }

    @Test
    fun `version endpoint reports server and minimum client versions`() = testApplication {
        application { module(deps) }
        val response = client.get("/version")

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.bodyAsText()
        assertTrue(body.contains(SduiVersion.SERVER))
        assertTrue(body.contains("\"api\":${SduiVersion.API}"))
    }

    @Test
    fun `incompatible client version is rejected with both versions`() = testApplication {
        application { module(deps) }
        val response = client.get("/content/index") {
            header(SduiVersion.CLIENT_VERSION_HEADER, "1")
        }

        assertEquals(HttpStatusCode.UpgradeRequired, response.status)
        val mismatch = Json.decodeFromString<VersionMismatch>(response.bodyAsText())
        assertEquals(1, mismatch.clientApi)
        assertEquals(SduiVersion.API, mismatch.serverApi)
        assertEquals(SduiVersion.SERVER, mismatch.serverVersion)
        assertTrue(mismatch.message.contains("Please update the app"))
    }

    @Test
    fun `compatible client version is accepted`() = testApplication {
        application { module(deps) }
        val response = client.get("/content/index") {
            header(SduiVersion.CLIENT_VERSION_HEADER, SduiVersion.MIN_CLIENT_API.toString())
        }

        assertEquals(HttpStatusCode.OK, response.status)
    }

    @Test
    fun `index shows version and demo data but no internals`() = testApplication {
        application { module(testDependencies(backendHost = null)) }
        val page = Json.decodeFromString<AppComponent>(client.get("/content/index").bodyAsText())
        val texts = page.texts()

        assertTrue(texts.any { it.startsWith("Server ${SduiVersion.SERVER}") })
        assertTrue(texts.contains("Demo data - no real backend attached"))
        // nothing that would help an attacker
        assertTrue(texts.none { it.contains("password", ignoreCase = true) })
        assertTrue(texts.none { it.contains("localhost") })
        assertTrue(texts.none { it.contains("backend.test") })
    }
}
