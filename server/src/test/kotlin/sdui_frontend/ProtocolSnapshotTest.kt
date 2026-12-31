package sdui_frontend

import org.junit.jupiter.api.Test
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.pages.SDUI_APPS
import sdui_frontend.pages.appsFor
import sdui_frontend.pages.capabilitiesPage
import sdui_frontend.pages.galleryPage
import sdui_frontend.pages.imagesPage
import sdui_frontend.pages.indexPage
import sdui_frontend.plugins.ServerInfo
import sdui_frontend.plugins.pageJson
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.ui.component.AppComponent
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contract snapshots of the wire protocol: the exact JSON the client parses.
 * Regenerate intentionally after protocol changes with:
 *   SDUI_UPDATE_SNAPSHOTS=true ./gradlew test --tests "*ProtocolSnapshot*"
 * and review the diff before committing.
 */
class ProtocolSnapshotTest {

    private val pretty = kotlinx.serialization.json.Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private fun canonical(component: AppComponent): String {
        val raw = pageJson.encodeToString(AppComponent.serializer(), component)
        return pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), pretty.parseToJsonElement(raw))
    }

    @Test
    fun `protocol snapshots match`() {
        val en = Messages.forLanguage(Language.EN)
        val pages = linkedMapOf(
            "index" to indexPage(
                messages = en,
                apps = appsFor(setOf("admin")),
                username = "admin",
                info = ServerInfo("2026.12.2", 3, "2026-12-13 00:00 UTC", "1h", "2026-12-13 00:00 UTC", true),
            ),
            "images" to imagesPage(en),
            "capabilities" to capabilitiesPage(en),
            "gallery" to galleryPage(en),
        )
        assertEquals(SDUI_APPS.size, 18, "snapshot covers every registered app route")

        val dir = File("src/test/resources/protocol")
        val update = System.getenv("SDUI_UPDATE_SNAPSHOTS") == "true" ||
            System.getProperty("sdui.updateSnapshots") == "true"
        pages.forEach { (name, page) ->
            val file = dir.resolve("$name.json")
            val actual = canonical(page)
            val schemaErrors = SduiSchemaDocument.PAGE.validate(actual)
            assertTrue(schemaErrors.isEmpty(), "Protocol snapshot '$name' violates schema/sdui-page.schema.json: $schemaErrors")
            if (update) {
                file.parentFile.mkdirs()
                file.writeText(actual + "\n")
            } else {
                assertEquals(
                    file.readText().trim(),
                    actual,
                    "Protocol snapshot '$name' changed - regenerate with SDUI_UPDATE_SNAPSHOTS=true and review the diff.",
                )
            }
        }
    }
}
