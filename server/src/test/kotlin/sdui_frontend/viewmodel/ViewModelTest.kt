package sdui_frontend.viewmodel

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test
import sdui_frontend.backend.BackendApi
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.InvoiceStatus
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.RevenueSummary
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.pages.posView
import sdui_frontend.domain.ContactSummary
import sdui_frontend.pages.revenueView
import sdui_frontend.plugins.ServerInfo
import sdui_frontend.plugins.pageJson
import sdui_frontend.ui.component.AppComponent
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The backend MVVM layer, tested without HTTP: ViewModels turn typed input
 * into UiState (intents included), and Views render a UiState - even a
 * hand-built one with no backend behind it.
 */
class ViewModelTest {

    private val messages: Messages = Messages.forLanguage(Language.EN)
    private fun context(username: String? = null) = PageContext(messages, username = username)

    @Test
    fun `InfoCenterViewModel batches contact summaries`() = runBlocking {
        val api = MockBackendApi()
        var singles = 0
        var batches = 0
        val counting = object : BackendApi by api {
            override suspend fun contactSummary(customerId: String): ContactSummary {
                singles++
                return api.contactSummary(customerId)
            }

            override suspend fun contactSummaries(customerIds: List<String>): List<ContactSummary> {
                batches++
                return api.contactSummaries(customerIds)
            }
        }
        val state = InfoCenterViewModel(counting).uiState(PageInput.Empty, context())
        assertTrue(state.customers.isNotEmpty())
        assertEquals(0, singles)
        assertEquals(1, batches)
        assertEquals(api.contactSummaries(api.customers().map { it.id }).sortedByDescending { it.openTotalCents }, state.customers)
    }

    @Test
    fun `WarehouseViewModel reads warehouse names once`() = runBlocking {
        val api = MockBackendApi()
        var nameCalls = 0
        val counting = object : BackendApi by api {
            override suspend fun warehouseNames(): List<String> {
                nameCalls++
                return api.warehouseNames()
            }
        }
        val state = WarehouseViewModel(counting).uiState(PageInput.Empty, context())
        assertEquals(1, nameCalls)
        assertEquals(state.warehouse, state.warehouses.first())
    }

    // --- POS stack ---

    @Test
    fun `PosViewModel filters by room and separates services`() = runBlocking {
        val api = MockBackendApi()
        val all = PosViewModel(api).uiState(PageInput.Empty, context())
        assertTrue(all.products.isNotEmpty())
        assertTrue(all.services.all { it.kind == "service" })
        assertEquals(0.0, all.cartSize)

        val living = PosViewModel(api).uiState(PageInput.of("room" to "Living"), context())
        assertTrue(living.products.all { it.department == "Living" })
        assertTrue(living.products.none { it.id == "chair-form" })
    }

    @Test
    fun `PosViewModel batches inventory reads and keeps the same stock map`() = runBlocking {
        val api = MockBackendApi()
        var itemCalls = 0
        var listCalls = 0
        val counting = object : BackendApi by api {
            override suspend fun inventoryItem(sku: String): InventoryItem? {
                itemCalls++
                return api.inventoryItem(sku)
            }

            override suspend fun inventoryItems(): List<InventoryItem> {
                listCalls++
                return api.inventoryItems()
            }
        }
        val state = PosViewModel(counting).uiState(PageInput.Empty, context())
        assertEquals(0, itemCalls)
        assertEquals(1, listCalls)
        assertTrue(state.products.isNotEmpty())
        for (product in state.products) {
            assertEquals(api.inventoryItem(product.id), state.stockById[product.id], "stock of ${product.id}")
        }
    }

    @Test
    fun `PosViewModel searches articles and services by text`() = runBlocking {
        val api = MockBackendApi()

        val byName = PosViewModel(api).uiState(PageInput.of("pos-query" to "sofa"), context())
        assertEquals(listOf("sofa-lennart"), byName.products.map { it.id })
        assertEquals("sofa", byName.query)

        // Case-insensitive, also matches details ("linen" is in the fabric's name).
        val byText = PosViewModel(api).uiState(PageInput.of("pos-query" to "LINEN"), context())
        assertTrue(byText.products.any { it.id == "fabric-nord" })

        val none = PosViewModel(api).uiState(PageInput.of("pos-query" to "zzz"), context())
        assertTrue(none.products.isEmpty() && none.services.isEmpty())

        // Room filter and search combine.
        val combined = PosViewModel(api).uiState(PageInput.of("room" to "Living", "pos-query" to "sofa"), context())
        assertEquals(listOf("sofa-lennart"), combined.products.map { it.id })
    }

