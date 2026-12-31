package nyx.sdui

import kotlinx.serialization.json.Json
import nyx.sdui.schema.SduiSchemaValidator
import nyx.tabris.schema.TabrisSchemaValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabrisSchemaAndroidTest {
    @Test
    fun tabrisSchemaValidatorSupportsDraft2020OnAndroid() {
        assertTrue(TabrisSchemaValidator.schemaText.contains("\"https://json-schema.org/draft/2020-12/schema\""))
        val valid = """
            {
              "title": "Android",
              "route": "swt/plant",
              "root": {
                "kind": "SHELL",
                "text": "Android",
                "children": [
                  {"kind": "LABEL", "text": "Plant 1"},
                  {"kind": "TEXT", "data": {"sdui-key": "name"}},
                  {"kind": "BUTTON", "text": "Water plants", "hasSelectionListener": true}
                ]
              }
            }
        """.trimIndent()
        assertEquals(emptyList<String>(), TabrisSchemaValidator.uiErrors(valid))
        assertTrue(TabrisSchemaValidator.uiErrors("""{"root":{"kind":"NOPE"}}""").isNotEmpty())

        val sduiPage = Json.parseToJsonElement(
            """{"id":"root","type":"VERTICAL","title":"Android","children":[{"id":"t","type":"TEXT","data":"Hi"}]}""",
        )
        assertEquals(emptyList<String>(), SduiSchemaValidator.validatePage(sduiPage))
        assertTrue(
            SduiSchemaValidator.validatePage(Json.parseToJsonElement("""{"id":"root","type":"NOPE"}""")).isNotEmpty(),
        )
    }
}
