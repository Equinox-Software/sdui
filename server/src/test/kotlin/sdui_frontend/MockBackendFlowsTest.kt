package sdui_frontend

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.InvoiceStatus
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.ProductionStage
import sdui_frontend.domain.PurchaseStatus
import sdui_frontend.domain.ServiceStatus
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Direct state-transition tests for the mock backend behind every page:
 * clamping, idempotence, unknown ids and cross-app effects (checkout ->
 * invoice + stock, receipt -> stock, packing -> stock, service parts).
 */
class MockBackendFlowsTest {

    // --- POS cart & checkout ---

    @Test
    fun `cart merges same variant and separates different variants`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("sofa-lennart", 1.0, "Oak oiled")
        api.addToCart("sofa-lennart", 2.0, "Oak oiled")
        api.addToCart("sofa-lennart", 1.0, "Walnut")
        val cart = api.cart()
        assertEquals(2, cart.size)
        assertEquals(3.0, cart.first { it.variant == "Oak oiled" }.quantity)
        assertEquals(1.0, cart.first { it.variant == "Walnut" }.quantity)
        assertEquals(129_900 * 3, cart.first { it.variant == "Oak oiled" }.subtotalCents)
    }

    @Test
    fun `cart quantities are clamped between 1 and 99 and unknown products ignored`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("chair-form", 0.0)
        assertEquals(1.0, api.cart().single().quantity)
        api.addToCart("chair-form", 500.0)
        assertEquals(99.0, api.cart().single().quantity)
        api.addToCart("does-not-exist", 1.0)
        assertEquals(1, api.cart().size)
    }

    @Test
    fun `meter articles keep fractional quantities and round the subtotal`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("fabric-nord", 2.5)
        api.addToCart("fabric-nord", 0.25)

        val line = api.cart().single()
        assertEquals(sdui_frontend.domain.ProductUnit.METER, line.product.unit)
        assertEquals(2.75, line.quantity, 0.0001)
        assertEquals(kotlin.math.round(3_490 * 2.75).toInt(), line.subtotalCents)

        // Pieces stay whole: 1.6 pieces means 2.
        api.addToCart("chair-form", 1.6)
        assertEquals(2.0, api.cart().first { it.product.id == "chair-form" }.quantity)
    }

    @Test
    fun `removing a product removes all its variants`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("bed-ruh", 1.0, "Bouclé cream")
        api.addToCart("bed-ruh", 1.0, "Stone grey fabric")
        api.addToCart("lamp-halo", 1.0)
        api.removeFromCart("bed-ruh")
        assertEquals(listOf("lamp-halo"), api.cart().map { it.product.id })
    }

    @Test
    fun `discount codes trim case-fold and unknown codes reset to zero`() = runBlocking {
        val api = MockBackendApi()
        assertEquals(10, api.applyDiscount(" berger10 "))
        assertEquals(10, api.cartDiscountPercent())
        assertEquals(0, api.applyDiscount("NOPE"))
        assertEquals(0, api.cartDiscountPercent())
        assertEquals(15, api.applyDiscount("team15"))
    }

    @Test
    fun `checkout with invoice creates open invoice decrements stock and clears discount`() = runBlocking {
        val api = MockBackendApi()
        val before = api.inventoryItem("sofa-lennart")!!.onHand
        api.addToCart("sofa-lennart", 2.0, "Walnut")
        api.applyDiscount("BERGER10")
        val order = api.checkout("invoice", "C-1")

        assertEquals(259_800 - 25_980, order.totalCents)
        assertEquals("invoice", order.payment)
        assertTrue(api.cart().isEmpty())
        assertEquals(0, api.cartDiscountPercent())

        val invoice = api.invoices().first { it.id.startsWith("INV-") && it.customerId == "C-1" && it.issuedDaysAgo == 0 }
        assertEquals(InvoiceStatus.OPEN, invoice.status)
        assertEquals(order.totalCents, invoice.totalCents)
        assertEquals("30 days", invoice.dueLabel)
        assertTrue(invoice.lines.single().name.contains("Walnut"), invoice.lines.toString())

        assertEquals(before - 2, api.inventoryItem("sofa-lennart")!!.onHand)
        assertTrue(api.stockMovements("sofa-lennart").any { it.kind == "SALE" && it.quantity == -2 })
    }

    @Test
    fun `prepaid and card checkouts create paid invoices on-delivery stays open`() = runBlocking {
        val prepaid = MockBackendApi().apply { addToCart("lamp-halo", 1.0); checkout("prepaid", "C-3") }
        assertEquals(InvoiceStatus.PAID, prepaid.invoices().last().status)
        assertEquals("C-3", prepaid.invoices().last().customerId)

        val card = MockBackendApi().apply { addToCart("lamp-halo", 1.0); checkout("card", null) }
        val cardInvoice = card.invoices().last()
        assertEquals(InvoiceStatus.PAID, cardInvoice.status)
        assertEquals("Walk-in customer", cardInvoice.customerName)

        val cash = MockBackendApi().apply { addToCart("lamp-halo", 1.0); checkout("on-delivery", "C-4") }
        assertEquals(InvoiceStatus.OPEN, cash.invoices().last().status)
    }

    @Test
    fun `service articles sell without touching stock movements`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("svc-express", 1.0)
        api.checkout("on-delivery", "C-1")
        val invoice = api.invoices().last()
        assertEquals("Service", invoice.department)
        assertTrue(api.stockMovements("svc-express").isEmpty())
        assertEquals(6, api.inventoryItem("sofa-lennart")!!.onHand)
    }

    @Test
    fun `checkout stock never drops below zero`() = runBlocking {
        val api = MockBackendApi()
        api.addToCart("lamp-halo", 99.0) // only 2 on hand
        api.checkout("on-delivery", "C-1")
        assertEquals(0, api.inventoryItem("lamp-halo")!!.onHand)
    }

    // --- Customers ---

    @Test
    fun `customer search covers name email phone spacing and city`() = runBlocking {
        val api = MockBackendApi()
        assertEquals(listOf("C-2"), api.searchCustomers("klarheit") .map { it.id })
        assertEquals(listOf("C-1"), api.searchCustomers("+49 30 2345").map { it.id })
        assertEquals(listOf("C-1"), api.searchCustomers("+49302345").map { it.id })
        assertEquals(setOf("C-5"), api.searchCustomers("NEUKÖLLN").map { it.id }.toSet())
        assertEquals(5, api.searchCustomers("berlin").size)
        assertTrue(api.searchCustomers("nope").isEmpty())
        assertEquals(5, api.searchCustomers("  ").size)
    }

    @Test
    fun `customer update keeps old values for blank fields and ignores unknown ids`() = runBlocking {
        val api = MockBackendApi()
        val updated = api.updateCustomer("C-1", email = " ", phone = "999", address = "", city = "Ulm")!!
        assertEquals("berger@example.de", updated.email)
        assertEquals("999", updated.phone)
        assertEquals("Ahornweg 4", updated.address)
        assertEquals("Ulm", updated.city)
        assertNull(api.updateCustomer("C-99", "a@b.c", "1", "x", "y"))
    }

    @Test
    fun `customer notes are trimmed capped and blanks ignored`() = runBlocking {
        val api = MockBackendApi()
        api.addCustomerNote("C-1", "  padded  ")
        assertEquals("Prefers oak + stone grey fabrics", api.customer("C-1")!!.notes.first())
        assertTrue(api.customer("C-1")!!.notes.contains("padded"))
        val before = api.customer("C-1")!!.notes.size
        api.addCustomerNote("C-1", "   ")
        assertEquals(before, api.customer("C-1")!!.notes.size)
        api.addCustomerNote("C-1", "x".repeat(500))
        assertEquals(200, api.customer("C-1")!!.notes.last().length)
        assertNull(api.addCustomerNote("C-99", "hi"))
    }

    @Test
    fun `created customers get sequential ids`() = runBlocking {
        val api = MockBackendApi()
        assertEquals("C-6", api.createCustomer("A", "a@b.c", "1", "x", "y").id)
        assertEquals("C-7", api.createCustomer("B", "b@b.c", "2", "x", "y").id)
    }

    // --- Revenue ---

    @Test
    fun `revenue summary windows match the seeded invoices`() = runBlocking {
        val summary = MockBackendApi().revenueSummary()
        assertEquals(154_800, summary.todayCents) // INV-2401 today
        assertEquals(154_800 + 959_200, summary.weekCents) // + INV-2404 (3d)
        assertEquals(154_800 + 959_200 + 38_700 + 149_900, summary.monthCents) // + INV-2406 (8d), INV-2398 (15d)
        assertEquals(214_800 + 84_900, summary.openCents)
        assertEquals(431_400, summary.overdueCents)
        assertEquals(4, summary.paidCount)
        assertEquals(3, summary.openCount)
    }

    @Test
    fun `payment and reminder mutate invoice state and tolerate unknown ids`() = runBlocking {
        val api = MockBackendApi()
        assertNull(api.recordPayment("INV-0000"))
        assertNull(api.sendReminder("INV-0000"))
        assertNull(api.invoice("INV-0000"))

        val reminded = api.sendReminder("INV-2403")!!
        assertTrue(reminded.reminderSent)
        assertEquals(InvoiceStatus.OVERDUE, reminded.status) // reminder does not change status

        val paid = api.recordPayment("INV-2403")!!
        assertEquals(InvoiceStatus.PAID, paid.status)
        assertEquals("paid", paid.dueLabel)
        // paying again is harmless
        assertEquals(InvoiceStatus.PAID, api.recordPayment("INV-2403")!!.status)
    }

    @Test
    fun `csv export has a header one row per invoice and quotes commas`() = runBlocking {
        val api = MockBackendApi()
        val customer = api.createCustomer("Max, Lisa", "m@example.de", "1", "x", "y")
        api.addToCart("lamp-halo", 1.0)
        api.checkout("invoice", customer.id)

        val csv = api.exportInvoicesCsv().trim()
        val lines = csv.lines()
        assertEquals("invoice,customer,total,status,issued,due,department,payment", lines.first())
        assertEquals(api.invoices().size + 1, lines.size)
        assertTrue(csv.contains("\"Max, Lisa\""), csv)
        assertTrue(csv.contains("INV-2402"))
    }

    // --- Inventory ---

    @Test
    fun `stock adjustment clamps at zero and zero delta is a no-op`() = runBlocking {
        val api = MockBackendApi()
        val item = api.inventoryItem("lamp-halo")!!
        val movementsBefore = api.stockMovements("lamp-halo").size
        assertEquals(item.onHand, api.adjustStock("lamp-halo", 0, "count")!!.onHand)
        assertEquals(movementsBefore, api.stockMovements("lamp-halo").size)

        assertEquals(0, api.adjustStock("lamp-halo", -99, "still")!!.onHand)
        assertTrue(api.stockMovements("lamp-halo").any { it.kind == "ADJUSTMENT" && it.quantity == -99 })
        assertNull(api.adjustStock("nope", 1, "x"))
        assertNull(api.inventoryItem("nope"))
    }

    @Test
    fun `reservations cap at on-hand and releases floor at zero`() = runBlocking {
        val api = MockBackendApi()
        val item = api.inventoryItem("lamp-halo")!! // onHand 2, reserved 0
        assertEquals(item.onHand, api.reserveStock("lamp-halo", 99, release = false)!!.reserved)
        assertEquals(0, api.reserveStock("lamp-halo", 99, release = true)!!.reserved)
        assertNull(api.reserveStock("nope", 1, release = false))
    }

    @Test
    fun `transfer clamps to on-hand moves warehouse and logs both sides`() = runBlocking {
        val api = MockBackendApi()
        val item = api.inventoryItem("chair-form")!! // WH-2, onHand 48
        val moved = api.transferStock("chair-form", "WH-1", 999, item.warehouse)!!
        assertEquals("WH-1", moved.warehouse)
        assertEquals(0, moved.onHand)
        val kinds = api.stockMovements("chair-form").map { it.kind }
        assertEquals(2, kinds.count { it == "TRANSFER" })
        // zero quantity is a no-op
        assertEquals(0, api.transferStock("chair-form", "WH-2", 0, "WH-1")!!.onHand)
        assertNull(api.transferStock("nope", "WH-1", 1, "WH-2"))
    }

    @Test
    fun `low stock flag follows the reorder level`() = runBlocking {
        val api = MockBackendApi()
        assertTrue(api.inventoryItem("lamp-halo")!!.low) // 2 available < 4
        assertTrue(api.inventoryItem("hinge-softclose")!!.low) // 14 < 20
        assertEquals(false, api.inventoryItem("chair-form")!!.low) // 42 available >= 10
        api.adjustStock("chair-form", -40, "sale")
        assertTrue(api.inventoryItem("chair-form")!!.low)
    }

    // --- Purchasing ---

    @Test
    fun `goods receipt clamps to the open quantity and updates the status`() = runBlocking {
        val api = MockBackendApi()
        assertEquals(PurchaseStatus.OPEN, api.purchaseOrder("PO-103")!!.status)
        val partial = api.receivePurchaseOrder("PO-103", 50)!!
        assertEquals(PurchaseStatus.PARTIAL, partial.status)
        assertEquals(50, partial.received)
        val done = api.receivePurchaseOrder("PO-103", 999)!!
        assertEquals(200, done.received)
        assertEquals(PurchaseStatus.RECEIVED, done.status)
        assertEquals(14 + 200, api.inventoryItem("hinge-softclose")!!.onHand)
        assertTrue(api.stockMovements("hinge-softclose").any { it.kind == "RECEIPT" })
        assertNull(api.receivePurchaseOrder("PO-99", 1))
        assertNull(api.purchaseOrder("PO-99"))
    }

    // --- Production ---

    @Test
    fun `work order walks every stage packs exactly once into stock`() = runBlocking {
        val api = MockBackendApi()
        val before = api.inventoryItem("desk-flex")!!.onHand
        var order = api.workOrder("WO-504")!!
        assertEquals(ProductionStage.PLANNED, order.stage)
        ProductionStage.entries.drop(1).forEach { stage ->
            order = api.advanceWorkOrder("WO-504")!!
            assertEquals(stage, order.stage)
            assertEquals((stage.ordinal + 1) * 100 / ProductionStage.entries.size, order.progress)
        }
        assertEquals(before + 1, api.inventoryItem("desk-flex")!!.onHand)
        // advancing a packed order stays packed and books nothing more
        assertEquals(ProductionStage.PACKED, api.advanceWorkOrder("WO-504")!!.stage)
        assertEquals(before + 1, api.inventoryItem("desk-flex")!!.onHand)
        assertNull(api.advanceWorkOrder("WO-99"))
    }

    @Test
    fun `work order assign trims and blank issues do not notify`() = runBlocking {
        val api = MockBackendApi()
        assertEquals("Bilal Demir", api.assignWorkOrder("WO-504", "  Bilal Demir ")!!.assignee)
        assertNull(api.assignWorkOrder("WO-99", "x"))
        val before = api.notifications("x").size
        api.reportWorkOrderIssue("WO-501", "   ")
        assertEquals(before, api.notifications("x").size)
        api.reportWorkOrderIssue("WO-501", "saw blade dull")
        assertTrue(api.notifications("x").any { it.body.contains("saw blade dull") })
    }

    // --- Service ---

    @Test
    fun `service lifecycle schedules starts and books every part`() = runBlocking {
        val api = MockBackendApi()
        val hingesBefore = api.inventoryItem("hinge-softclose")!!.onHand // 14

        val scheduled = api.scheduleService("ST-501", "2026-12-20", "Jonas Weber")!!
        assertEquals(ServiceStatus.SCHEDULED, scheduled.status)
        assertEquals("2026-12-20", scheduled.dueLabel)
        assertEquals(ServiceStatus.IN_PROGRESS, api.startService("ST-501")!!.status)

        val done = api.completeService("ST-503")!! // parts: hinge-softclose ×2
        assertEquals(ServiceStatus.DONE, done.status)
        assertEquals(hingesBefore - 2, api.inventoryItem("hinge-softclose")!!.onHand)

        api.completeService("ST-501") // hinge-softclose ×1
        assertEquals(hingesBefore - 3, api.inventoryItem("hinge-softclose")!!.onHand)
        assertTrue(api.stockMovements("hinge-softclose").count { it.kind == "SERVICE" } >= 2)
        assertNull(api.completeService("ST-99"))
        assertNull(api.startService("ST-99"))
        assertNull(api.scheduleService("ST-99", "2026-12-20", "x"))
    }

    @Test
    fun `scheduling with blanks keeps the previous values`() = runBlocking {
        val api = MockBackendApi()
        val ticket = api.scheduleService("ST-502", "", "")!! // already Jonas Weber / 2026-12-17
        assertEquals("Jonas Weber", ticket.technician)
        assertEquals("2026-12-17", ticket.dueLabel)
        assertEquals(ServiceStatus.SCHEDULED, ticket.status)
    }

    // --- Delivery & tasks ---

    @Test
    fun `delivery advances to delivered and then stays put`() = runBlocking {
        val api = MockBackendApi()
        assertEquals(DeliveryStatus.ON_THE_WAY, api.advanceDelivery("D-1001")!!.status)
        assertEquals(DeliveryStatus.DELIVERED, api.advanceDelivery("D-1001")!!.status)
        assertEquals(DeliveryStatus.DELIVERED, api.advanceDelivery("D-1001")!!.status)
        assertNull(api.advanceDelivery("D-99"))
        assertNull(api.deliveryById("D-99"))

        val before = api.notifications("x").size
        api.reportDeliveryIssue("D-1001", "  ")
        assertEquals(before, api.notifications("x").size)
        api.reportDeliveryIssue("D-1001", "gate locked")
        assertTrue(api.notifications("x").any { it.body.contains("gate locked") })
    }

    @Test
    fun `tasks can be added blank rejected and completed`() = runBlocking {
        val api = MockBackendApi()
        assertNull(api.addTask("  ", "E-2", "Fri"))
        val task = api.addTask("  Rearrange the showroom  ", "E-2", "Fri")!!
        assertEquals("Rearrange the showroom", task.title)
        assertTrue(api.tasks().any { it.id == task.id })
        assertEquals(true, api.completeTask(task.id)!!.done)
        assertNull(api.completeTask("T-99"))
    }

    // --- Warehouse picking & pallets ---

    @Test
    fun `picking claim is sticky complete needs the exact code`() = runBlocking {
        val api = MockBackendApi()
        val order = api.createPicking("WH-1")
        assertEquals(PickingStatus.OPEN, order.status)
        assertEquals("warehouse", api.claimPicking(order.id, "warehouse")!!.assignee)
        // second claim by someone else does not steal the order
        assertEquals("warehouse", api.claimPicking(order.id, "someone-else")!!.assignee)

        val wrong = api.completePicking(order.id, "WRONG")
        assertTrue(wrong.isFailure)
        assertTrue(wrong.exceptionOrNull()!!.message!!.contains("does not match"))
        assertEquals(PickingStatus.CLAIMED, api.pickingOrders("WH-1").first { it.id == order.id }.status)

        val done = api.completePicking(order.id, order.expectedCode)
        assertTrue(done.isSuccess)
        assertEquals(PickingStatus.DONE, done.getOrThrow().status)
        assertTrue(api.completePicking("A-9999", "x").isFailure)
        assertNull(api.claimPicking("A-9999", "x"))
    }

    @Test
    fun `put-away moves pallets between locations and guards capacity`() = runBlocking {
        val api = MockBackendApi()
        val pallet = api.receive("chair-form", 4)
        val stored = api.putAway(pallet.id, "A-01-1")
        assertTrue(stored.isSuccess)
        assertTrue(api.locations().first { it.code == "A-01-1" }.pallets.contains(pallet.id))

        // moving to another location frees the old slot
        assertTrue(api.putAway(pallet.id, "A-01-2").isSuccess)
        assertTrue(api.locations().first { it.code == "A-01-1" }.pallets.isEmpty())

        // B-02-1 has capacity 1
        val first = api.receive("lamp-halo", 1)
        val second = api.receive("lamp-halo", 1)
        assertTrue(api.putAway(first.id, "B-02-1").isSuccess)
        val overflow = api.putAway(second.id, "B-02-1")
        assertTrue(overflow.isFailure)
        assertTrue(overflow.exceptionOrNull()!!.message!!.contains("is full"))

        assertTrue(api.putAway("P-999", "A-01-1").isFailure)
        assertTrue(api.putAway(first.id, "Z-99").isFailure)
    }

    @Test
    fun `stock sums pallet quantities per sku`() = runBlocking {
        val api = MockBackendApi()
        val before = api.stock()["WIDGET-1"] ?: 0
        api.receive("WIDGET-1", 7)
        assertEquals(before + 7, api.stock()["WIDGET-1"])
    }

    @Test
    fun `concurrent reads and mutations keep state consistent`() = runBlocking {
        val api = MockBackendApi()
        val initialHinge = api.inventoryItem("hinge-softclose")!!.onHand
        val workers = 8
        val rounds = 60
        withContext(Dispatchers.Default) {
            (0 until workers).map { worker ->
                async {
                    repeat(rounds) { i ->
                        api.deliveries()
                        api.inventoryItems()
                        api.customers()
                        api.cart()
                        api.invoices()
                        api.notifications("user-$worker")
                        api.advanceDelivery("D-1001")
                        api.addToCart("chair-form", 1.0, "variant-$worker")
                        api.adjustStock("hinge-softclose", 1, "stress")
                        if (i % 15 == 0) {
                            api.createCustomer("Stress $worker-$i", "s$worker-$i@example.de", "", "", "")
                        }
                    }
                }
            }.awaitAll()
        }
        // Every +1 was applied exactly once, regardless of the interleaving.
        assertEquals(initialHinge + workers * rounds, api.inventoryItem("hinge-softclose")!!.onHand)
        // Each worker has its own variant line; none of the adds were lost.
        assertEquals(
            (workers * rounds).toDouble(),
            api.cart().filter { it.product.id == "chair-form" }.sumOf { it.quantity },
        )
        // Concurrent advances are serialized and idempotent at the final stage.
        assertEquals(DeliveryStatus.DELIVERED, api.deliveryById("D-1001")!!.status)
        // All customer ids are unique; the inbox stays bounded.
        val created = api.customers().filter { it.name.startsWith("Stress ") }
        assertEquals(workers * 4, created.size)
        assertEquals(created.size, created.map { it.id }.toSet().size)
        val notifications = api.notifications("user")
        assertTrue(notifications.size <= 100)
        assertTrue(notifications.isNotEmpty())
    }

    @Test
    fun `every mutating operation bumps the backend state revision`() = runBlocking {
        suspend fun check(
            name: String,
            setup: suspend MockBackendApi.() -> Unit = {},
            action: suspend MockBackendApi.() -> Unit,
        ) {
            val api = MockBackendApi()
            api.setup()
            val before = api.stateRevision
            api.action()
            assertTrue(api.stateRevision > before, "$name did not bump the backend revision")
        }

        check("addToCart") { addToCart("sofa-lennart", 1.0, null) }
        check("removeFromCart") { removeFromCart("sofa-lennart") }
        check("applyDiscount") { applyDiscount("BERGER10") }
        check("checkout") { checkout("on-delivery", null) }
        check("advanceDelivery") { advanceDelivery("D-1001") }
        check("completeTask") { completeTask("T-1") }
        check("createCustomer") { createCustomer("Test", "t@example.de", "", "", "") }
        check("updateCustomer") { updateCustomer("C-1", "new@example.de", "", "", "") }
        check("addCustomerNote") { addCustomerNote("C-1", "note") }
        check("recordPayment") { recordPayment("INV-2402") }
        check("sendReminder") { sendReminder("INV-2402") }
        check("adjustStock") { adjustStock("sofa-lennart", 1, "test") }
        check("reserveStock") { reserveStock("sofa-lennart", 1, false) }
        check("transferStock") { transferStock("sofa-lennart", "WH-2", 1, "WH-1") }
        check("receivePurchaseOrder") { receivePurchaseOrder("PO-102", 1) }
        check("advanceWorkOrder") { advanceWorkOrder("WO-501") }
        check("assignWorkOrder") { assignWorkOrder("WO-501", "Marta Klein") }
        check("reportWorkOrderIssue") { reportWorkOrderIssue("WO-501", "note") }
        check("scheduleService") { scheduleService("ST-501", "2026-12-30", "Jonas Weber") }
        check("startService") { startService("ST-501") }
        check("completeService") { completeService("ST-501") }
        check("addTask") { addTask("Task", null, "today") }
        check("recordAgreement") { recordAgreement("Signer") }
        check("reportDeliveryIssue") { reportDeliveryIssue("D-1001", "note") }
        check("createPicking") { createPicking("WH-1") }
        check("claimPicking") { claimPicking("A-1001", "user") }
        check("completePicking") { completePicking("A-1001", "WIDGET-1") }
        check("clearNotifications") { clearNotifications("user") }
        check("clockIn") { clockIn("E-1") }
        check("clockOut", setup = { clockIn("E-1") }) { clockOut("E-1") }
        check("pauseShift", setup = { clockIn("E-1") }) { pauseShift("E-1") }
        check("requestLeave") { requestLeave("E-1", sdui_frontend.domain.LeaveType.VACATION, "2027-02-01", "2027-02-02", 1) }
        check("approveLeave") { approveLeave("LR-2") }
        check("rejectLeave") { rejectLeave("LR-2") }
        check("createShipment") { createShipment("C-1", listOf("Sofa"), "BXS-M", "SRV-POST") }
        check("receive") { receive("WIDGET-1", 2) }
        check("putAway") {
            val pallet = receive("WIDGET-1", 2)
            val before = stateRevision
            putAway(pallet.id, "A-01-1")
            assertTrue(stateRevision > before, "putAway did not bump the backend revision")
        }
    }

    @Test
    fun `batch contact summaries match single lookups including unknown and duplicate ids`() = runBlocking {
        val api = MockBackendApi()
        val ids = listOf("C-1", "C-3", "missing", "C-1", "C-5")
        assertEquals(ids.map { api.contactSummary(it) }, api.contactSummaries(ids))
        api.recordPayment("INV-2402")
        api.recordAgreement("Familie Berger")
        assertEquals(ids.map { api.contactSummary(it) }, api.contactSummaries(ids))
        assertEquals(emptyList(), api.contactSummaries(emptyList()))
    }

    // --- Notifications & streams ---

    @Test
    fun `event streams emit notifications and warehouse events`() = runBlocking {
        val api = MockBackendApi()
        // like a real client: subscribe first (SSE connects), then act
        coroutineScope {
            // UNDISPATCHED: collect until subscribed before returning, so the
            // emit below cannot race ahead of the subscription (replay = 0)
            val notificationDeferred = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(5_000) { api.notificationEvents("x").first() }
            }
            val eventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(5_000) { api.warehouseEvents("WH-2").first() }
            }
            val order = api.createPicking("WH-2")
            val notification = notificationDeferred.await()
            assertTrue(notification.body.contains(order.id), notification.toString())
            val event = eventDeferred.await()
            assertEquals(order.id, event.orderId)
            assertEquals("WH-2", event.warehouse)
            assertEquals("created", event.type)
        }
    }
}
