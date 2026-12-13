package sdui_frontend

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import sdui_frontend.ui.CData
import sdui_frontend.ui.CPage
import sdui_frontend.ui.toJsonElement
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.TopLevelLayout.column
import sdui_frontend.ui.component.TopLevelWidget.text
import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.style.FILL
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UiModelTest {

    @Test
    fun `padding all sides`() {
        assertEquals(listOf(8, 8, 8, 8), CStyle().apply { padding(8) }.padding)
    }

    @Test
    fun `padding vertical and horizontal`() {
        assertEquals(listOf(2, 3, 2, 3), CStyle().apply { padding(2, 3) }.padding)
    }

    @Test
    fun `padding per side with named arguments`() {
        assertEquals(listOf(1, 2, 3, 4), CStyle().apply { padding(start = 1, top = 2, end = 3, bottom = 4) }.padding)
    }

    @Test
    fun `padding defaults missing sides to zero`() {
        assertEquals(listOf(0, 5, 0, 0), CStyle().apply { padding(top = 5) }.padding)
    }

    @Test
    fun `fill sentinel is minus one`() {
        assertEquals(-1, FILL)
    }

    @Test
    fun `cdata maps to json elements`() {
        assertEquals(JsonPrimitive("x"), CData.CString("x").toJsonElement())
        assertEquals(JsonPrimitive(7), CData.CInt(7).toJsonElement())
        assertEquals(JsonPrimitive(true), CData.CBoolean(true).toJsonElement())
        assertEquals(JsonPrimitive(9L), CData.CLong(9L).toJsonElement())
        assertEquals(JsonArray(listOf(JsonPrimitive("a"), JsonPrimitive("b"))), CData.CList(listOf("a", "b")).toJsonElement())
        assertEquals(buildJsonObject { put("a", "b") }, CData.CMapStr(mapOf("a" to "b")).toJsonElement())
        assertEquals(
            buildJsonObject { put("k", 1) },
            CData.CMap(mapOf("k" to CData.CInt(1))).toJsonElement(),
        )
    }

    @Test
    fun `cpage carries layout and data`() {
        val layout = text("id", "hello")
        val page = CPage(layout, CData.CString("hello"))
        assertEquals("id", page.layout.id)
        assertEquals(JsonPrimitive("hello"), page.data)
    }

    @Test
    fun `component dsl builds a tree`() {
        val root = column("root", style = { padding(4) }) {
            text("child-1", "one")
            column("nested") {
                text("child-2", "two") { color = 0xFF112233 }
            }
        }

        assertEquals(ComponentType.VERTICAL, root.type)
        assertEquals(listOf(4, 4, 4, 4), root.style?.padding)
        assertEquals(2, root.children?.size)
        assertEquals(ComponentType.VERTICAL, root.children?.get(1)?.type)
        assertEquals("child-2", root.children?.get(1)?.children?.single()?.id)
        assertEquals(0xFF112233, root.children?.get(1)?.children?.single()?.style?.color)
    }

    @Test
    fun `component json round trips`() {
        val root = column("root") {
            text("t", "hello") { padding(3) }
        }

        val encoded = Json.encodeToString(AppComponent.serializer(), root)
        val decoded = Json.decodeFromString(AppComponent.serializer(), encoded)

        assertEquals(Json.parseToJsonElement(encoded), Json.parseToJsonElement(Json.encodeToString(AppComponent.serializer(), decoded)))
        assertEquals("hello", decoded.children?.single()?.data?.jsonPrimitive?.content)
    }

    @Test
    fun `widget without style has null style`() {
        val component = text("id", "text")
        assertNull(component.style)
        assertEquals(ComponentType.TEXT, component.type)
    }
}
