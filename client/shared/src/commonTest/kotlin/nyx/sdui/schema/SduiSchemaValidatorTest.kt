package nyx.sdui.schema

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SduiSchemaValidatorTest {

    private val themeColors =
        """"primary":"#112233","onPrimary":"#FFFFFF","secondary":"#625B71","tertiary":"#7D5260","background":"#FFFBFE","onBackground":"#1C1B1F","surface":"#FFFBFE","onSurface":"#1C1B1F","error":"#B3261E","onError":"#FFFFFF""""

    private val validTheme =
        """{"name":"Brand","light":{$themeColors},"dark":{$themeColors},"fontScale":1.1,"displayMode":"standalone"}"""

    @Test
    fun `valid page JSON passes the embedded schema`() {
        val page = """
            {
              "id": "root", "type": "VERTICAL", "children": [
                {"id": "title", "type": "TEXT", "data": "Hello"},
                {"id": "go", "type": "BUTTON", "data": "Open", "action": {"navigate": "pos"}},
                {"id": "grid", "type": "GRID", "data": "2:3:4", "children": [
                  {"id": "cell", "type": "BADGE", "data": "NEW"}
                ]},
                {"id": "table", "type": "TABLE", "data": {
                  "columns": [{"key": "name", "title": "Name"}],
                  "rows": [{"id": "r1", "cells": {"name": "Chair"}}]
                }}
              ]
            }
        """.trimIndent()

        assertEquals(emptyList(), SduiSchemaValidator.pageErrors(page))
    }

    @Test
    fun `page schema violations list the offending paths`() {
        val missingData = SduiSchemaValidator.pageErrors("""{"id":"t","type":"TEXT"}""")
        assertTrue(missingData.any { it.contains("data") }, missingData.toString())

        val unknownType = SduiSchemaValidator.pageErrors("""{"id":"x","type":"CAROUSEL"}""")
        assertTrue(unknownType.isNotEmpty())

        val nested = SduiSchemaValidator.pageErrors(
            """{"id":"r","type":"VERTICAL","children":[{"id":"b","type":"BUTTON","data":"Go"}]}""",
        )
        assertTrue(nested.any { it.contains("children") || it.contains("action") }, nested.toString())

        val badStyle = SduiSchemaValidator.pageErrors(
            """{"id":"t","type":"TEXT","data":"x","style":{"width":0}}""",
        )
        assertTrue(badStyle.any { it.contains("width") }, badStyle.toString())
    }

    @Test
    fun `already parsed elements validate without parsing again`() {
        val valid = Json.parseToJsonElement("""{"id":"t","type":"TEXT","data":"hi"}""")
        val invalid = Json.parseToJsonElement("""{"id":"t","type":"TEXT"}""")
        assertEquals(emptyList(), SduiSchemaValidator.validatePage(valid))
        assertTrue(SduiSchemaValidator.validatePage(invalid).isNotEmpty())

        val theme = Json.parseToJsonElement(validTheme)
        assertEquals(emptyList(), SduiSchemaValidator.validateTheme(theme))
        val badTheme = Json.parseToJsonElement(validTheme.replace("standalone", "kiosk"))
        assertTrue(SduiSchemaValidator.validateTheme(badTheme).isNotEmpty())
    }

    @Test
    fun `malformed JSON is reported as one error`() {
        val errors = SduiSchemaValidator.pageErrors("""{"id":""")
        assertEquals(1, errors.size)
        assertTrue(errors.single().startsWith("not valid JSON"), errors.single())
    }

    @Test
    fun `theme JSON is validated against the embedded theme schema`() {
        assertEquals(emptyList(), SduiSchemaValidator.themeErrors(validTheme))

        val badColor = SduiSchemaValidator.themeErrors(validTheme.replace("#112233", "red"))
        assertTrue(badColor.any { it.contains("light") && it.contains("primary") }, badColor.toString())

        val badMode = SduiSchemaValidator.themeErrors(validTheme.replace("standalone", "kiosk"))
        assertTrue(badMode.any { it.contains("displayMode") }, badMode.toString())

        val badScale = SduiSchemaValidator.themeErrors(validTheme.replace("1.1", "9"))
        assertTrue(badScale.any { it.contains("fontScale") }, badScale.toString())
    }
}
