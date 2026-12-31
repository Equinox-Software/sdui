package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwtPagesE2ETest {
    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content, label) + children.orEmpty().flatMap { it.texts() })
            .filter { it.isNotBlank() }

    private fun AppComponent.all(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.all() }

    private suspend fun io.ktor.client.HttpClient.page(route: String): AppComponent =
        Json.decodeFromString(get("/content/$route").bodyAsText())

    @Test
    fun `swt demo route serves a native page`() = testApplication {
        application { module(deps) }
        val page = client.page("swt")
        assertEquals("SWT / Tabris bridge", page.title)
        val texts = page.texts()
        assertTrue(texts.contains("Plant care"), texts.toString())
        assertTrue(texts.contains("Water plants"), texts.toString())
        assertEquals(ComponentType.SCROLL_VERTICAL, page.type)
    }

    @Test
    fun `swt demo route runs selection listeners and preserves submitted fields`() = testApplication {
        application { module(deps) }
        val initial = client.page("swt")
        val water = initial.all().first { it.type == ComponentType.BUTTON && it.data?.jsonPrimitive?.content == "Water plants" }
        val event = water.action?.payload?.get("__swt_event")?.jsonPrimitive?.content
        assertTrue(!event.isNullOrBlank())

        val clicked = client.post("/content/swt") {
            contentType(ContentType.Application.Json)
            setBody(
                Json.encodeToString(
                    kotlinx.serialization.json.JsonObject.serializer(),
                    kotlinx.serialization.json.buildJsonObject {
                        put("__swt_event", kotlinx.serialization.json.JsonPrimitive(event))
                        put("swt-name", kotlinx.serialization.json.JsonPrimitive("Mia"))
                        put("swt-plant", kotlinx.serialization.json.JsonPrimitive("Flower"))
                        put("swt-remind", kotlinx.serialization.json.JsonPrimitive("false"))
                    },
                ),
            )
        }.bodyAsText().let { Json.decodeFromString<AppComponent>(it) }
        val texts = clicked.texts()
        assertTrue(texts.contains("1 plants watered today"), texts.toString())
        val nodes = clicked.all()
        assertEquals("Mia", nodes.first { it.id == "swt-name" }.data?.jsonPrimitive?.content)
        assertEquals("Flower", nodes.first { it.id == "swt-plant" }.data?.jsonPrimitive?.content)
        assertEquals("false", nodes.first { it.id == "swt-remind" }.data?.jsonPrimitive?.content)
    }

    @Test
    fun `pipeline generated page is served from resources with 404 fallback`() = testApplication {
        application { module(deps) }
        val page = client.page("swt/plant")
        assertEquals("Garden plants", page.title)
        val texts = page.texts()
        assertTrue(texts.contains("Plant 1"), texts.toString())
        assertTrue(texts.contains("Water plants"), texts.toString())
        assertTrue(texts.contains("Pot size"), texts.toString())

        val missing = client.get("/content/swt/does-not-exist")
        assertEquals(HttpStatusCode.NotFound, missing.status)
    }

    @Test
    fun `tabris ui schema is served as a draft 2020-12 schema`() = testApplication {
        application { module(deps) }
        val response = client.get("/schema/tabris-ui.schema.json")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.contentType()?.toString().orEmpty().contains("application/schema+json"))
        val body = response.bodyAsText()
        assertTrue(body.contains("\"https://json-schema.org/draft/2020-12/schema\""), body.take(200))
        assertTrue(body.contains("tabris/schema/tabris-ui.schema.json"))
    }
}
