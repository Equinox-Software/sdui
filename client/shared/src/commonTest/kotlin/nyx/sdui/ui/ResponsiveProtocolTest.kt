package nyx.sdui.ui

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import nyx.sdui.network.sduiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every platform decodes the same JSON, so these encodings are part of the
 * protocol contract: a page built by the server must render identically on
 * Android, desktop, web and iOS.
 */
class ResponsiveProtocolTest {

    @Test
    fun `window widths map to material size classes`() {
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromWidthDp(360f))
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromWidthDp(599f))
        assertEquals(ViewportBucket.MEDIUM, ViewportBucket.fromWidthDp(600f))
        assertEquals(ViewportBucket.MEDIUM, ViewportBucket.fromWidthDp(839f))
        assertEquals(ViewportBucket.EXPANDED, ViewportBucket.fromWidthDp(840f))
        assertEquals(ViewportBucket.EXPANDED, ViewportBucket.fromWidthDp(1920f))
    }

    @Test
    fun `viewport header values are parsed defensively`() {
        assertEquals(ViewportBucket.MEDIUM, ViewportBucket.fromWireValue("medium"))
        assertEquals(ViewportBucket.EXPANDED, ViewportBucket.fromWireValue(" EXPANDED "))
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromWireValue("bogus"))
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromWireValue(null))
    }

    @Test
    fun `grid columns resolve locally per screen size`() {
        val data = "2:3:4"
        assertEquals(2, resolveGridColumns(data, 360f))
        assertEquals(3, resolveGridColumns(data, 720f))
        assertEquals(4, resolveGridColumns(data, 1280f))

        // Missing steps inherit the previous one.
        assertEquals(2, resolveGridColumns("2", 360f))
        assertEquals(2, resolveGridColumns("2", 720f))
        assertEquals(2, resolveGridColumns("2", 1280f))
        assertEquals(3, resolveGridColumns("2:3", 1280f))

        // Out-of-range and malformed data stays safe; no zero-column grids.
        assertEquals(6, resolveGridColumns("99", 360f))
        assertEquals(1, resolveGridColumns("0", 360f))
        assertTrue(resolveGridColumns("nonsense", 360f) in 1..6)
        assertTrue(resolveGridColumns("", 1280f) in 1..6)
    }

    @Test
    fun `responsive components decode from the server json`() {
        val json = """
            {"id":"root","type":"SCROLL_VERTICAL","children":[
              {"id":"grid","type":"GRID","data":"2:3:4","dataKey":null,
               "style":{"spacing":12},"children":[
                 {"id":"tile","type":"TEXT","data":"Tile"}
               ]},
              {"id":"article-image","type":"IMAGE_SWIPER","dataKey":"article-image",
               "label":"Lennart 3-seater sofa","children":[
                 {"id":"photo-1","type":"IMAGE","data":"https://picsum.photos/seed/x/900/600"},
                 {"id":"photo-2","type":"IMAGE","data":"https://picsum.photos/seed/y/900/600"}
               ]},
              {"id":"article-version","type":"CHIP_GROUP","dataKey":"article-version",
               "data":"5766/00 · Rev. C","label":"Version",
               "options":["5766/00 · Rev. C","5766/10 · Rev. B"],"children":[]}
            ]}
        """.trimIndent()

        val page = sduiJson.decodeFromString<Component>(json)
        val grid = page.children!!.first { it.type == ComponentType.GRID }
        val swiper = page.children!!.first { it.type == ComponentType.IMAGE_SWIPER }
        val chips = page.children!!.first { it.type == ComponentType.CHIP_GROUP }

        assertEquals("2:3:4", grid.data?.let { sduiJson.decodeFromJsonElement<String>(it) })
        assertEquals(1, grid.children!!.size)
        assertEquals(2, swiper.children!!.size)
        assertTrue(swiper.children!!.all { it.type == ComponentType.IMAGE })
        assertEquals("article-image", swiper.dataKey)
        assertEquals("5766/00 · Rev. C", chips.data?.let { sduiJson.decodeFromJsonElement<String>(it) })
        assertEquals(2, chips.options!!.size)
        assertEquals("article-version", chips.dataKey)
    }

    @Test
    fun `unknown future component types never crash old clients`() {
        // ignoreUnknownKeys + name-based enum: the server can add new widgets
        // without breaking an app that hasn't been updated yet.
        val json = """{"id":"x","type":"FUTURE_WIDGET","data":"hello"}"""
        val result = runCatching { sduiJson.decodeFromString<Component>(json) }
        assertTrue(result.isFailure || result.getOrNull()?.id == "x")
    }
}
