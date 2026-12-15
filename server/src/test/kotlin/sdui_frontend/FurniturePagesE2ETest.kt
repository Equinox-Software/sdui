package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.component.AppComponent
import kotlin.test.Test
import kotlin.test.assertTrue

/** End-to-end checks for the furniture-company apps on the mock backend. */
class FurniturePagesE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content) +
            children.orEmpty().flatMap { it.texts() }).filter { it.isNotBlank() }

    private suspend fun io.ktor.client.HttpClient.content(route: String, body: String? = null): AppComponent =
        kotlinx.serialization.json.Json.decodeFromString(
            get("/content/$route") {
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }.bodyAsText(),
        )

    @Test
    fun `pos product detail shows article number and finish`() = testApplication {
        application { module(deps) }

        val page = client.content("pos/product", """{"id":"sofa-lennart"}""")

        assertTrue(page.texts().any { it.contains("5766/00") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("Living") })
    }

    @Test
    fun `bookable service article can be added to the cart`() = testApplication {
        application { module(deps) }

        val cart = client.content("pos/cart", """{"add":"svc-delivery-assembly"}""")

        assertTrue(cart.texts().any { it.startsWith("Delivery + assembly") }, cart.texts().toString())
    }

    @Test
    fun `discount code applies and checkout creates an invoice in revenue`() = testApplication {
        application { module(deps) }

        client.content("pos/cart", """{"add":"sofa-lennart"}""")
        val discounted = client.content("pos/cart", """{"discount-code":"BERGER10"}""")
        assertTrue(discounted.texts().any { it.contains("10% discount applied") }, discounted.texts().toString())

        val order = client.content("pos/order", """{"payment":"invoice","customer":"C-1"}""")
        assertTrue(order.texts().any { it.contains("Invoice (30 days)") }, order.texts().toString())
        assertTrue(order.texts().any { it.contains("Familie Berger") })

        val revenue = client.content("revenue")
        assertTrue(revenue.texts().any { it.startsWith("INV-2407") }, revenue.texts().toString())

        val invoice = client.content("revenue/invoice", """{"id":"INV-2407"}""")
        assertTrue(invoice.texts().any { it.contains("Familie Berger") })
        assertTrue(invoice.texts().any { it.contains("Open") })

        val item = client.content("inventory/item", """{"sku":"sofa-lennart"}""")
        assertTrue(item.texts().any { it.contains("SALE") }, item.texts().toString())
    }

    @Test
    fun `recording a payment marks the invoice paid`() = testApplication {
        application { module(deps) }

        val page = client.content("revenue/invoice", """{"id":"INV-2402","pay":"1"}""")

        assertTrue(page.texts().any { it.contains("paid in full") }, page.texts().toString())
    }

    @Test
    fun `stock adjustment is logged as a movement`() = testApplication {
        application { module(deps) }

        val page = client.content(
            "inventory/item",
            """{"sku":"lamp-halo","adjust":"1","adj-delta":"-1","adj-reason":"Counted"}""",
        )

        assertTrue(page.texts().any { it.contains("ADJUSTMENT") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("Counted") })
    }

    @Test
    fun `receiving a purchase order increases the received quantity`() = testApplication {
        application { module(deps) }

        val page = client.content("purchasing/detail", """{"id":"PO-102","receive":"1","receive-qty":"2"}""")

        assertTrue(page.texts().any { it.contains("6/10") }, page.texts().toString())
    }

    @Test
    fun `advancing the last production stage packs the work order`() = testApplication {
        application { module(deps) }

        val page = client.content("production/detail", """{"id":"WO-503","advance":"1"}""")

        assertTrue(page.texts().any { it.contains("Packed - booked into stock") }, page.texts().toString())
    }

    @Test
    fun `completing a service ticket books its parts out of stock`() = testApplication {
        application { module(deps) }

        val page = client.content("service/detail", """{"id":"ST-501","complete":"1"}""")

        assertTrue(page.texts().any { it.contains("parts were booked from stock") }, page.texts().toString())
    }

    @Test
    fun `revenue export downloads invoices as CSV`() = testApplication {
        application { module(deps) }

        val response = client.get("/content/revenue/export")
        val body = response.bodyAsText()

        assertTrue(body.startsWith("invoice,customer,total,status"), body.take(200))
        assertTrue(body.contains("INV-2402"))
    }

    @Test
    fun `creating a customer in select mode lands at checkout with that customer`() = testApplication {
        application { module(deps) }

        val page = client.content(
            "customers",
            """{"create":"1","select":"1","new-name":"Max Muster","new-email":"max@example.de","new-phone":"0123","new-address":"Weg 1","new-city":"Berlin-Mitte"}""",
        )

        assertTrue(page.texts().any { it.contains("Max Muster") }, page.texts().toString())
    }
}
