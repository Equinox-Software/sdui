package sdui_frontend

import org.junit.jupiter.api.Test
import sdui_frontend.schema.SduiSchemaDocument
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Tests for the JSON Schema contract itself (the schema/ directory):
 * - every document is loadable as a Draft 2020-12 schema and identifies itself,
 * - the page schema accepts the wire encoding of every component type and
 *   rejects malformed components, actions, styles, tables and nested children,
 * - the theme and API payload schemas accept their real payloads and reject
 *   missing/mistyped fields.
 *
 * The real pages of the app are validated against the page schema in
 * [ProtocolContractTest] and [ProtocolSnapshotTest].
 */
class SduiSchemaTest {

    private fun assertInvalid(document: SduiSchemaDocument, json: String, vararg fragments: String) {
        val errors = document.validate(json)
        assertTrue(errors.isNotEmpty(), "expected ${document.file} to reject: $json")
        fragments.forEach { fragment ->
            assertTrue(
                errors.any { it.contains(fragment, ignoreCase = true) },
                "expected an error containing '$fragment' for $json, got $errors",
            )
        }
    }

    private fun assertValid(document: SduiSchemaDocument, json: String) {
        val errors = document.validate(json)
        assertEquals(emptyList(), errors, "$json should match ${document.file}")
    }

    // ------------------------------------------------------------ schema documents

    @Test
    fun `every schema document is a self-identifying draft 2020-12 schema`() {
        val files = SduiSchemaDocument.entries.map { it.file }
        assertEquals(files.size, files.distinct().size, "schema files must have unique names")

        SduiSchemaDocument.entries.forEach { document ->
            val text = document.text
            assertContains(text, "\"https://json-schema.org/draft/2020-12/schema\"")
            assertContains(text, "\"https://raw.githubusercontent.com/Equinox-Software/sdui/main/schema/${document.file}\"")
            assertNotNull(SduiSchemaDocument.fromFile(document.file))
            // Loading the validator compiles the schema; a broken schema throws here.
            assertTrue(document.validate("{}").isNotEmpty(), "${document.file} should reject an empty object")
        }
        assertEquals(SduiSchemaDocument.entries.size, SduiSchemaDocument.entries.mapNotNull { SduiSchemaDocument.fromFile(it.file) }.size)
        assertEquals(null, SduiSchemaDocument.fromFile("missing.schema.json"))
    }

    @Test
    fun `validated page cache remembers valid JSON and never caches invalid JSON`() {
        val page = SduiSchemaDocument.PAGE
        page.clearValidationCacheForTests()
        val valid = """{"id":"p","type":"TEXT","data":"hello"}"""
        assertEquals(emptyList(), page.validateCached(valid))
        assertEquals(1, page.validationCacheSizeForTests())
        // A second lookup is served from the cache (same result, no new entry).
        assertEquals(emptyList(), page.validateCached(valid))
        assertEquals(1, page.validationCacheSizeForTests())

        val invalid = """{"id":"p","type":"TEXT"}"""
        assertTrue(page.validateCached(invalid).isNotEmpty())
        assertEquals(1, page.validationCacheSizeForTests())
        page.clearValidationCacheForTests()
    }

    @Test
    fun `signature cache collision never turns invalid JSON into a hit`() {
        val page = SduiSchemaDocument.PAGE
        page.clearValidationCacheForTests()
        val valid = """{"id":"p","type":"TEXT","data":"hello"}"""
        assertEquals(emptyList(), page.validateCached(valid))
        // Flip an unsampled character into broken JSON with the same length/sampled signature.
        val chars = valid.toCharArray()
        val n = chars.size
        val sampled = (0..7).flatMap { chunk ->
            val pos = (((n - 4).toLong() * chunk) / 7).toInt()
            (pos until pos + 4).toList()
        }.toSet()
        val unsampled = (0 until n).first { it !in sampled }
        chars[unsampled] = 'x'
        val corrupted = String(chars)
        assertTrue(page.validateCached(corrupted).isNotEmpty(), "corrupted JSON must not hit the cache")
        // Invalid JSON was not remembered.
        assertEquals(1, page.validationCacheSizeForTests())
        page.clearValidationCacheForTests()
    }

    @Test
    fun `validation cache stays bounded under unique valid pages`() {
        val page = SduiSchemaDocument.PAGE
        page.clearValidationCacheForTests()
        repeat(SduiSchemaDocument.MAX_VALIDATED_PAGES + 25) { index ->
            val valid = """{"id":"p$index","type":"TEXT","data":"hello"}"""
            assertEquals(emptyList(), page.validateCached(valid))
            assertTrue(page.validationCacheSizeForTests() <= SduiSchemaDocument.MAX_VALIDATED_PAGES)
        }
        assertTrue(page.validationCacheSizeForTests() > 0)
        page.clearValidationCacheForTests()
    }

