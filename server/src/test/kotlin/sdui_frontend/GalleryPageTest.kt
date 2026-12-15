package sdui_frontend

import org.junit.jupiter.api.Test
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.pages.galleryPage
import sdui_frontend.plugins.pageJson
import sdui_frontend.ui.component.AppComponent
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GalleryPageTest {

    @Test
    fun gallerySerializesNewComponentsAndMetadata() {
        val page = galleryPage(Messages.forLanguage(Language.EN))
        val json = pageJson.encodeToString(AppComponent.serializer(), page)
        listOf(
            "CHECKBOX", "SWITCH", "SLIDER", "DROPDOWN", "DATE", "PROGRESS", "BADGE",
            "CHART", "QR_CODE", "MAP_TRAIL", "IMAGE_CAPTURE", "SPACER", "CHIP_GROUP",
            "IMAGE_SWIPER", "SIGNATURE", "SCROLL_HORIZONTAL",
            "\"refreshSeconds\":60", "\"cacheSeconds\":300", "gallery-agree",
        ).forEach { needle -> assertTrue(needle in json, "missing $needle in gallery JSON") }
        assertNull(page.live)
    }
}
