package sdui_frontend

import sdui_frontend.theme.ThemeSource
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ThemeTest {

    private fun themeJson(primary: String = "#112233", darkSecondary: String = "#445566") = """
        {"name":"Test","light":{"primary":"$primary","onPrimary":"#FFFFFF","secondary":"#625B71","tertiary":"#7D5260","background":"#FFFBFE","onBackground":"#1C1B1F","surface":"#FFFBFE","onSurface":"#1C1B1F","error":"#B3261E","onError":"#FFFFFF"},"dark":{"primary":"#D0BCFF","onPrimary":"#381E72","secondary":"$darkSecondary","tertiary":"#EFB8C8","background":"#1C1B1F","onBackground":"#E6E1E5","surface":"#1C1B1F","onSurface":"#E6E1E5","error":"#F2B8B5","onError":"#601410"}}
    """.trimIndent()

    @Test
    fun `bundled theme loads when no file is configured`() {
        val theme = ThemeSource.load(null)

        assertTrue(theme.light.primary.startsWith("#"))
        assertTrue(theme.dark.primary.startsWith("#"))
    }

    @Test
    fun `theme file overrides the bundled theme`() {
        val file = File.createTempFile("theme", ".json").apply {
            writeText(themeJson())
            deleteOnExit()
        }

        val theme = ThemeSource.load(file.absolutePath)

        assertEquals("Test", theme.name)
        assertEquals("#112233", theme.light.primary)
        assertEquals("#445566", theme.dark.secondary)
    }

    @Test
    fun `invalid dark color is rejected`() {
        val file = File.createTempFile("theme", ".json").apply {
            writeText(themeJson(darkSecondary = "not-a-color"))
            deleteOnExit()
        }

        val error = assertFailsWith<IllegalArgumentException> { ThemeSource.load(file.absolutePath) }
        assertContains(error.message.orEmpty(), "dark")
    }

    @Test
    fun `display mode defaults to standalone and can be configured`() {
        assertEquals("standalone", ThemeSource.load(null).displayMode)

        val file = File.createTempFile("theme", ".json").apply {
            writeText(themeJson().replace("\"name\":\"Test\"", "\"name\":\"Test\",\"displayMode\":\"fullscreen\""))
            deleteOnExit()
        }

        assertEquals("fullscreen", ThemeSource.load(file.absolutePath).displayMode)
    }

    @Test
    fun `unknown display mode is rejected`() {
        val file = File.createTempFile("theme", ".json").apply {
            writeText(themeJson().replace("\"name\":\"Test\"", "\"name\":\"Test\",\"displayMode\":\"kiosk\""))
            deleteOnExit()
        }

        val error = assertFailsWith<IllegalArgumentException> { ThemeSource.load(file.absolutePath) }
        assertContains(error.message.orEmpty(), "displayMode")
    }

    @Test
    fun `invalid json is rejected with the file in the message`() {
        val file = File.createTempFile("theme", ".json").apply {
            writeText("{oops")
            deleteOnExit()
        }

        val error = assertFailsWith<IllegalStateException> { ThemeSource.load(file.absolutePath) }
        assertContains(error.message.orEmpty(), "Invalid theme")
        assertContains(error.message.orEmpty(), file.absolutePath)
    }

    @Test
    fun `font scale outside the schema range is rejected`() {
        val file = File.createTempFile("theme", ".json").apply {
            writeText(themeJson().replace("\"name\":\"Test\"", "\"name\":\"Test\",\"fontScale\":2.5"))
            deleteOnExit()
        }

        val error = assertFailsWith<IllegalArgumentException> { ThemeSource.load(file.absolutePath) }
        assertContains(error.message.orEmpty(), "fontScale")
    }

    @Test
    fun `missing color and unknown theme field are rejected by the schema`() {
        val missingColor = File.createTempFile("theme", ".json").apply {
            writeText(themeJson().replace("\"error\":\"#B3261E\",", ""))
            deleteOnExit()
        }
        val missingError = assertFailsWith<IllegalArgumentException> { ThemeSource.load(missingColor.absolutePath) }
        assertContains(missingError.message.orEmpty(), "error")

        val unknownField = File.createTempFile("theme", ".json").apply {
            writeText(themeJson().replace("\"name\":\"Test\"", "\"name\":\"Test\",\"extra\":true"))
            deleteOnExit()
        }
        val unknownError = assertFailsWith<IllegalArgumentException> { ThemeSource.load(unknownField.absolutePath) }
        assertContains(unknownError.message.orEmpty(), "extra")
    }

    @Test
    fun `missing theme file is rejected`() {
        val error = assertFailsWith<IllegalArgumentException> { ThemeSource.load("/no/such/theme.json") }
        assertContains(error.message.orEmpty(), "does not exist")
    }
}
