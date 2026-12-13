package nyx.sdui.components.base

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ComponentSerializationTest {

    /** Mock data shaped exactly like the SDUI server's /content/a response. */
    private val mockPage = """
        {
          "id": "abc",
          "type": "VERTICAL",
          "style": { "padding": [0, 30, 0, 30] },
          "children": [
            { "id": "aa", "type": "TEXT", "data": " --- BBB ---" },
            {
              "id": "bb",
              "type": "BOX",
              "children": [
                { "id": "ab", "type": "TEXT", "data": "Helooolo!", "style": { "color": -5593941, "padding": [40, 40, 40, 40] } },
                { "id": "ba", "type": "TEXT", "data": "Hellppo!" }
              ]
            },
            {
              "id": "122",
              "type": "BUTTON",
              "data": "navigate",
              "action": { "navigate": "c" }
            },
            { "id": "kkk", "type": "DIVIDER" }
          ]
        }
    """.trimIndent()

    @Test
    fun `page from server is decoded into a component tree`() {
        val component = Json.decodeFromString<Component>(mockPage)

        assertEquals("abc", component.id)
        assertEquals(ComponentType.VERTICAL, component.type)
        assertEquals(listOf(0, 30, 0, 30), component.style?.padding)
        assertEquals(4, component.children?.size)

        val box = component.children!![1]
        assertEquals(ComponentType.BOX, box.type)
        assertEquals("Helooolo!", box.children!![0].data?.jsonPrimitive?.content)

        val button = component.children!![2]
        assertEquals("c", button.action?.navigate)
    }

    @Test
    fun `missing optional fields fall back to defaults`() {
        val component = Json.decodeFromString<Component>("""{"id":"x","type":"TEXT","data":"hi"}""")

        assertNull(component.children)
        assertNull(component.action)
        assertEquals(CStyle(), component.style)
    }

    @Test
    fun `unknown fields are tolerated by the configured json`() {
        val lenient = Json { ignoreUnknownKeys = true }
        val component = lenient.decodeFromString<Component>("""{"id":"x","type":"TEXT","data":"hi","futureField":true}""")

        assertEquals("x", component.id)
    }

    @Test
    fun `action and style round trip`() {
        val action = CAction(click = "1", navigate = "2", select = "3", keys = listOf("k"))
        val style = CStyle(padding = listOf(1, 2, 3, 4), color = 0xFF00FF00, width = 10, height = -1)

        assertEquals(action, Json.decodeFromString<CAction>(Json.encodeToString(action)))
        assertEquals(style, Json.decodeFromString<CStyle>(Json.encodeToString(style)))
    }

    @Test
    fun `style color defaults to black`() {
        val style = Json.decodeFromString<CStyle>("{}")
        assertEquals(0xFF000000, style.color)
    }
}
