package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every content route must answer with a working page tree, and the core
 * shop/delivery/warehouse/inhouse journeys must produce the UI that reflects
 * each state change - this is the contract every client platform renders.
 */
class AllPagesE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull((data as? kotlinx.serialization.json.JsonPrimitive)?.content) +
            children.orEmpty().flatMap { it.texts() }).filter { it.isNotBlank() }

    private fun AppComponent.all(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.all() }

    private fun AppComponent.types(): List<ComponentType> = all().map { it.type }

    private fun AppComponent.inputKeys(): List<String> = all()
        .filter {
            it.type in setOf(
                ComponentType.EDIT_TEXT, ComponentType.SIGNATURE, ComponentType.CHECKBOX,
                ComponentType.SWITCH, ComponentType.SLIDER, ComponentType.DROPDOWN,
                ComponentType.DATE, ComponentType.IMAGE_CAPTURE,
            )
        }
        .map { it.dataKey ?: it.id }

    private fun AppComponent.capabilities(): List<Capability> = all()
        .mapNotNull { it.action?.request?.capability }
        .plus(all().mapNotNull { it.action?.dialog?.confirm?.request?.capability })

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
    fun `app pages carry their configured client cache seconds`() = testApplication {
        application { module(deps) }

        // posapp configures a minute of page cache; routes without an app keep the default.
        assertEquals(60, client.content("pos").cacheSeconds)
        assertEquals(null, client.content("index").cacheSeconds)
        // A page's own declaration wins over the app policy.
        assertEquals(300, client.content("gallery").cacheSeconds)
    }

    @Test
    fun `every list and landing route answers 200 with a non-empty page`() = testApplication {
        application { module(deps) }

        val routes = listOf(
            "index", "images", "capabilities", "gallery", "contract", "contract/list",
            "notifications", "pos", "delivery", "inhouse", "warehouse", "warehouse/receive",
            "revenue", "inventory", "customers", "production", "purchasing", "service",
            "swt", "swt/plant",
        )
        routes.forEach { route ->
            val response = client.get("/content/$route")
            assertEquals(HttpStatusCode.OK, response.status, "route $route")
            val page = kotlinx.serialization.json.Json.decodeFromString<AppComponent>(response.bodyAsText())
            assertTrue(page.texts().isNotEmpty(), "route $route has visible text")
        }
    }

    @Test
    fun `legacy basics pages still answer with their roots`() = testApplication {
        application { module(deps) }

        assertEquals(
            ComponentType.VERTICAL,
            client.content("a").type,
        )
        // The "Layout basics" page is a real demo now: it explains the primitives and links the gallery.
        val basics = client.content("b")
        assertTrue(basics.texts().any { it.contains("Layout basics") }, basics.texts().toString())
        assertTrue(basics.types().containsAll(setOf(ComponentType.GRID, ComponentType.SCROLL_HORIZONTAL)))
        assertTrue(client.content("c").texts().any { it.contains("CCC") })
        assertTrue(client.content("d").types().contains(ComponentType.IMAGE))
        // page e echoes the received page data back under the abTpuT key
        val echoed = client.content("e", """{"abTpuT":"hello-echo"}""")
        assertTrue(echoed.texts().any { it.contains("hello-echo") }, echoed.texts().toString())
    }

    @Test
    fun `images page only shows http images`() = testApplication {
        application { module(deps) }

        val page = client.content("images")
        val images = page.all().filter { it.type == ComponentType.IMAGE }

        assertTrue(images.size >= 3)
        assertTrue(images.all { it.data?.jsonPrimitive?.content?.startsWith("http") == true })
    }

    @Test
    fun `capabilities page offers every hardware capability`() = testApplication {
        application { module(deps) }

        val offered = client.content("capabilities").capabilities().toSet()

        assertEquals(Capability.entries.toSet(), offered)
    }

    @Test
    fun `gallery page carries metadata and every widget family`() = testApplication {
        application { module(deps) }

        val page = client.content("gallery")

        // The page header names the page and the top bar carries the same title.
        assertEquals("Component gallery", page.title)
        assertEquals(60, page.refreshSeconds)
        assertEquals(300, page.cacheSeconds)
        val types = page.types().toSet()
        val expected = setOf(
            ComponentType.EDIT_TEXT, ComponentType.CHECKBOX, ComponentType.SWITCH,
            ComponentType.DROPDOWN, ComponentType.SLIDER, ComponentType.DATE,
            ComponentType.PROGRESS, ComponentType.CHART, ComponentType.QR_CODE,
            ComponentType.MAP_TRAIL, ComponentType.IMAGE_CAPTURE, ComponentType.BADGE,
            ComponentType.SPACER, ComponentType.GRID, ComponentType.CHIP_GROUP,
            ComponentType.IMAGE_SWIPER, ComponentType.SIGNATURE, ComponentType.SCROLL_HORIZONTAL,
        )
        assertTrue(types.containsAll(expected), "missing widget families: ${expected - types}")
        assertTrue(
            page.inputKeys().containsAll(
                listOf("gallery-name", "gallery-agree", "gallery-city", "gallery-signature"),
            ),
            page.inputKeys().toString(),
        )
    }

    @Test
    fun `contract page has a signature canvas and the agreements list renders`() = testApplication {
        application { module(deps) }

        val contract = client.content("contract")
        assertTrue(contract.types().contains(ComponentType.SIGNATURE))
        assertTrue(contract.inputKeys().contains("signature"))

        val agreements = client.content("contract/list")
        assertTrue(agreements.texts().any { it.contains("Familie Berger") })
        assertTrue(agreements.texts().any { it.contains("Signed") })
        assertTrue(agreements.texts().any { it.contains("Waiting for signature") })
        assertTrue(agreements.texts().any { it.contains("Sign now") })
    }

    @Test
    fun `pos lists every furniture article with number, filter and service section`() = testApplication {
        application { module(deps) }

        val shop = client.content("pos")
        val texts = shop.texts()
        assertTrue(texts.any { it.contains("5766/00") }, texts.toString())
        assertTrue(texts.any { it.contains("9020/03") })
        assertTrue(texts.any { it.contains("Living") }) // room filter chips
        assertTrue(texts.any { it.contains("Dining") })
        assertTrue(texts.any { it.contains("Bookable services") })
        assertTrue(texts.any { it.contains("Delivery + assembly") })
        assertTrue(texts.any { it.contains("SVC-01") })

        val living = client.content("pos", """{"room":"Living"}""")
        assertTrue(living.texts().any { it.contains("5766/00") })
        assertTrue(living.texts().none { it.contains("2104/10") }, living.texts().toString())
    }

    @Test
    fun `product detail carries finish dropdown quantity slider and stock`() = testApplication {
        application { module(deps) }

        val detail = client.content("pos/product", """{"id":"table-aura"}""")
        assertTrue(detail.texts().any { it.contains("2104/10") })
        assertTrue(detail.texts().any { it.contains("200 × 90 cm") })
        val inputs = detail.inputKeys()
        assertTrue(inputs.contains("finish"), inputs.toString())
        assertTrue(inputs.contains("qty"), inputs.toString())
        val dropdown = detail.all().first { it.type == ComponentType.DROPDOWN }
        assertTrue(dropdown.options.orEmpty().contains("Walnut"))
    }

    @Test
    fun `cart merges quantities keeps variants and removes lines`() = testApplication {
        application { module(deps) }

        client.content("pos/cart", """{"add":"chair-form"}""")
        val merged = client.content("pos/cart", """{"add":"chair-form","qty":"2"}""")
        assertTrue(merged.texts().any { it.startsWith("Form dining chair x3") }, merged.texts().toString())

        val variant = client.content("pos/cart", """{"add":"chair-form","finish":"Walnut"}""")
        assertTrue(variant.texts().any { it.startsWith("Form dining chair x1") })
        assertTrue(variant.texts().contains("Walnut"), variant.texts().toString())

        val removed = client.content("pos/cart", """{"remove":"chair-form"}""")
        assertTrue(removed.texts().contains("Your cart is empty."), removed.texts().toString())
    }

    @Test
    fun `unknown discount code applies nothing and known code is case insensitive`() = testApplication {
        application { module(deps) }

        client.content("pos/cart", """{"add":"chair-form"}""")
        val unknown = client.content("pos/cart", """{"discount-code":"NOPE"}""")
        assertTrue(unknown.texts().none { it.contains("discount applied") }, unknown.texts().toString())

        val known = client.content("pos/cart", """{"discount-code":"  berger10  "}""")
        // routing passes the raw value through; the mock normalizes case/space
        assertTrue(
            known.texts().any { it.contains("discount applied") } ||
                known.texts().any { it.contains("Rabatt") },
            known.texts().toString(),
        )
    }

    @Test
    fun `checkout shows the right payment details per method`() = testApplication {
        application { module(deps) }
        client.content("pos/cart", """{"add":"chair-form"}""")

        val cash = client.content("pos/checkout", """{"payment":"on-delivery"}""")
        assertTrue(cash.inputKeys().contains("given"), cash.inputKeys().toString())
        assertTrue(
            cash.all().any { it.label?.contains("Given amount") == true },
            cash.all().map { it.label }.toString(),
        )

        val invoice = client.content("pos/checkout", """{"payment":"invoice"}""")
        assertTrue(invoice.texts().any { it.contains("30 days") }, invoice.texts().toString())
        assertTrue(invoice.texts().any { it.contains("due in 30 days") || it.contains("within 30 days") })

        val prepaid = client.content("pos/checkout", """{"payment":"prepaid"}""")
        assertTrue(prepaid.texts().any { it.contains("IBAN DE89") }, prepaid.texts().toString())

        val card = client.content("pos/checkout", """{"payment":"card"}""")
        assertTrue(card.texts().any { it.contains("VR Payme") }, card.texts().toString())
        assertTrue(card.capabilities().contains(Capability.PAYMENT), card.capabilities().toString())
    }

    @Test
    fun `cash order with given amount shows the change due`() = testApplication {
        application { module(deps) }
        client.content("pos/cart", """{"add":"chair-form"}""")

        val order = client.content("pos/order", """{"payment":"on-delivery","given":"200"}""")

        val change = order.texts().first { it.contains("change due") }
        assertTrue(change.contains("71"), change)
        assertTrue(order.texts().any { it.contains("Payment on delivery") })
    }

    @Test
    fun `prepaid order creates a paid invoice in revenue`() = testApplication {
        application { module(deps) }
        client.content("pos/cart", """{"add":"lamp-halo"}""")

        val order = client.content("pos/order", """{"payment":"prepaid","customer":"C-3"}""")
        assertTrue(order.texts().any { it.contains("transfer") && it.contains("order number") }, order.texts().toString())

        val invoice = client.content("revenue/invoice", """{"id":"INV-2407"}""")
        assertTrue(invoice.texts().any { it.contains("Hotel Seewinkel") })
        assertTrue(invoice.texts().any { it.contains("paid in full") }, invoice.texts().toString())
    }

    @Test
    fun `delivery detail walks open to on-the-way to delivered with proof section`() = testApplication {
        application { module(deps) }

        val open = client.content("delivery/detail", """{"id":"D-1001"}""")
        assertTrue(open.texts().any { it.contains("Lennart 3-seater sofa (5766/00)") })
        assertTrue(open.texts().any { it.contains("Includes assembly") })
        assertTrue(open.types().contains(ComponentType.MAP_TRAIL))
        assertTrue(open.types().none { it == ComponentType.IMAGE_CAPTURE }, "proof only while on the way")

        val onTheWay = client.content("delivery/detail", """{"id":"D-1001","advance":"1"}""")
        assertTrue(onTheWay.texts().any { it.contains("On the way") })
        assertTrue(onTheWay.types().contains(ComponentType.IMAGE_CAPTURE))
        assertTrue(onTheWay.types().contains(ComponentType.SIGNATURE))
        assertTrue(onTheWay.inputKeys().containsAll(listOf("delivery-photo", "delivery-signature", "delivery-issue")))

        val reported = client.content(
            "delivery/detail",
            """{"id":"D-1001","issue":"1","delivery-issue":"Scratch on the armrest"}""",
        )
        assertTrue(reported.texts().any { it.contains("On the way") })
        val inbox = client.content("notifications")
        assertTrue(inbox.texts().any { it.contains("Delivery issue") }, inbox.texts().toString())
        assertTrue(inbox.texts().any { it.contains("Scratch on the armrest") })

        val delivered = client.content("delivery/detail", """{"id":"D-1001","advance":"1"}""")
        assertTrue(delivered.texts().any { it.contains("Delivered and signed off") }, delivered.texts().toString())
        assertTrue(delivered.types().none { it == ComponentType.IMAGE_CAPTURE })
    }

    @Test
    fun `inhouse adds a task through the form route`() = testApplication {
        application { module(deps) }

        val page = client.content(
            "inhouse",
            """{"add":"1","task-title":"Water the showroom plants","task-assignee":"E-2","task-due":"Fri"}""",
        )

        assertTrue(page.texts().any { it.contains("Water the showroom plants") }, page.texts().toString())
        assertTrue(page.all().any { it.type == ComponentType.DROPDOWN && it.options.orEmpty().contains("E-2") })
        val titleInput = page.all().first { it.id == "task-title" }
        assertEquals(true, titleInput.validation?.required)
        assertEquals(3, titleInput.validation?.minLength)
    }

    @Test
    fun `warehouse picking create claim and wrong scan surface in the UI`() = testApplication {
        application { module(deps) }

        val created = client.content("warehouse", """{"create":"1"}""")
        val orderLine = created.texts().first { it.contains("SKU-") && it.contains("@") }
        val orderId = orderLine.substringBefore(":")
        assertTrue(created.texts().any { it.contains("Waiting to be picked up") }, created.texts().toString())

        val claimed = client.content("warehouse", """{"claim":"$orderId"}""")
        assertTrue(claimed.texts().any { it.contains("Picked up") }, claimed.texts().toString())
        assertTrue(claimed.capabilities().contains(Capability.BARCODE_SCANNER))
        // The code is scanned (or typed) into a real field, not a read-only line.
        assertTrue(claimed.inputKeys().contains("scan"), claimed.inputKeys().toString())

        val wrongScan = client.content("warehouse", """{"complete":"$orderId","scan":"WRONG-CODE"}""")
        assertTrue(wrongScan.texts().any { it.contains("does not match") }, wrongScan.texts().toString())

        val otherWarehouse = client.content("warehouse", """{"warehouse":"WH-2"}""")
        assertTrue(otherWarehouse.texts().any { it.contains("WH-2") })
        assertTrue(otherWarehouse.texts().none { it.startsWith(orderId) })
    }

    @Test
    fun `warehouse pallet and storage error states render`() = testApplication {
        application { module(deps) }

        val receive = client.content("warehouse/receive")
        assertTrue(receive.inputKeys().containsAll(listOf("sku", "quantity")))

        val noQuantity = client.content("warehouse/pallet", """{"sku":"chair-form"}""")
        assertTrue(noQuantity.texts().any { it.contains("valid article and quantity") })

        val unknownPallet = client.content("warehouse/storage", """{"pallet":"P-999","stellplatz":"A-01-1"}""")
        assertTrue(unknownPallet.texts().any { it.contains("Unknown pallet") }, unknownPallet.texts().toString())

        val noPallet = client.content("warehouse/storage", """{"stellplatz":"A-01-1"}""")
        assertTrue(noPallet.texts().any { it.contains("Unknown pallet") })
    }

    @Test
    fun `notifications clear empties the inbox page`() = testApplication {
        application { module(deps) }

        val seeded = client.content("notifications")
        assertTrue(seeded.texts().any { it.contains("N-") } || seeded.texts().size > 3, seeded.texts().toString())

        val cleared = client.content("notifications/clear")
        assertTrue(cleared.texts().any { it.contains("No notifications yet") }, cleared.texts().toString())
    }

    @Test
    fun `warehouse page is live and notifications page is live`() = testApplication {
        application { module(deps) }

        assertEquals("/events/warehouse?warehouse=WH-1", client.content("warehouse").live)
        assertEquals("/events/warehouse?warehouse=WH-2", client.content("warehouse", """{"warehouse":"WH-2"}""").live)
        assertEquals("/events/notifications", client.content("notifications").live)
    }
}
