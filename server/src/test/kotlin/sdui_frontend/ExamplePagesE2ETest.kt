package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExamplePagesE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content) +
            children.orEmpty().flatMap { it.texts() }).filter { it.isNotBlank() }

    @Test
    fun `index links to the examples`() = testApplication {
        application { module(deps) }
        val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/index").bodyAsText())

        assertEquals(ComponentType.SCROLL_VERTICAL, page.type)
        assertTrue(page.children.orEmpty().size >= 5)
    }

    @Test
    fun `pages are localized via accept-language`() = testApplication {
        application { module(deps) }

        val english = kotlinx.serialization.json.Json
            .decodeFromString<AppComponent>(client.get("/content/index").bodyAsText()).texts()
        val german = kotlinx.serialization.json.Json
            .decodeFromString<AppComponent>(
                client.get("/content/index") { header(HttpHeaders.AcceptLanguage, "de-DE,de;q=0.9") }.bodyAsText(),
            ).texts()

        assertTrue(english.contains("SDUI - Server-driven UI"))
        assertTrue(english.contains("Every screen is described by the server."))
        assertTrue(german.contains("Jeder Bildschirm wird vom Server beschrieben."))
        assertTrue(english.any { it.startsWith("Server running since") })
        assertTrue(german.any { it.startsWith("Server läuft seit") })
    }

    @Test
    fun `unsupported language falls back to english`() = testApplication {
        application { module(deps) }
        val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/index") { header(HttpHeaders.AcceptLanguage, "fr-FR") }.bodyAsText(),
        )

        assertTrue(page.texts().contains("SDUI - Server-driven UI"))
    }

    @Test
    fun `images page offers several images`() = testApplication {
        application { module(deps) }
        val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/images").bodyAsText())

        fun AppComponent.images(): List<AppComponent> =
            (if (type == ComponentType.IMAGE) listOf(this) else emptyList()) + children.orEmpty().flatMap { it.images() }

        assertTrue(page.images().size >= 3)
    }

    @Test
    fun `meter articles show their unit and keep fractional cart quantities`() = testApplication {
        application { module(deps) }

        val shop = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/pos").bodyAsText())
        assertTrue(shop.texts().any { it.contains("Nord linen fabric") }, shop.texts().toString())
        assertTrue(shop.texts().any { it.contains("/ m") }, shop.texts().toString())

        val detail = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/pos/product") {
                contentType(ContentType.Application.Json)
                setBody("""{"id":"fabric-nord"}""")
            }.bodyAsText(),
        )
        // The quantity slider snaps to 10 cm steps for cut-to-length goods.
        fun AppComponent.nodes(): List<AppComponent> =
            listOf(this) + children.orEmpty().flatMap { it.nodes() }
        val slider = detail.nodes().first { it.type == ComponentType.SLIDER }
        val sliderData = (slider.data as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
        assertTrue(sliderData.endsWith(":0.1"), sliderData)

        val cart = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/pos/cart") {
                contentType(ContentType.Application.Json)
                setBody("""{"add":"fabric-nord","qty":"2.5"}""")
            }.bodyAsText(),
        )
        assertTrue(cart.texts().any { it.contains("Nord linen fabric x2,5 m") }, cart.texts().toString())
        // 2.5 m at 34,90 €/m = 87,25 € (rendered with the platform's decimal separator).
        assertTrue(cart.texts().any { it.contains("87.25") || it.contains("87,25") }, cart.texts().toString())
    }

    @Test
    fun `pos adds products to the cart and places an order`() = testApplication {
        application { module(deps) }

        val shop = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/pos").bodyAsText())
        assertTrue(shop.texts().contains("Shop"))

        val cart = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/pos/cart") {
                contentType(ContentType.Application.Json)
                setBody("""{"add":"sofa-lennart"}""")
            }.bodyAsText(),
        )
        assertTrue(cart.texts().any { it.startsWith("Lennart 3-seater sofa x1") })
        assertTrue(cart.texts().any { it.startsWith("Total") })

        val order = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/pos/order") {
                contentType(ContentType.Application.Json)
                setBody("""{"payment":"on-delivery"}""")
            }.bodyAsText(),
        )
        assertTrue(order.texts().any { it.contains("Payment on delivery") })

        val emptyCart = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/pos/cart").bodyAsText())
        assertTrue(emptyCart.texts().contains("Your cart is empty."))
    }

    @Test
    fun `delivery app advances a delivery`() = testApplication {
        application { module(deps) }

        val open = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/delivery").bodyAsText())
        assertTrue(open.texts().any { it.startsWith("D-1001") })

        val advanced = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/delivery") {
                contentType(ContentType.Application.Json)
                setBody("""{"advance":"D-1001"}""")
            }.bodyAsText(),
        )
        val index = advanced.texts().indexOfFirst { it.startsWith("D-1001") }
        assertEquals("On the way", advanced.texts()[index + 2])
    }

    @Test
    fun `inhouse app lists the team and completes tasks`() = testApplication {
        application { module(deps) }

        val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/inhouse").bodyAsText())
        assertTrue(page.texts().any { it.contains("Anna Mayer") })
        assertTrue(page.texts().contains("[ ] Polish the showroom oak table - E-3"))

        val done = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/inhouse") {
                contentType(ContentType.Application.Json)
                setBody("""{"done":"T-1"}""")
            }.bodyAsText(),
        )
        assertTrue(done.texts().contains("[x] Polish the showroom oak table - E-3"))
    }

    @Test
    fun `warehouse books goods on a pallet and stores it`() = testApplication {
        application { module(deps) }

        val pallet = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse/pallet") {
                contentType(ContentType.Application.Json)
                setBody("""{"sku":"WIDGET-1","quantity":"5"}""")
            }.bodyAsText(),
        )
        val palletId = pallet.texts().first { it.startsWith("Pallet ") }.substringAfter("Pallet ").substringBefore(":")
        assertTrue(pallet.texts().any { it.contains("WIDGET-1") })

        val stored = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse/storage") {
                contentType(ContentType.Application.Json)
                setBody("""{"pallet":"$palletId","stellplatz":"A-01-1"}""")
            }.bodyAsText(),
        )
        assertTrue(stored.texts().any { it.contains("A-01-1") && it.contains("1/2") })

        val overview = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/warehouse").bodyAsText())
        assertTrue(overview.texts().any { it == "WIDGET-1: 5" })
    }

    @Test
    fun `warehouse rejects a full storage location`() = testApplication {
        application { module(deps) }

        suspend fun book(quantity: String, location: String): AppComponent {
            val pallet = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
                client.get("/content/warehouse/pallet") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"sku":"SKU-$quantity","quantity":"$quantity"}""")
                }.bodyAsText(),
            )
            val id = pallet.texts().first { it.startsWith("Pallet ") }.substringAfter("Pallet ").substringBefore(":")
            return kotlinx.serialization.json.Json.decodeFromString(
                client.get("/content/warehouse/storage") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"pallet":"$id","stellplatz":"$location"}""")
                }.bodyAsText(),
            )
        }

        // B-02-1 has capacity 1
        assertTrue(book("1", "B-02-1").texts().any { it.contains("B-02-1") && it.contains("1/1") })
        val overflow = book("1", "B-02-1")
        assertTrue(overflow.texts().any { it.contains("B-02-1 is full") })
    }

    @Test
    fun `warehouse rejects invalid input`() = testApplication {
        application { module(deps) }
        val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/warehouse/pallet") {
                contentType(ContentType.Application.Json)
                setBody("""{"sku":"","quantity":"0"}""")
            }.bodyAsText(),
        )

        assertTrue(page.texts().contains("Please enter a valid article and quantity."))
    }

    @Test
    fun `capability result endpoint echoes page data`() = testApplication {
        application { module(deps) }
        val response = client.post("/capability-result") {
            contentType(ContentType.Application.Json)
            setBody("""{"capability-nfc":"tag"}""")
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("tag"))
    }
}
