package sdui_frontend

import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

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
}
