package nyx.sdui.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DisplayModeTest {

    @Test
    fun `parses the pwa display modes case-insensitively`() {
        assertEquals(DisplayMode.FULLSCREEN, DisplayMode.from("fullscreen"))
        assertEquals(DisplayMode.FULLSCREEN, DisplayMode.from(" FULLSCREEN "))
        assertEquals(DisplayMode.MINIMAL_UI, DisplayMode.from("minimal-ui"))
        assertEquals(DisplayMode.MINIMAL_UI, DisplayMode.from("minimal_ui"))
        assertEquals(DisplayMode.BROWSER, DisplayMode.from("browser"))
        assertEquals(DisplayMode.STANDALONE, DisplayMode.from("standalone"))
    }

    @Test
    fun `unknown or missing modes stay standalone`() {
        assertEquals(DisplayMode.STANDALONE, DisplayMode.from(null))
        assertEquals(DisplayMode.STANDALONE, DisplayMode.from(""))
        assertEquals(DisplayMode.STANDALONE, DisplayMode.from("kiosk"))
    }

    @Test
    fun `only fullscreen hides the system bars`() {
        assertTrue(DisplayMode.FULLSCREEN.hidesSystemBars)
        assertFalse(DisplayMode.STANDALONE.hidesSystemBars)
        assertFalse(DisplayMode.MINIMAL_UI.hidesSystemBars)
        assertFalse(DisplayMode.BROWSER.hidesSystemBars)
    }

    @Test
    fun `theme without a display mode decodes with the default`() {
        val theme = nyx.sdui.network.sduiJson.decodeFromString<ServerTheme>(
            """
            {"name":"T",
             "light":{"primary":"#000000","onPrimary":"#FFFFFF","secondary":"#000000","tertiary":"#000000","background":"#FFFFFF","onBackground":"#000000","surface":"#FFFFFF","onSurface":"#000000","error":"#000000","onError":"#FFFFFF"},
             "dark":{"primary":"#FFFFFF","onPrimary":"#000000","secondary":"#FFFFFF","tertiary":"#FFFFFF","background":"#000000","onBackground":"#FFFFFF","surface":"#000000","onSurface":"#FFFFFF","error":"#FFFFFF","onError":"#000000"}}
            """.trimIndent(),
        )

        assertEquals(null, theme.displayMode)
        assertEquals(DisplayMode.STANDALONE, DisplayMode.from(theme.displayMode))
    }
}
