package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.plugins.SduiVersion
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Deep stateful journeys for the furniture apps: revenue, inventory,
 * customers, production, purchasing and service - driven over HTTP exactly
 * like a client would, asserting the returned page reflects every change.
 */
class OperationsFlowsE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content) +
            children.orEmpty().flatMap { it.texts() }).filter { it.isNotBlank() }

    private fun AppComponent.all(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.all() }

    private suspend fun io.ktor.client.HttpClient.content(
        route: String,
        body: String? = null,
        viewport: String? = null,
    ): AppComponent =
        kotlinx.serialization.json.Json.decodeFromString(
            get("/content/$route") {
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
                if (viewport != null) header(SduiVersion.VIEWPORT_HEADER, viewport)
            }.bodyAsText(),
        )

    // --- Revenue ---

    @Test
    fun `revenue status filters show only matching invoices`() = testApplication {
        application { module(deps) }

        val open = client.content("revenue", """{"status":"OPEN"}""")
        assertTrue(open.texts().any { it.startsWith("INV-2402") })
        assertTrue(open.texts().none { it.startsWith("INV-2401") }, open.texts().toString())

        val overdue = client.content("revenue", """{"status":"OVERDUE"}""")
        assertTrue(overdue.texts().any { it.startsWith("INV-2403") })
        assertTrue(overdue.texts().none { it.startsWith("INV-2402") })

        val paid = client.content("revenue", """{"status":"PAID"}""")
        assertTrue(paid.texts().any { it.startsWith("INV-2401") })
        assertTrue(paid.texts().any { it.startsWith("INV-2404") })
        assertTrue(paid.texts().none { it.startsWith("INV-2405") })

        val nonsense = client.content("revenue", """{"status":"XYZ"}""")
        assertTrue(nonsense.texts().any { it.contains("No invoices match") }, nonsense.texts().toString())
        assertTrue(nonsense.texts().none { it.startsWith("INV-") })

        val all = client.content("revenue", """{"status":"ALL"}""")
        assertTrue(all.texts().any { it.startsWith("INV-2402") })
        assertTrue(all.texts().any { it.startsWith("INV-2403") })
    }

    @Test
    fun `revenue page shows kpis department breakdown and overdue warning`() = testApplication {
        application { module(deps) }

        val page = client.content("revenue")
        assertTrue(page.texts().contains("Revenue"))
        assertTrue(page.texts().any { it.contains("invoices paid") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("Overdue payments") })
        assertTrue(page.texts().any { it.startsWith("Sleeping:") }, page.texts().toString())
        assertTrue(page.all().any { it.type == ComponentType.CHART })
    }

    @Test
    fun `sending a reminder flags the invoice and notifies`() = testApplication {
        application { module(deps) }

        val page = client.content("revenue/invoice", """{"id":"INV-2405","remind":"1"}""")
        assertTrue(page.texts().any { it.contains("Reminder sent") }, page.texts().toString())

        val inbox = client.content("notifications")
        assertTrue(inbox.texts().any { it.contains("Reminder sent") }, inbox.texts().toString())
    }

    @Test
    fun `invoice detail shows lines from the seeded invoice`() = testApplication {
        application { module(deps) }

        val page = client.content("revenue/invoice", """{"id":"INV-2402"}""")
        assertTrue(page.texts().any { it.contains("Lennart 3-seater sofa") })
        assertTrue(page.texts().any { it.contains("Delivery + assembly") })
        assertTrue(page.texts().any { it.contains("Open") })
        assertTrue(page.texts().any { it.contains("2026-12-26") }) // due label
    }

    // --- Inventory ---

    @Test
    fun `inventory search and low-stock filter narrow the list`() = testApplication {
        application { module(deps) }

        val search = client.content("inventory", """{"inv-query":"lamp"}""")
        assertTrue(search.texts().any { it.contains("Halo arc floor lamp") })
        assertTrue(search.texts().none { it.contains("Lennart 3-seater sofa") }, search.texts().toString())

        val bySku = client.content("inventory", """{"inv-query":"desk-flex"}""")
        assertTrue(bySku.texts().any { it.contains("Flex height-adjustable desk") })

        val miss = client.content("inventory", """{"inv-query":"zzz-nothing"}""")
        assertTrue(miss.texts().any { it.contains("No articles match") })

        val low = client.content("inventory", """{"low":"1"}""")
        // lamp-halo: 2 on hand, reorder level 4 -> low; chair-form 48/10 -> not low
        assertTrue(low.texts().any { it.contains("Halo arc floor lamp") }, low.texts().toString())
        assertTrue(low.texts().none { it.contains("Form dining chair") })
    }

    @Test
    fun `reserve and release move the reserved counter and log movements`() = testApplication {
        application { module(deps) }

        val reserved = client.content("inventory/item", """{"sku":"sofa-lennart","reserve":"1"}""")
        assertTrue(reserved.texts().any { it.contains("RESERVE") }, reserved.texts().toString())

        val released = client.content("inventory/item", """{"sku":"sofa-lennart","release":"1"}""")
        assertTrue(released.texts().any { it.contains("RELEASE") }, released.texts().toString())

        // releasing again cannot go below zero and still renders
        client.content("inventory/item", """{"sku":"sofa-lennart","release":"1"}""")
        val again = client.content("inventory/item", """{"sku":"sofa-lennart"}""")
        assertTrue(again.texts().any { it.contains("sofa-lennart") })
    }

    @Test
    fun `transfer moves stock to the other warehouse`() = testApplication {
        application { module(deps) }

        val page = client.content(
            "inventory/item",
            """{"sku":"chair-form","transfer":"1","transfer-to":"WH-1","transfer-qty":"2.0"}""",
        )
        assertTrue(page.texts().any { it.contains("WH-1") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("TRANSFER") })

        val list = client.content("inventory", """{"inv-query":"chair-form"}""")
        assertTrue(list.texts().any { it.contains("WH-1") && it.contains("B-02-1") }, list.texts().toString())
    }

    @Test
    fun `inventory detail shows counters reorder level and low warning`() = testApplication {
        application { module(deps) }

        val page = client.content("inventory/item", """{"sku":"lamp-halo"}""")
        assertTrue(page.texts().any { it.contains("Available") })
        assertTrue(page.texts().any { it.contains("Below reorder level") || it.contains("reorder") }, page.texts().toString())
        assertTrue(page.all().any { it.type == ComponentType.SLIDER && it.id == "transfer-qty" })
        assertTrue(page.all().any { it.type == ComponentType.DROPDOWN && it.id == "transfer-to" })
    }

    // --- Customers ---

    @Test
    fun `customer search matches city phone and email`() = testApplication {
        application { module(deps) }

        val byCity = client.content("customers", """{"customer-query":"Köpenick"}""")
        assertTrue(byCity.texts().any { it.contains("Hotel Seewinkel") })
        assertTrue(byCity.texts().none { it.contains("Familie Berger") }, byCity.texts().toString())

        val byPhone = client.content("customers", """{"customer-query":"555010"}""")
        assertTrue(byPhone.texts().any { it.contains("Büro Klarheit") })

        val byEmail = client.content("customers", """{"customer-query":"morgenrot"}""")
        assertTrue(byEmail.texts().any { it.contains("Café Morgenrot") })

        val miss = client.content("customers", """{"customer-query":"nobody"}""")
        assertTrue(miss.texts().any { it.contains("No customers match") })
    }

    @Test
    fun `editing a customer persists the new contact details`() = testApplication {
        application { module(deps) }

        val saved = client.content(
            "customers/detail",
            """{"id":"C-2","save":"1","cust-email":"neu@klarheit.example","cust-phone":"+49 1","cust-address":"Ring 9","cust-city":"Kempten"}""",
        )
        assertTrue(saved.texts().any { it.contains("neu@klarheit.example") }, saved.texts().toString())

        val reopened = client.content("customers/detail", """{"id":"C-2"}""")
        assertTrue(reopened.texts().any { it.contains("neu@klarheit.example") })
        assertTrue(reopened.texts().any { it.contains("Kempten") })
    }

    @Test
    fun `customer detail lists invoices deliveries and notes`() = testApplication {
        application { module(deps) }

        val page = client.content("customers/detail", """{"id":"C-1"}""")
        assertTrue(page.texts().any { it.contains("Familie Berger") })
        assertTrue(page.texts().any { it.contains("INV-2402") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("INV-2405") })
        assertTrue(page.texts().any { it.contains("D-1001") })
        assertTrue(page.texts().any { it.contains("Prefers oak") })

        val noted = client.content(
            "customers/detail",
            """{"id":"C-1","addNote":"1","cust-note":"Gate code 4711"}""",
        )
        assertTrue(noted.texts().any { it.contains("Gate code 4711") }, noted.texts().toString())
    }

    @Test
    fun `creating a customer outside checkout adds them to the list`() = testApplication {
        application { module(deps) }

        val page = client.content(
            "customers",
            """{"create":"1","new-name":"Praxis Weber","new-email":"w@example.de","new-phone":"1","new-address":"Allee 2","new-city":"Ulm"}""",
        )
        assertTrue(page.texts().any { it.contains("Praxis Weber") }, page.texts().toString())

        val detail = client.content("customers/detail", """{"id":"C-6"}""")
        assertTrue(detail.texts().any { it.contains("Praxis Weber") })
        assertTrue(detail.texts().any { it.contains("No invoices yet") })
    }

    // --- Production ---

    @Test
    fun `production list shows pipeline chart stages and progress`() = testApplication {
        application { module(deps) }

        val page = client.content("production")
        assertTrue(page.texts().any { it.contains("Kitchen Alpen Oak") })
        assertTrue(page.texts().any { it.contains("Assembly") })
        assertTrue(page.texts().any { it.contains("orders in progress") }, page.texts().toString())
        assertTrue(page.all().count { it.type == ComponentType.PROGRESS } >= 4)
        assertTrue(page.all().any { it.type == ComponentType.CHART })
    }

    @Test
    fun `assigning a work order shows the assignee`() = testApplication {
        application { module(deps) }

        val page = client.content("production/detail", """{"id":"WO-504","assign":"1","wo-assignee":"Bilal Demir"}""")
        assertTrue(page.texts().any { it.contains("Bilal Demir") }, page.texts().toString())

        val detail = client.content("production/detail", """{"id":"WO-504"}""")
        assertTrue(detail.texts().any { it.contains("Bilal Demir") })
    }

    @Test
    fun `reporting a workshop issue notifies the inbox`() = testApplication {
        application { module(deps) }

        client.content(
            "production/detail",
            """{"id":"WO-501","issue":"1","wo-issue":"Veneer cracked at the edge"}""",
        )
        val inbox = client.content("notifications")
        assertTrue(inbox.texts().any { it.contains("Workshop issue") }, inbox.texts().toString())
        assertTrue(inbox.texts().any { it.contains("Veneer cracked") })
    }

    @Test
    fun `work order detail shows all stages with the current one marked`() = testApplication {
        application { module(deps) }

        val page = client.content("production/detail", """{"id":"WO-501"}""") // ASSEMBLY
        assertTrue(page.texts().any { it.contains("Oak veneer ×6") })
        assertTrue(page.texts().any { it.startsWith("▶") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("Marta Klein") })
    }

    // --- Purchasing ---

    @Test
    fun `purchasing list shows suppliers lead times and order progress`() = testApplication {
        application { module(deps) }

        val page = client.content("purchasing")
        assertTrue(page.texts().any { it.contains("Holzwerk Süd") })
        assertTrue(page.texts().any { it.contains("10 days lead time") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("PO-102") })
        assertTrue(page.texts().any { it.contains("Partially received") })
        assertTrue(page.all().any { it.type == ComponentType.PROGRESS })
    }

    @Test
    fun `receiving the remainder completes the order and hides the receipt form`() = testApplication {
        application { module(deps) }

        val page = client.content("purchasing/detail", """{"id":"PO-102","receive":"1","receive-qty":"99"}""")
        assertTrue(page.texts().any { it.contains("10/10") }, page.texts().toString())
        assertTrue(page.texts().any { it.contains("Received") })
        assertTrue(page.all().none { it.type == ComponentType.SLIDER }, "no receipt slider once fully received")

        val received = client.content("purchasing/detail", """{"id":"PO-101"}""")
        assertTrue(received.texts().any { it.contains("40/40") })
        assertTrue(received.all().none { it.id == "receive-qty" })
    }

    // --- Service ---

    @Test
    fun `service journey schedule then start then complete books the part`() = testApplication {
        application { module(deps) }

        val scheduled = client.content(
            "service/detail",
            """{"id":"ST-501","schedule":"1","svc-date":"2026-12-20","svc-tech":"Jonas Weber"}""",
        )
        assertTrue(scheduled.texts().any { it.contains("Scheduled") }, scheduled.texts().toString())
        assertTrue(scheduled.texts().any { it.contains("Jonas Weber") })

        val started = client.content("service/detail", """{"id":"ST-501","start":"1"}""")
        assertTrue(started.texts().any { it.contains("In progress") }, started.texts().toString())

        val done = client.content("service/detail", """{"id":"ST-501","complete":"1"}""")
        assertTrue(done.texts().any { it.contains("Completed") }, done.texts().toString())

        val item = client.content("inventory/item", """{"sku":"hinge-softclose"}""")
        assertTrue(item.texts().any { it.contains("SERVICE") }, item.texts().toString())
    }

    @Test
    fun `service list shows every ticket with its status`() = testApplication {
        application { module(deps) }

        val page = client.content("service")
        assertTrue(page.texts().any { it.contains("Wardrobe door alignment") })
        assertTrue(page.texts().any { it.contains("Desk motor warranty") })
        assertTrue(page.texts().any { it.contains("tickets open") }, page.texts().toString())
    }

    // --- Missing entities render friendly not-found pages, never errors ---

    @Test
    fun `unknown ids render not-found pages`() = testApplication {
        application { module(deps) }

        val cases = mapOf(
            "pos/product" to ("""{"id":"nope"}""" to "Article not found."),
            "revenue/invoice" to ("""{"id":"INV-0000"}""" to "Invoice not found."),
            "inventory/item" to ("""{"sku":"nope"}""" to "Article not found in inventory."),
            "customers/detail" to ("""{"id":"C-99"}""" to "Customer not found."),
            "production/detail" to ("""{"id":"WO-99"}""" to "Work order not found."),
            "purchasing/detail" to ("""{"id":"PO-99"}""" to "Purchase order not found."),
            "service/detail" to ("""{"id":"ST-99"}""" to "Service ticket not found."),
            "delivery/detail" to ("""{"id":"D-99"}""" to "Delivery not found."),
        )
        cases.forEach { (route, pair) ->
            val page = client.content(route, pair.first)
            assertTrue(page.texts().any { it.contains(pair.second) }, "$route -> ${page.texts()}")
        }

        // and without any id at all
        assertTrue(client.content("revenue/invoice").texts().any { it.contains("Invoice not found.") })
        assertTrue(client.content("customers/detail").texts().any { it.contains("Customer not found.") })
        assertTrue(client.content("delivery/detail").texts().any { it.contains("Delivery not found.") })
    }

    // --- Responsive layout ---

    @Test
    fun `delivery detail goes two-pane on wide viewports`() = testApplication {
        application { module(deps) }

        val compact = client.content("delivery/detail", """{"id":"D-1001"}""")
        val medium = client.content("delivery/detail", """{"id":"D-1001"}""", viewport = "medium")
        val expanded = client.content("delivery/detail", """{"id":"D-1001"}""", viewport = "expanded")

        fun AppComponent.twoPaneRows(): Int = all().count { node ->
            node.type == ComponentType.HORIZONTAL &&
                node.children?.size == 2 &&
                node.children.all { it.type == ComponentType.VERTICAL }
        }

        assertEquals(0, compact.twoPaneRows(), "phones keep the stacked layout")
        assertEquals(1, medium.twoPaneRows(), "tablets get the side-by-side layout")
        assertEquals(1, expanded.twoPaneRows(), "desktop gets the side-by-side layout")

        // Restructuring must not change the content itself.
        assertEquals(compact.texts().toSet(), expanded.texts().toSet())
        assertFalse(compact.texts().isEmpty())
    }
}
