package sdui_frontend

import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.i18n.fastFormatMessage
import java.text.MessageFormat
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MessagesTest {

    @Test
    fun `bundles are loaded once per language`() {
        // Requests ask for messages several times each; the bundle must be reused.
        assertSame(Messages.forLanguage(Language.EN), Messages.forLanguage(Language.EN))
        assertSame(Messages.forLanguage(Language.DE), Messages.forLanguage(Language.DE))
    }

    @Test
    fun `languages stay separate and missing keys fall back to the key`() {
        assertEquals("Back", Messages.forLanguage(Language.EN)["common.back"])
        assertEquals("Zurück", Messages.forLanguage(Language.DE)["common.back"])
        assertEquals("does.not.exist", Messages.forLanguage(Language.EN)["does.not.exist"])
    }

    @Test
    fun `fast formatting is identical to messageformat for every bundled message`() {
        var formatted = 0
        for (language in Language.entries) {
            val properties = Properties().apply {
                val stream = MessagesTest::class.java.classLoader
                    .getResourceAsStream("messages_${language.code}.properties")!!
                stream.reader(Charsets.UTF_8).use { load(it) }
            }
            val messages = Messages.forLanguage(language)
            for (key in properties.stringPropertyNames()) {
                val pattern = properties.getProperty(key)
                val maxIndex = Regex("\\{(\\d+)").findAll(pattern)
                    .map { it.groupValues[1].toInt() }.maxOrNull() ?: continue
                // Mix the argument kinds the pages really pass: counts, money
                // strings and a decimal.
                val args = (0..maxIndex).map { index ->
                    when (index % 3) {
                        0 -> 1234 as Any
                        1 -> "Text $index" as Any
                        else -> 1.5 as Any
                    }
                }.toTypedArray()
                assertEquals(
                    MessageFormat.format(pattern, *args),
                    messages.format(key, *args),
                    "message $key (${language.code})",
                )
                formatted++
            }
        }
        assertTrue(formatted > 20, "expected many formatted messages, was $formatted")
    }

    @Test
    fun `fast formatting matches messageformat for plain placeholders`() {
        val cases = listOf(
            "no placeholders" to arrayOf<Any>(),
            "{0} and {1}" to arrayOf<Any>("x", 42),
            "count {0} at {1} - {2}" to arrayOf<Any>(3, "Berlin", 1.5),
            "repeat {0} {0}" to arrayOf<Any>(7),
        )
        for ((pattern, args) in cases) {
            assertEquals(MessageFormat.format(pattern, *args), fastFormatMessage(pattern, args))
        }
    }

    @Test
    fun `fast formatting leaves special patterns to messageformat`() {
        // MessageFormat quoting, typed formats, unbalanced braces, missing args.
        assertNull(fastFormatMessage("'quoted' {0}", arrayOf<Any>("x")))
        assertNull(fastFormatMessage("{0,number}", arrayOf<Any>(1)))
        assertNull(fastFormatMessage("{0", arrayOf<Any>(1)))
        assertNull(fastFormatMessage("{0}}", arrayOf<Any>(1)))
        assertNull(fastFormatMessage("{1}", arrayOf<Any>(1)))
        assertNull(fastFormatMessage("{0}", arrayOf<Any>(java.util.Date(0))))
    }
}