    @Test
    fun `malformed JSON is reported as one schema error instead of throwing`() {
        val errors = SduiSchemaDocument.PAGE.validate("""{"id":""")
        assertEquals(1, errors.size)
        assertTrue(errors.single().startsWith("invalid JSON"), errors.single())
    }

    // ------------------------------------------------------------ page schema: valid shapes

    @Test
    fun `page schema accepts the wire shapes of every component type`() {
        val components = listOf(
            """{"id":"col","type":"SCROLL_VERTICAL","style":{"padding":[16,16,16,16],"width":-1,"spacing":14},"children":[]}""",
            """{"id":"row","type":"SCROLL_HORIZONTAL","children":[]}""",
            """{"id":"h","type":"HORIZONTAL","action":{"navigate":"pos","payload":{}},"children":[]}""",
            """{"id":"box","type":"BOX","style":{"color":4284895396,"height":-1,"corner":24,"center":true},"children":[]}""",
            """{"id":"v","type":"VERTICAL","children":[]}""",
            """{"id":"sl","type":"SELECTABLE_LIST","children":[]}""",
            """{"id":"sr","type":"SELECTABLE_ROW","dataKey":"sr","selectGroup":"g","children":[]}""",
            """{"id":"t","type":"TEXT","data":"Hello","style":{"fontSize":27,"bold":true},"children":[]}""",
            """{"id":"tb","type":"TEXT","data":"","dataKey":"name","children":[]}""",
            """{"id":"b","type":"BUTTON","data":"Go","action":{"toast":"hi"},"children":[]}""",
            """{"id":"img","type":"IMAGE","data":"https://example.test/a.png","children":[]}""",
            """{"id":"edit","type":"EDIT_TEXT","data":"","label":"Name","validation":{"required":true,"minLength":2,"maxLength":30,"pattern":"[a-z]+","min":1,"max":10,"message":"nope"},"children":[]}""",
            """{"id":"sig","type":"SIGNATURE","children":[]}""",
            """{"id":"div","type":"DIVIDER","children":[]}""",
            """{"id":"check","type":"CHECKBOX","data":"false","label":"Agree","children":[]}""",
            """{"id":"sw","type":"SWITCH","data":"true","label":"News","children":[]}""",
            """{"id":"slider","type":"SLIDER","data":"0.0:10.0:3.0:0.5","label":"Qty","children":[]}""",
            """{"id":"dd","type":"DROPDOWN","data":"Berlin","options":["Berlin","Köln"],"applyToSelection":"sel","children":[]}""",
            """{"id":"date","type":"DATE","data":"2026-12-28","children":[]}""",
            """{"id":"date-empty","type":"DATE","data":"","children":[]}""",
            """{"id":"prog","type":"PROGRESS","data":"0.65","children":[]}""",
            """{"id":"badge","type":"BADGE","data":"NEW","children":[]}""",
            """{"id":"chart","type":"CHART","data":"Mon=4.0;Tue=7.5","label":"line","children":[]}""",
            """{"id":"qr","type":"QR_CODE","data":"101/010/101","children":[]}""",
            """{"id":"map","type":"MAP_TRAIL","data":"52.52,13.405;48.85,2.35","children":[]}""",
            """{"id":"cap","type":"IMAGE_CAPTURE","data":"Take photo","action":{"request":{"id":"camera","capability":"CAMERA","parameters":{},"resultKey":"cap"}},"children":[]}""",
            """{"id":"sp","type":"SPACER","data":"","style":{"height":12},"children":[]}""",
            """{"id":"grid","type":"GRID","data":"2:3:4","children":[{"id":"cell","type":"TEXT","data":"x"}]}""",
            """{"id":"swiper","type":"IMAGE_SWIPER","dataKey":"swiper","label":"Media","children":[{"id":"i1","type":"IMAGE","data":"https://example.test/1.png"}]}""",
            """{"id":"chips","type":"CHIP_GROUP","data":"A","dataKey":"chips","label":"Version","options":["A","B"],"children":[]}""",
            """{"id":"radio","type":"RADIO_GROUP","data":"S","dataKey":"radio","label":"Size","options":["S","M"],"children":[]}""",
            """{"id":"table","type":"TABLE","data":{"columns":[{"key":"name","title":"Name","kind":"text"},{"key":"active","title":"Active","kind":"switch"}],"rows":[{"id":"r1","cells":{"name":"Chair","active":"true"}}],"selectionKey":"sel"},"children":[]}""",
            """{"id":"island","type":"ISLAND","data":"Loading…","label":"Retry","islandRoute":"island/demo","children":[]}""",
            """{"id":"zoom","type":"IMAGE_VIEWER","data":"https://example.test/big.png","children":[]}""",
            """{"id":"board","type":"DRAGGABLE","children":[]}""",
            """{"id":"custom","type":"CUSTOM","data":"rating","children":[]}""",
            """{"id":"page","type":"VERTICAL","title":"Page","refreshSeconds":60,"cacheSeconds":300,"live":"/events/notifications","visibleWhen":"show","visibleEquals":"1","children":[]}""",
        )
        components.forEach { assertValid(SduiSchemaDocument.PAGE, it) }
    }