    @Test
    fun `ProductDetailViewModel provides swiper images and versions with current first`() = runBlocking {
        val state = ProductDetailViewModel(MockBackendApi())
            .uiState(PageInput.of("id" to "sofa-lennart"), context())
        assertEquals("5766/00", state.product?.articleNo)
        assertEquals(3, state.images.size)
        assertTrue(state.images.first().contains("sofa-lennart-1"))
        assertEquals(3, state.versions.size)
        assertEquals("5766/00 · Rev. C", state.versions.first())

        val missing = ProductDetailViewModel(MockBackendApi())
            .uiState(PageInput.of("id" to "nope"), context())
        assertEquals(null, missing.product)
        assertTrue(missing.images.isEmpty() && missing.versions.isEmpty())
    }

    @Test
    fun `CartViewModel runs add and discount intents and totals the cart`() = runBlocking {
        val api = MockBackendApi()
        val state = CartViewModel(api).uiState(
            PageInput.of("add" to "chair-form", "qty" to "2.0", "finish" to "Walnut", "discount-code" to "BERGER10"),
            context(),
        )
        assertEquals(1, state.lines.size)
        assertEquals(2.0, state.lines.single().quantity)
        assertEquals("Walnut", state.lines.single().variant)
        assertEquals(10, state.appliedPercent)
        assertEquals(2 * 12_900, state.subtotalCents)
        assertEquals(2 * 12_900 / 10, state.discountCents)
        assertEquals(state.subtotalCents - state.discountCents, state.totalCents)
    }

