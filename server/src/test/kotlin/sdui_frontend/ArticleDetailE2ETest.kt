package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The article detail page must carry a photo swiper and the article versions
 * with the current one selected - both are plain wire data every client
 * (Android, desktop, web, iOS) renders from the same JSON.
 */
class ArticleDetailE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.all(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.all() }

    private fun AppComponent.texts(): List<String> =
        all().mapNotNull { it.data?.jsonPrimitive?.content }.filter { it.isNotBlank() }

    private suspend fun io.ktor.client.HttpClient.content(route: String, body: String? = null): AppComponent =
        kotlinx.serialization.json.Json.decodeFromString(
            post("/content/$route") {
                contentType(ContentType.Application.Json)
                if (body != null) setBody(body)
            }.bodyAsText(),
        )

    @Test
    fun `product detail carries a three-photo swiper with a bound page key`() = testApplication {
        application { module(deps) }

        val page = client.content("pos/product", """{"id":"sofa-lennart"}""")
        val swiper = page.all().filter { it.type == ComponentType.IMAGE_SWIPER }

        assertEquals(1, swiper.size, "one photo swiper on the article page")
        val carousel = swiper.single()
        assertEquals("article-image", carousel.dataKey)
        assertEquals("Lennart 3-seater sofa", carousel.label)
        val photos = carousel.children.orEmpty()
        assertEquals(3, photos.size)
        assertTrue(photos.all { it.type == ComponentType.IMAGE })
        assertTrue(photos.mapNotNull { it.data?.jsonPrimitive?.content }.all { it.startsWith("https://") })

        // The swiper images must not leak into the rest of the page tree as
        // raw URLs; only the carousel owns them.
        assertEquals(3, page.all().count { it.type == ComponentType.IMAGE })
    }

    @Test
    fun `article versions are listed with the current revision selected`() = testApplication {
        application { module(deps) }

        val page = client.content("pos/product", """{"id":"sofa-lennart"}""")
        val chips = page.all().filter { it.type == ComponentType.CHIP_GROUP }

        assertEquals(1, chips.size, "one version selector on the article page")
        val versions = chips.single()
        assertEquals("article-version", versions.dataKey)
        assertEquals("5766/00 · Rev. C", versions.data?.jsonPrimitive?.content)
        assertEquals(3, versions.options?.size)
        assertEquals("5766/00 · Rev. C", versions.options?.first())
        assertEquals("5766/10 · Rev. B", versions.options?.get(1))
        assertEquals("5766/20 · Rev. A", versions.options?.get(2))
        assertTrue(versions.options!!.contains(versions.data!!.jsonPrimitive.content))
        assertTrue(page.texts().any { it.contains("Tap a version") })
    }

    @Test
    fun `service articles also get a swiper and version chips`() = testApplication {
        application { module(deps) }

        val page = client.content("pos/product", """{"id":"svc-warranty"}""")
        val swiper = page.all().single { it.type == ComponentType.IMAGE_SWIPER }
        val chips = page.all().single { it.type == ComponentType.CHIP_GROUP }

        assertEquals(3, swiper.children?.size)
        assertEquals(3, chips.options?.size)
        assertTrue(chips.data?.jsonPrimitive?.content?.contains("Rev.") == true)
    }

    @Test
    fun `missing article has no swiper but a friendly not-found page`() = testApplication {
        application { module(deps) }

        val page = client.content("pos/product", """{"id":"nope"}""")
        assertTrue(page.all().none { it.type == ComponentType.IMAGE_SWIPER })
        assertTrue(page.all().none { it.type == ComponentType.CHIP_GROUP })
        assertTrue(page.texts().any { it.contains("Article not found") })
    }

    @Test
    fun `swiper and chip group are structurally identical in both languages`() = testApplication {
        application { module(deps) }

        suspend fun shape(language: String): List<Pair<ComponentType, String?>> {
            val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
                client.post("/content/pos/product") {
                    header(HttpHeaders.AcceptLanguage, language)
                    contentType(ContentType.Application.Json)
                    setBody("""{"id":"table-aura"}""")
                }.bodyAsText(),
            )
            return page.all()
                .filter { it.type in setOf(ComponentType.IMAGE_SWIPER, ComponentType.CHIP_GROUP, ComponentType.IMAGE) }
                .map { it.type to it.dataKey }
        }

        assertEquals(shape("en"), shape("de"))
    }
}