    @Test
    fun `page schema accepts rich dialogs and bottom sheets`() {
        assertValid(
            SduiSchemaDocument.PAGE,
            """{
              "id": "p", "type": "VERTICAL", "children": [
                {"id": "b", "type": "BUTTON", "data": "Edit", "action": {
                  "payload": {"a": 1, "b": true},
                  "dialog": {
                    "title": "Edit?", "message": "Really?", "confirmText": "Yes", "cancelText": "No",
                    "confirm": {"navigate": "next", "keys": ["a", "b"]},
                    "content": {"id": "d", "type": "VERTICAL", "children": [
                      {"id": "q", "type": "EDIT_TEXT", "data": "", "label": "Name"}
                    ]}
                  },
                  "bottomSheet": {"title": "Filter", "message": "Pick", "confirmText": "Apply", "confirm": {"toast": "ok"}}
                }}
              ]
            }""",
        )
        assertValid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Scan","action":{"request":{"id":"barcode_scanner","capability":"BARCODE_SCANNER","resultKey":"code"}}}""",
        )
        assertValid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Download","action":{"download":"content/revenue/export","click":"x","select":"y"}}""",
        )
    }

    // ------------------------------------------------------------ page schema: rejections

    @Test
    fun `page schema rejects malformed components`() {
        assertInvalid(SduiSchemaDocument.PAGE, """{"type":"TEXT","data":"x"}""", "id")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"","type":"TEXT","data":"x"}""", "id")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"NOPE","data":"x"}""", "type")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"TEXT","data":"x","futureField":true}""", "futureField")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"TEXT"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"TEXT","data":"   "}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"TEXT","data":7}""", "data")
        assertValid(SduiSchemaDocument.PAGE, """{"id":"x","type":"TEXT","data":"","dataKey":"k"}""")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"VERTICAL","children":[{"id":"bad","type":"TEXT"}]}""", "children", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"x","type":"VERTICAL","children":{}}""", "children")
    }

    @Test
    fun `page schema rejects malformed actions and capability requests`() {
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"b","type":"BUTTON","data":"Go"}""", "action")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"b","type":"BUTTON","data":"Go","action":{}}""", "action")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"b","type":"BUTTON","data":"Go","action":{"keys":["a"]}}""", "action")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"b","type":"BUTTON","data":"Go","action":{"navigate":7}}""", "navigate")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"b","type":"BUTTON","data":" ","action":{"toast":"x"}}""", "data")
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Go","action":{"request":{"id":"camera","capability":"CAMERA"}}}""",
            "resultKey",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Go","action":{"request":{"id":"nfc","capability":"CAMERA","resultKey":"x"}}}""",
            "id",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Go","action":{"request":{"id":"nfc","capability":"NOPE","resultKey":"x"}}}""",
            "capability",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Go","action":{"dialog":{"message":"no title"}}}""",
            "title",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"b","type":"BUTTON","data":"Go","action":{"bottomSheet":{}}}""",
            "bottomSheet",
        )
    }

    @Test
    fun `page schema rejects malformed component data`() {
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"i","type":"IMAGE","data":"ftp://x"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"i","type":"IMAGE","data":"relative.png"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"i","type":"IMAGE_VIEWER","data":"/local.png"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"s","type":"SLIDER","data":"1:2"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"s","type":"SLIDER","data":"a:b:c"}""", "data")
        assertValid(SduiSchemaDocument.PAGE, """{"id":"s","type":"SLIDER","data":"0.0:10.0:3.0"}""")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"d","type":"DROPDOWN","data":""}""", "options")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"d","type":"DROPDOWN","data":"","options":[]}""", "options")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"d","type":"DROPDOWN","data":"","options":["a","a"]}""", "options")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"c","type":"CHECKBOX","data":"yes"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"p","type":"PROGRESS","data":"1.5"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"c","type":"CHART","data":"Mon=-1"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"c","type":"CHART","data":"Mon=1","label":"donut"}""", "label")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"q","type":"QR_CODE","data":"10a/010"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"m","type":"MAP_TRAIL","data":"1,2;3"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"dt","type":"DATE","data":"28.12.2026"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"b","type":"BADGE","data":"  "}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"cu","type":"CUSTOM","data":""}""", "data")
    }

    @Test
    fun `page schema rejects malformed composite components`() {
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"c","type":"IMAGE_CAPTURE","data":"Photo","action":{"toast":"x"}}""",
            "request",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"c","type":"IMAGE_CAPTURE","data":"Photo","action":{"request":{"id":"camera","capability":"NFC","resultKey":"c"}}}""",
            "capability",
        )
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"g","type":"GRID","data":"7:3:4","children":[{"id":"t","type":"TEXT","data":"x"}]}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"g","type":"GRID","data":"2:3:4","children":[]}""", "children")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"s","type":"IMAGE_SWIPER","children":[{"id":"i","type":"IMAGE","data":"https://x/1.png"}]}""", "dataKey")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"s","type":"IMAGE_SWIPER","dataKey":"s","children":[]}""", "children")
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"s","type":"IMAGE_SWIPER","dataKey":"s","children":[{"id":"t","type":"TEXT","data":"no"}]}""",
            "type",
        )
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"ch","type":"CHIP_GROUP","data":"A","options":["A"]}""", "dataKey")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"r","type":"RADIO_GROUP","data":"A","options":["A"]}""", "dataKey")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"i","type":"ISLAND","data":"Loading"}""", "islandRoute")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"r","type":"SELECTABLE_ROW","dataKey":"r"}""", "selectGroup")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TABLE"}""", "data")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TABLE","data":{"columns":[],"rows":[]}}""", "columns")
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"t","type":"TABLE","data":{"columns":[{"key":"a","title":"A","kind":"radio"}],"rows":[]}}""",
            "kind",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"t","type":"TABLE","data":{"columns":[{"key":"a","title":"A"}],"rows":[{"id":"r","cells":{"a":1}}]}}""",
            "cells",
        )
    }

    @Test
    fun `page schema rejects malformed styles, validation and page metadata`() {
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"width":0}}""", "width")
        assertValid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"width":-1,"height":-1}}""")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"width":-2}}""", "width")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"padding":[1,2,3]}}""", "padding")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"padding":[1,-2]}}""", "padding")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"fontSize":100}}""", "fontSize")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"weight":0}}""", "weight")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"corner":-1}}""", "corner")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"t","type":"TEXT","data":"x","style":{"unknown":true}}""", "unknown")
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"t","type":"EDIT_TEXT","data":"","validation":{"minLength":-1}}""",
            "minLength",
        )
        assertInvalid(
            SduiSchemaDocument.PAGE,
            """{"id":"t","type":"EDIT_TEXT","data":"","validation":{"unknown":true}}""",
            "unknown",
        )
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"p","type":"VERTICAL","refreshSeconds":0}""", "refreshSeconds")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"p","type":"VERTICAL","live":"events/x"}""", "live")
        assertInvalid(SduiSchemaDocument.PAGE, """{"id":"p","type":"VERTICAL","children":[],"data":{}}""", "data")
    }

    // ------------------------------------------------------------ theme schema

    private val themeColors =
        """"primary":"#112233","onPrimary":"#FFFFFF","secondary":"#625B71","tertiary":"#7D5260","background":"#FFFBFE","onBackground":"#1C1B1F","surface":"#FFFBFE","onSurface":"#1C1B1F","error":"#B3261E","onError":"#FFFFFF""""

    private fun theme(light: String = themeColors, dark: String = themeColors, extra: String = "") =
        """{"name":"Test","light":{$light},"dark":{$dark}$extra}"""

    @Test
    fun `theme schema validates the bundled theme and a minimal theme`() {
        val bundled = javaClass.classLoader.getResourceAsStream("theme.json")!!.bufferedReader().use { it.readText() }
        assertValid(SduiSchemaDocument.THEME, bundled)
        assertValid(SduiSchemaDocument.THEME, theme())
    }

    @Test
    fun `theme schema rejects invalid values`() {
        assertValid(SduiSchemaDocument.THEME, theme(extra = ""","fontScale":1.25,"displayMode":"fullscreen""""))
        assertInvalid(
            SduiSchemaDocument.THEME,
            theme(light = themeColors.replace("#112233", "112233")),
            "light",
            "primary",
        )
        assertInvalid(
            SduiSchemaDocument.THEME,
            theme(dark = themeColors.replace(""""error":"#B3261E",""", "")),
            "dark",
            "error",
        )
        assertInvalid(SduiSchemaDocument.THEME, theme(extra = ""","fontScale":2.5"""), "fontScale")
        assertInvalid(SduiSchemaDocument.THEME, theme(extra = ""","displayMode":"kiosk""""), "displayMode")
        assertInvalid(SduiSchemaDocument.THEME, theme(extra = ""","unknown":true"""), "unknown")
        assertInvalid(SduiSchemaDocument.THEME, """{"light":{$themeColors}}""", "dark")
    }

    // ------------------------------------------------------------ API payload schemas

    @Test
    fun `API payload schemas accept real payloads and reject wrong shapes`() {
        assertValid(SduiSchemaDocument.ERROR, """{"errorCode":500,"message":"boom"}""")
        assertValid(SduiSchemaDocument.ERROR, """{"errorCode":401,"message":"no","requestId":"req-1"}""")
        assertInvalid(SduiSchemaDocument.ERROR, """{"message":"boom"}""", "errorCode")
        assertInvalid(SduiSchemaDocument.ERROR, """{"errorCode":500,"message":"boom","extra":1}""", "extra")

        assertValid(SduiSchemaDocument.LOGIN, """{"username":"admin","password":"admin"}""")
        assertInvalid(SduiSchemaDocument.LOGIN, """{"username":"admin"}""", "password")
        assertInvalid(SduiSchemaDocument.LOGIN, """{"username":"a","password":"b","remember":true}""", "remember")

        assertValid(SduiSchemaDocument.ROUTE_TOKEN, """{"token":"jwt","validUntil":123456789,"routes":["a","b"]}""")
        assertInvalid(SduiSchemaDocument.ROUTE_TOKEN, """{"token":"jwt","validUntil":1}""", "routes")
        assertInvalid(SduiSchemaDocument.ROUTE_TOKEN, """{"token":"","validUntil":1,"routes":[]}""", "token")
        assertInvalid(SduiSchemaDocument.ROUTE_TOKEN, """{"token":"j","validUntil":1,"routes":["a","a"]}""", "routes")

        assertValid(SduiSchemaDocument.TOKEN, """{"token":"jwt","roles":["admin"],"validUntil":123456789}""")
        assertInvalid(SduiSchemaDocument.TOKEN, """{"token":"jwt","roles":[]}""", "validUntil")

        assertValid(SduiSchemaDocument.HEALTH, """{"status":"ok","instance":"i-1","server":"2026.12.2","api":3}""")
        assertInvalid(SduiSchemaDocument.HEALTH, """{"status":"down","instance":"i","server":"s","api":3}""", "status")
        assertInvalid(SduiSchemaDocument.HEALTH, """{"status":"ok","instance":"i","server":"s","api":0}""", "api")

        assertValid(SduiSchemaDocument.VERSION, """{"server":"2026.12.2","api":3,"minClient":3}""")
        assertInvalid(SduiSchemaDocument.VERSION, """{"server":"2026.12.2","api":3}""", "minClient")

        assertValid(
            SduiSchemaDocument.VERSION_MISMATCH,
            """{"serverVersion":"2026.12.2","serverApi":3,"clientApi":2,"message":"update the app","requestId":"r"}""",
        )
        assertInvalid(
            SduiSchemaDocument.VERSION_MISMATCH,
            """{"serverVersion":"2026.12.2","serverApi":3,"clientApi":2}""",
            "message",
        )

        assertValid(SduiSchemaDocument.USER_PROFILE, """{"id":"user-1"}""")
        assertInvalid(SduiSchemaDocument.USER_PROFILE, """{"id":""}""", "id")

        assertValid(SduiSchemaDocument.NOTIFICATION, """{"id":"n1","title":"T","body":"B","createdAt":"now"}""")
        assertInvalid(SduiSchemaDocument.NOTIFICATION, """{"id":"n1","title":"T","body":"B"}""", "createdAt")

        assertValid(
            SduiSchemaDocument.WAREHOUSE_EVENT,
            """{"warehouse":"Main","type":"picked","orderId":"p1","message":"done"}""",
        )
        assertInvalid(SduiSchemaDocument.WAREHOUSE_EVENT, """{"warehouse":"Main","type":"picked"}""", "orderId")
    }
}