    @Test
    fun `CheckoutViewModel resolves customer and discount`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("chair-form", 1.0)
        api.applyDiscount("WILLKOMMEN5")
        val state = CheckoutViewModel(api).uiState(
            PageInput.of("payment" to "invoice", "customer" to "C-1"),
            context(),
        )
        assertEquals("invoice", state.payment)
        assertEquals("Familie Berger", state.customer?.name)
        assertEquals(5, state.discountPercent)
        assertEquals(12_900 - 12_900 * 5 / 100, state.totalCents)
    }

    @Test
    fun `OrderViewModel checks out and computes the change`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("chair-form", 1.0)
        val state = OrderViewModel(api).uiState(
            PageInput.of("payment" to "on-delivery", "given" to "200"),
            context(),
        )
        assertTrue(state.order.id.startsWith("O-"))
        assertEquals(12_900, state.order.totalCents)
        assertEquals(20_000, state.givenCents)
        assertEquals(20_000 - 12_900, state.changeCents)
    }

    // --- Revenue / inventory ---

    @Test
    fun `RevenueViewModel filters invoices by status`() = runBlocking {
        val state = RevenueViewModel(MockBackendApi())
            .uiState(PageInput.of("status" to "OPEN"), context())
        assertTrue(state.invoices.isNotEmpty())
        assertTrue(state.invoices.all { it.status == InvoiceStatus.OPEN })
        assertEquals("OPEN", state.statusFilter)
        assertTrue(state.summary.paidCount > 0)
    }

    @Test
    fun `InvoiceDetailViewModel runs the pay intent before loading`() = runBlocking {
        val state = InvoiceDetailViewModel(MockBackendApi()).uiState(
            PageInput(mapOf("id" to JsonPrimitive("INV-2402"), "pay" to JsonPrimitive("1"))),
            context(),
        )
        assertEquals(InvoiceStatus.PAID, state.invoice?.status)
    }

    @Test
    fun `InventoryViewModel filters by search and low stock`() = runBlocking {
        val api = MockBackendApi()
        val lamps = InventoryViewModel(api).uiState(PageInput.of("inv-query" to "lamp"), context())
        assertEquals(listOf("lamp-halo"), lamps.items.map { it.sku })

        val low = InventoryViewModel(api).uiState(PageInput.of("low" to "1"), context())
        assertTrue(low.items.isNotEmpty() && low.items.all { it.low })
        assertTrue(low.lowCount >= low.items.size)
    }

    @Test
    fun `InventoryItemViewModel runs the adjust intent and refetches`() = runBlocking {
        val api = MockBackendApi()
        val before = api.inventoryItem("lamp-halo")!!.onHand
        val state = InventoryItemViewModel(api).uiState(
            PageInput.of("sku" to "lamp-halo", "adjust" to "1", "adj-delta" to "5", "adj-reason" to "found"),
            context(),
        )
        assertEquals(before + 5, state.item?.onHand)
        assertTrue(state.movements.any { it.quantity == 5 })
    }

    // --- Customers ---

    @Test
    fun `CustomersViewModel create in select mode redirects to checkout`() = runBlocking {
        val state = CustomersViewModel(MockBackendApi()).uiState(
            PageInput.of(
                "create" to "1", "select" to "1", "payment" to "invoice",
                "new-name" to "Test Person", "new-email" to "t@example.org",
            ),
            context(),
        )
        val redirect = state as CustomersUiState.RedirectToCheckout
        assertTrue(redirect.customerId.startsWith("C-"))
        assertEquals("invoice", redirect.payment)
    }

    @Test
    fun `CustomersViewModel create without select lists the new customer`() = runBlocking {
        val state = CustomersViewModel(MockBackendApi()).uiState(
            PageInput.of("create" to "1", "new-name" to "List Person"),
            context(),
        )
        val listing = state as CustomersUiState.Listing
        assertTrue(listing.customers.any { it.name == "List Person" })
        assertEquals(false, listing.select)
    }

    @Test
    fun `CustomerDetailViewModel runs the add-note intent`() = runBlocking {
        val state = CustomerDetailViewModel(MockBackendApi()).uiState(
            PageInput.of("id" to "C-1", "addNote" to "1", "cust-note" to "prefers morning"),
            context(),
        )
        assertTrue(state.customer?.notes?.contains("prefers morning") == true)
    }

    // --- Warehouse / delivery / inhouse ---

    @Test
    fun `WarehouseViewModel claims picking orders for the signed-in user`() = runBlocking {
        val api = MockBackendApi()
        val created = WarehouseViewModel(api).uiState(PageInput.of("create" to "1", "warehouse" to "WH-1"), context("demo"))
        val open = created.orders.first { it.status == PickingStatus.OPEN }

        val claimed = WarehouseViewModel(api).uiState(
            PageInput.of("warehouse" to "WH-1", "claim" to open.id),
            context("demo"),
        )
        val order = claimed.orders.first { it.id == open.id }
        assertEquals(PickingStatus.CLAIMED, order.status)
        assertEquals("demo", order.assignee)
        assertEquals("demo", claimed.username)
    }

    @Test
    fun `WarehouseViewModel reports a wrong scan as a notice`() = runBlocking {
        val api = MockBackendApi()
        val created = WarehouseViewModel(api).uiState(PageInput.of("warehouse" to "WH-1"), context("demo"))
        val seeded = created.orders.first()
        val state = WarehouseViewModel(api).uiState(
            PageInput.of("warehouse" to "WH-1", "complete" to seeded.id, "scan" to "WRONG"),
            context("demo"),
        )
        assertTrue(state.notice?.contains("does not match") == true, "notice was: ${state.notice}")
    }

    @Test
    fun `DeliveryDetailViewModel runs the advance intent`() = runBlocking {
        val state = DeliveryDetailViewModel(MockBackendApi()).uiState(
            PageInput.of("id" to "D-1001", "advance" to "1"),
            context(),
        )
        assertEquals(DeliveryStatus.ON_THE_WAY, state.delivery?.status)
    }

    @Test
    fun `InhouseViewModel runs the add-task intent`() = runBlocking {
        val state = InhouseViewModel(MockBackendApi()).uiState(
            PageInput.of("add" to "1", "task-title" to "New task", "task-assignee" to "E-1", "task-due" to "Friday"),
            context(),
        )
        assertTrue(state.tasks.any { it.title == "New task" && it.assignee == "E-1" })
    }

    // --- Homescreen + Views ---

    @Test
    fun `HomeViewModel filters apps by role and license`() {
        val info = ServerInfo("2026.12.2", 3, "2026-12-13 00:00 UTC", "1h", "2026-12-13 00:00 UTC", true)
        val vm = HomeViewModel { info }
        assertEquals(listOf("pos"), vm.uiState(setOf("pos"), setOf("pos"), "pos").apps.map { it.route })
        assertEquals(
            listOf("pos", "revenue"),
            vm.uiState(setOf("pos", "warehouse"), setOf("pos", "revenue"), "pos").apps.map { it.route },
        )
        // Legacy role-only mode (licenses = null): role decides alone.
        assertTrue(vm.uiState(setOf("admin"), null, "admin").apps.size > 10)
    }

    @Test
    fun `Views render hand-built UiState without any backend`() {
        val revenue = revenueView(
            messages,
            RevenueUiState(
                summary = RevenueSummary(100, 200, 300, 400, 0, 1, 2, listOf("Living" to 500)),
                invoices = emptyList(),
                statusFilter = null,
            ),
        )
        val revenueJson = pageJson.encodeToString(AppComponent.serializer(), revenue)
        assertTrue("Living" in revenueJson)

        val pos = posView(
            messages,
            PosUiState(emptyList(), emptyList(), emptyList(), null, null, 0.0, 0, emptyMap()),
        )
        val posJson = pageJson.encodeToString(AppComponent.serializer(), pos)
        assertTrue(posJson.contains("TEXT"))
    }
}
