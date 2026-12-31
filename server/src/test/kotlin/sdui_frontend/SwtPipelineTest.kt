package sdui_frontend

import sdui_frontend.swtbridge.SwtPipeline
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwtPipelineTest {
    private fun exampleSourceDir(): File {
        val candidates = listOf(
            File("../examples/swt-tabris/garden/src"),
            File("examples/swt-tabris/garden/src"),
        )
        return candidates.firstOrNull { it.isDirectory } ?: error("example source dir not found")
    }

    @Test
    fun `compiles a Tabris Java page and produces the bundled native page`() {
        val outputs = SwtPipeline.compileAndRender(
            sourceDirs = listOf(exampleSourceDir()),
            language = "en",
        )
        assertEquals(1, outputs.size)
        val plant = outputs.single()
        assertEquals("plant", plant.id)
        assertEquals("swt/plant", plant.route)
        assertEquals("Garden plants", plant.title)
        assertTrue(plant.json.contains("Plant 1"))
        assertTrue(plant.json.contains("Water plants"))
        assertTrue(plant.json.contains("Remind me tomorrow"))
        assertTrue(plant.json.contains("Pot size"))
        assertTrue(!plant.json.contains("Never shown"))

        val bundled = SwtPipeline::class.java.getResourceAsStream("/swt-pages/plant.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("bundled plant.json missing")
        assertEquals(bundled.trim(), plant.json.trim())
        sdui_frontend.schema.SduiSchemaDocument.PAGE.requireValid(plant.json)
    }

    @Test
    fun `language option reads the German properties bundle`() {
        val output = SwtPipeline.compileAndRender(
            sourceDirs = listOf(exampleSourceDir()),
            language = "de",
        ).single()
        assertEquals("Gartenpflanzen", output.title)
        assertTrue(output.json.contains("Pflanzen gießen"), output.json)
        assertTrue(output.json.contains("Topfgröße"), output.json)
        sdui_frontend.schema.SduiSchemaDocument.PAGE.requireValid(output.json)
    }

    @Test
    fun `converts a serialized SWT tree JSON file`() {
        val temp = kotlin.io.path.createTempFile("swt-tree", ".json").toFile()
        try {
            temp.writeText(
                """
                {"kind":"COMPOSITE","text":"","layout":{"kind":"GRID","numColumns":1,"verticalSpacing":8},
                 "children":[
                   {"kind":"LABEL","text":"From JSON","data":{"sdui-role":"title"}},
                   {"kind":"TEXT","message":"Name","data":{"sdui-key":"name"}},
                   {"kind":"BUTTON","text":"Go","hasSelectionListener":true,"data":{"sdui-id":"go"}}
                 ]}
                """.trimIndent(),
            )
            val json = SwtPipeline.convertJson(temp, route = "swt/demo", title = "JSON page")
            assertTrue(json.contains("From JSON"))
            assertTrue(json.contains("swt/demo"))
            sdui_frontend.schema.SduiSchemaDocument.PAGE.requireValid(json)
        } finally {
            temp.delete()
        }
    }
}
