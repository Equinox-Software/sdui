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

        assertEquals(ComponentType.VERTICAL, page.type)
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

        assertTrue(english.contains("SDUI examples"))
        assertTrue(german.contains("SDUI-Beispiele"))
        assertEquals(english.size, german.size)
    }

    @Test
    fun `unsupported language falls back to english`() = testApplication {
        application { module(deps) }
        val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/index") { header(HttpHeaders.AcceptLanguage, "fr-FR") }.bodyAsText(),
        )

        assertTrue(page.texts().contains("SDUI examples"))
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
    fun `shop adds products to the cart and places an order`() = testApplication {
        application { module(deps) }

        val shop = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/shop").bodyAsText())
        assertTrue(shop.texts().contains("Shop"))

        val cart = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/shop/cart") {
                contentType(ContentType.Application.Json)
                setBody("""{"add":"espresso"}""")
            }.bodyAsText(),
        )
        assertTrue(cart.texts().any { it.startsWith("Espresso x1") })
        assertTrue(cart.texts().any { it.startsWith("Total") })

        val order = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(
            client.get("/content/shop/order") {
                contentType(ContentType.Application.Json)
                setBody("""{"payment":"on-delivery"}""")
            }.bodyAsText(),
        )
        assertTrue(order.texts().any { it.contains("Payment on delivery") })

        val emptyCart = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(client.get("/content/shop/cart").bodyAsText())
        assertTrue(emptyCart.texts().contains("Your cart is empty."))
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
