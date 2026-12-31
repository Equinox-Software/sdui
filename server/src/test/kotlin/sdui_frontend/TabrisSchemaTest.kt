package sdui_frontend

import nyx.tabris.schema.TabrisSchemaValidator
import sdui_frontend.swtbridge.SwtPipeline
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TabrisSchemaTest {
    private val validPage = """
        {
          "title": "Android",
          "route": "swt/plant",
          "root": {
            "kind": "SHELL",
            "text": "Android",
            "layout": {"kind": "GRID", "numColumns": 2, "verticalSpacing": 10},
            "children": [
              {"kind": "LABEL", "text": "Plant 1", "style": 0, "data": {"sdui-role": "title"}},
              {"kind": "TEXT", "message": "Name", "data": {"sdui-key": "name"}},
              {"kind": "BUTTON", "text": "Save", "hasSelectionListener": true, "layoutData": {"kind": "GRID", "horizontalSpan": 2}}
            ]
          }
        }
    """.trimIndent()

    @Test
    fun `tabris ui schema is a self-identifying draft 2020-12 schema`() {
        assertContains(TabrisSchemaValidator.schemaText, "\"https://json-schema.org/draft/2020-12/schema\"")
        assertContains(
            TabrisSchemaValidator.schemaText,
            "\"https://raw.githubusercontent.com/Equinox-Software/sdui/main/tabris/schema/tabris-ui.schema.json\"",
        )
        assertEquals(emptyList(), TabrisSchemaValidator.uiErrors(validPage))
    }

    @Test
    fun `tabris ui schema validates nodes and rejects malformed trees`() {
        assertEquals(
            emptyList(),
            TabrisSchemaValidator.uiErrors("""{"kind":"COMPOSITE","children":[{"kind":"TEXT","text":"Hi"}]}"""),
        )
        assertTrue(TabrisSchemaValidator.uiErrors("""{"kind":"CAROUSEL"}""").any { it.contains("kind") })
        assertTrue(TabrisSchemaValidator.uiErrors("""{"kind":"TEXT","bogus":true}""").any { it.contains("bogus") })
        assertTrue(
            TabrisSchemaValidator.uiErrors("""{"root":{"kind":"TEXT"},"extra":1}""").any { it.contains("extra") },
        )
        assertTrue(
            TabrisSchemaValidator.uiErrors("""{"kind":"COMPOSITE","data":{"sdui-key":7}}""").isNotEmpty(),
        )
        assertTrue(TabrisSchemaValidator.uiErrors("""{"root":""").single().startsWith("invalid JSON"))
    }

    @Test
    fun `pipeline rejects invalid tabris json before compiling`() {
        val temp = kotlin.io.path.createTempFile("tabris-bad", ".json").toFile()
        try {
            temp.writeText("""{"root":{"kind":"NOT_A_WIDGET"}}""")
            val error = assertFailsWith<IllegalStateException> {
                SwtPipeline.convertJson(temp)
            }
            assertTrue(error.message.orEmpty().contains("tabris/schema/tabris-ui.schema.json"), error.message)
        } finally {
            temp.delete()
        }
    }
}
