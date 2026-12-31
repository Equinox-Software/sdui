package nyx.tabris.schema

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TabrisSchemaValidatorTest {
    private val validPage = """
        {
          "title": "Shared client",
          "route": "swt/plant",
          "root": {
            "kind": "SHELL",
            "text": "Shared client",
            "children": [
              {"kind": "LABEL", "text": "Plant 1"},
              {"kind": "TEXT", "message": "Name", "data": {"sdui-key": "name"}},
              {"kind": "BUTTON", "text": "Water plants", "hasSelectionListener": true}
            ]
          }
        }
    """.trimIndent()

    @Test
    fun `shared validator embeds and enforces the draft 2020-12 tabris schema`() {
        assertTrue(TabrisSchemaValidator.schemaText.contains("\"https://json-schema.org/draft/2020-12/schema\""))
        assertEquals(emptyList(), TabrisSchemaValidator.uiErrors(validPage))
        assertEquals(
            emptyList(),
            TabrisSchemaValidator.validateUi(Json.parseToJsonElement(validPage)),
        )
    }

    @Test
    fun `invalid tabris trees report schema violations`() {
        assertTrue(TabrisSchemaValidator.uiErrors("""{"kind":"NOPE"}""").any { it.contains("kind") })
        assertTrue(TabrisSchemaValidator.uiErrors("""{"kind":"TEXT","future":true}""").any { it.contains("future") })
        assertTrue(TabrisSchemaValidator.uiErrors("""{"root":{"kind":"TEXT"},"future":true}""").any { it.contains("future") })
        assertTrue(TabrisSchemaValidator.uiErrors("""{"root":""").single().startsWith("not valid JSON"))
    }
}
