package sdui_frontend.backend

import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filter
import java.util.concurrent.locks.ReentrantLock
import sdui_frontend.domain.CartLine
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.Employee
import sdui_frontend.domain.InhouseTask
import sdui_frontend.domain.Order
import sdui_frontend.domain.Pallet
import sdui_frontend.domain.PickingOrder
import sdui_frontend.domain.Notification
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.WarehouseEvent
import sdui_frontend.domain.Product
import sdui_frontend.domain.ProductUnit
import sdui_frontend.domain.StorageLocation
import sdui_frontend.domain.Agreement
import sdui_frontend.domain.Customer
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.Invoice
import sdui_frontend.domain.InvoiceLine
import sdui_frontend.domain.InvoiceStatus
import sdui_frontend.domain.ProductionStage
import sdui_frontend.domain.PurchaseOrder
import sdui_frontend.domain.RevenueSummary
import sdui_frontend.domain.ServiceStatus
import sdui_frontend.domain.ServiceTicket
import sdui_frontend.domain.StockMovement
import sdui_frontend.domain.Supplier
import sdui_frontend.domain.WorkOrder
import sdui_frontend.domain.BoxType
import sdui_frontend.domain.ContactSummary
import sdui_frontend.domain.ShippingProvider
import sdui_frontend.domain.Shipment
import sdui_frontend.domain.ShippingType
import sdui_frontend.domain.Shift
import sdui_frontend.domain.ShiftStatus
import sdui_frontend.domain.LeaveRequest
import sdui_frontend.domain.LeaveType
import sdui_frontend.domain.LeaveStatus
import sdui_frontend.domain.OvertimeAccount
import sdui_frontend.domain.toEuro

/**
 * In-memory backend used by the Vercel deployment (and by tests). Holds demo data for
 * POS, delivery, inhouse and warehouse so every app can be explored without a real
 * database or external services.
 */
class MockBackendApi : BackendApi {

    private val lock = ReentrantLock()
    private val revisionCounter = java.util.concurrent.atomic.AtomicLong(0L)

    /** Increments on every state mutation; rendered-page caches key on it. */
    override val stateRevision: Long get() = revisionCounter.get()

    private inline fun <T> locked(write: Boolean = false, block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            if (write) revisionCounter.incrementAndGet()
            lock.unlock()
        }
    }

    private val catalog = listOf(
        Product("sofa-lennart", "Lennart 3-seater sofa", 129_900, IMAGES[0], "5766/00", "C", "Living", detail = "W 218 × D 94 × H 82 cm · fabric, stone grey"),
        Product("table-aura", "Aura solid-oak dining table", 84_900, IMAGES[1], "2104/10", "B", "Dining", detail = "200 × 90 cm · oiled oak, seats 8"),
        Product("wardrobe-nord", "Nord sliding-door wardrobe", 149_900, IMAGES[2], "3301/22", "A", "Sleeping", detail = "250 × 63 × 236 cm · oak/white"),
        Product("chair-form", "Form dining chair", 12_900, IMAGES[3], "1180/05", "D", "Dining", detail = "Beech, upholstered seat"),
        Product("shelf-line", "Line lowboard shelf", 44_900, IMAGES[0], "4410/07", "B", "Living", detail = "180 × 45 × 55 cm · walnut veneer"),
        Product("bed-ruh", "Ruh upholstered bed 180×200", 119_900, IMAGES[1], "8012/18", "C", "Sleeping", detail = "180 × 200 cm · bouclé cream"),
        Product("desk-flex", "Flex height-adjustable desk", 59_900, IMAGES[2], "9020/03", "E", "Office", detail = "160 × 80 cm · memory controller"),
        Product("lamp-halo", "Halo arc floor lamp", 19_900, IMAGES[3], "6640/01", "A", "Living", detail = "Dimmer, 2700 K"),
        // Cut-to-length goods: sold by the meter, quantity can be fractional.
        Product("fabric-nord", "Nord linen fabric", 3_490, IMAGES[1], "2210/01", "A", "Living",
            detail = "100% linen, 140 cm wide · cut to length", unit = ProductUnit.METER),
        Product("oak-veneer", "Oak veneer, oiled", 1_290, IMAGES[2], "5520/04", "B", "Material",
            detail = "0,6 mm veneer · sold by the meter", unit = ProductUnit.METER),
        // Bookable service articles (kind = "service").
        Product("svc-delivery-assembly", "Delivery + assembly (per room)", 12_900, IMAGES[0], "SVC-01", "A", "Service", kind = "service", detail = "Two-person team, placement in the room of choice"),
        Product("svc-removal", "Old furniture removal", 7_900, IMAGES[1], "SVC-02", "A", "Service", kind = "service", detail = "Dismantling + disposal of one large piece"),
        Product("svc-express", "Express production (10 days)", 24_900, IMAGES[2], "SVC-03", "A", "Service", kind = "service", detail = "Priority slot in the workshop"),
        Product("svc-warranty", "Extended warranty 5 years", 9_900, IMAGES[3], "SVC-04", "A", "Service", kind = "service", detail = "Covers mechanism + frame, per article"),
        Product("svc-measure", "Home measuring service", 4_900, IMAGES[0], "SVC-05", "A", "Service", kind = "service", detail = "Credited against orders over 1,000 €"),
    )
    /** Cart key -> quantity/variant. Key is product id, optionally with "|variant". */
    private val cart = linkedMapOf<String, CartLine>()
    private var discountPercent = 0
    private var discountCode: String? = null
    private val discountCodes = mapOf("WILLKOMMEN5" to 5, "BERGER10" to 10, "TEAM15" to 15)

    private val deliveryList = mutableListOf(
        Delivery("D-1001", "Familie Berger", "Ahornweg 4, 10405 Berlin", DeliveryStatus.OPEN,
            phone = "+49 171 2345678", windowLabel = "Tue 09:00–12:00",
            items = listOf("Lennart 3-seater sofa (5766/00)", "Aura dining table (2104/10)"), assembly = true, driver = "David Rossi"),
        Delivery("D-1002", "Büro Klarheit GmbH", "Marktplatz 3, 10115 Berlin", DeliveryStatus.OPEN,
            phone = "+49 8382 555010", windowLabel = "Wed 08:00–10:00",
            items = listOf("Flex desk ×6 (9020/03)", "Form chair ×6 (1180/05)"), assembly = false, driver = "David Rossi"),
        Delivery("D-1003", "Hotel Seewinkel", "Seepromenade 7, 12555 Berlin", DeliveryStatus.ON_THE_WAY,
            phone = "+43 5574 77880", windowLabel = "Mon 13:00–16:00",
            items = listOf("Ruh bed 180×200 ×8 (8012/18)"), assembly = true, driver = "Anna Mayer"),
        Delivery("D-1004", "Café Morgenrot", "Bahnhofstraße 1, 10627 Berlin", DeliveryStatus.DELIVERED,
            phone = "+49 751 90210", windowLabel = "Fri 08:00–09:30",
            items = listOf("Form chair ×12 (1180/05)"), assembly = false, driver = "David Rossi"),
    )

    private val employeeList = listOf(
        Employee("E-1", "Anna Mayer", "Sales lead"),
        Employee("E-2", "Bilal Demir", "Warehouse lead"),
        Employee("E-3", "Clara Fischer", "Sales consultant"),
        Employee("E-4", "David Rossi", "Delivery & assembly"),
        Employee("E-5", "Marta Klein", "Workshop lead"),
        Employee("E-6", "Jonas Weber", "Service technician"),
    )
    private val taskList = mutableListOf(
        InhouseTask("T-1", "Polish the showroom oak table", "E-3", false, "today"),
        InhouseTask("T-2", "Reorder oak veneer before Friday", null, false, "Thu"),
        InhouseTask("T-3", "Check the delivery van tyres", "E-4", true, "Mon"),
    )

    private val palletMap = linkedMapOf<String, Pallet>()
    private val locationMap = linkedMapOf(
        "A-01-1" to MutableLocation("A-01-1", 2),
        "A-01-2" to MutableLocation("A-01-2", 2),
        "B-02-1" to MutableLocation("B-02-1", 1),
    )
    private var palletCounter = 0
    private var orderCounter = 0
    private var lastOrder: Order? = null
    private var pickingCounter = 0

    private val warehouses = listOf("WH-1", "WH-2")
    private val pickingOrders = mutableListOf(
        PickingOrder("A-1001", "WH-1", "WIDGET-1", 5, "A-01-1", "WIDGET-1"),
        PickingOrder("A-1002", "WH-1", "GADGET-7", 2, "A-01-2", "GADGET-7"),
        PickingOrder("A-1003", "WH-2", "SPROCKET-3", 9, "B-02-1", "SPROCKET-3"),
    )
    private val warehouseEventFlow = kotlinx.coroutines.flow.MutableSharedFlow<WarehouseEvent>(extraBufferCapacity = 64)

    private val notificationFlow = kotlinx.coroutines.flow.MutableSharedFlow<Notification>(extraBufferCapacity = 64)
    private var notificationCounter = 0
    private val notificationList = mutableListOf(
        Notification("N-1", "Welcome to SDUI", "Every screen here is built by the server.", "today"),
    )

    // --- Furniture company demo data (customers, revenue, inventory, ...) ---

    private val customerList = mutableListOf(
        Customer("C-1", "Familie Berger", "berger@example.de", "+49 30 2345678", "Ahornweg 4", "Berlin-Prenzlauer Berg",
            listOf("Prefers oak + stone grey fabrics", "Delivery only Thu after 16:00")),
        Customer("C-2", "Büro Klarheit GmbH", "office@klarheit.example", "+49 30 555010", "Marktplatz 3", "Berlin-Mitte"),
        Customer("C-3", "Hotel Seewinkel", "einkauf@seewinkel.example", "+49 30 77880", "Seepromenade 7", "Berlin-Köpenick"),
        Customer("C-4", "Café Morgenrot", "hallo@morgenrot.example", "+49 30 90210", "Bahnhofstraße 1", "Berlin-Charlottenburg"),
        Customer("C-5", "Kindergarten Regenbogen", "leitung@regenbogen.example", "+49 30 44120", "Ringstraße 9", "Berlin-Neukölln"),
    )
    private var customerCounter = 5

    private val invoiceList = mutableListOf(
        Invoice("INV-2401", "C-4", "Café Morgenrot", 154_800, InvoiceStatus.PAID, "2026-12-13", "paid", "Dining", issuedDaysAgo = 0,
            lines = listOf(InvoiceLine("Form dining chair", 12.0, 12_900))),
        Invoice("INV-2402", "C-1", "Familie Berger", 214_800, InvoiceStatus.OPEN, "2026-12-12", "2026-12-26", "Living", payment = "invoice", issuedDaysAgo = 1,
            lines = listOf(InvoiceLine("Lennart 3-seater sofa", 1.0, 129_900), InvoiceLine("Delivery + assembly", 1.0, 12_900))),
        Invoice("INV-2403", "C-2", "Büro Klarheit GmbH", 431_400, InvoiceStatus.OVERDUE, "2026-11-20", "2026-12-04", "Office", payment = "invoice", issuedDaysAgo = 23,
            lines = listOf(InvoiceLine("Flex height-adjustable desk", 6.0, 59_900), InvoiceLine("Form dining chair", 6.0, 12_900))),
        Invoice("INV-2404", "C-3", "Hotel Seewinkel", 959_200, InvoiceStatus.PAID, "2026-12-10", "paid", "Sleeping", issuedDaysAgo = 3,
            lines = listOf(InvoiceLine("Ruh upholstered bed 180×200", 8.0, 119_900))),
        Invoice("INV-2405", "C-1", "Familie Berger", 84_900, InvoiceStatus.OPEN, "2026-12-11", "on delivery", "Dining", issuedDaysAgo = 2,
            lines = listOf(InvoiceLine("Aura solid-oak dining table", 1.0, 84_900), InvoiceLine("Nord linen fabric", 2.5, 3_490, ProductUnit.METER))),
        Invoice("INV-2406", "C-5", "Kindergarten Regenbogen", 38_700, InvoiceStatus.PAID, "2026-12-05", "paid", "Living", issuedDaysAgo = 8,
            lines = listOf(InvoiceLine("Form dining chair", 3.0, 12_900))),
        Invoice("INV-2398", "C-3", "Hotel Seewinkel", 149_900, InvoiceStatus.PAID, "2026-11-28", "paid", "Sleeping", issuedDaysAgo = 15,
            lines = listOf(InvoiceLine("Nord sliding-door wardrobe", 1.0, 149_900))),
    )
    private var invoiceCounter = 2406

    private val inventoryList = mutableListOf(
        InventoryItem("sofa-lennart", "Lennart 3-seater sofa", "Living", "WH-1", "A-01-1", onHand = 6, reserved = 1, reorderLevel = 2, supplierId = "SUP-2"),
        InventoryItem("table-aura", "Aura solid-oak dining table", "Dining", "WH-1", "A-01-2", onHand = 4, reorderLevel = 2, supplierId = "SUP-1"),
        InventoryItem("wardrobe-nord", "Nord sliding-door wardrobe", "Sleeping", "WH-1", "B-02-1", onHand = 3, reorderLevel = 1, supplierId = "SUP-1"),
        InventoryItem("chair-form", "Form dining chair", "Dining", "WH-2", "B-02-1", onHand = 48, reserved = 6, reorderLevel = 10, supplierId = "SUP-1"),
        InventoryItem("shelf-line", "Line lowboard shelf", "Living", "WH-2", "A-01-2", onHand = 5, reorderLevel = 2, supplierId = "SUP-2"),
        InventoryItem("bed-ruh", "Ruh upholstered bed 180×200", "Sleeping", "WH-1", "B-01-1", onHand = 2, reorderLevel = 2, supplierId = "SUP-2"),
        InventoryItem("desk-flex", "Flex height-adjustable desk", "Office", "WH-2", "A-02-1", onHand = 9, reorderLevel = 3, supplierId = "SUP-3"),
        InventoryItem("lamp-halo", "Halo arc floor lamp", "Living", "WH-2", "A-02-2", onHand = 2, reorderLevel = 4, supplierId = "SUP-3"),
        InventoryItem("oak-veneer", "Oak veneer sheet (material)", "Material", "WH-1", "H-01", onHand = 36, reorderLevel = 10, supplierId = "SUP-1"),
        InventoryItem("fabric-nord", "Nord linen fabric", "Living", "WH-1", "C-01-1", onHand = 42, reorderLevel = 10, supplierId = "SUP-2"),
        InventoryItem("hinge-softclose", "Soft-close hinge (material)", "Material", "WH-1", "H-02", onHand = 14, reorderLevel = 20, supplierId = "SUP-3"),
        InventoryItem("kitchen-alpen", "Kitchen Alpen Oak (made-to-order)", "Kitchen", "WH-1", "W-01", onHand = 1, reorderLevel = 1, supplierId = "SUP-1"),
    )

    private val movementList = mutableListOf(
        StockMovement("M-1", "sofa-lennart", "SALE", -1, "Order O-1042 · Familie Berger", "2026-12-12"),
        StockMovement("M-2", "chair-form", "RECEIPT", 12, "PO-101 received", "2026-12-09"),
        StockMovement("M-3", "oak-veneer", "PRODUCTION", -6, "WO-501 cutting", "2026-12-11"),
        StockMovement("M-4", "hinge-softclose", "ADJUSTMENT", -4, "Service ST-503 parts", "2026-12-10"),
        StockMovement("M-5", "lamp-halo", "SALE", -2, "Order O-1043", "2026-12-13"),
    )
    private var movementCounter = 5

    private val supplierList = listOf(
        Supplier("SUP-1", "Holzwerk Süd", "Potsdam", leadDays = 10, rating = 5),
        Supplier("SUP-2", "Stoff & Form GmbH", "Oranienburg", leadDays = 7, rating = 4),
        Supplier("SUP-3", "Beschläge Werner", "Berlin", leadDays = 4, rating = 5),
    )

    private val purchaseOrderList = mutableListOf(
        PurchaseOrder("PO-101", "SUP-1", "Holzwerk Süd", "oak-veneer", 40, 40, "delivered"),
        PurchaseOrder("PO-102", "SUP-2", "Stoff & Form GmbH", "sofa-lennart", 10, 4, "2026-12-18"),
        PurchaseOrder("PO-103", "SUP-3", "Beschläge Werner", "hinge-softclose", 200, 0, "2026-12-15"),
        PurchaseOrder("PO-104", "SUP-3", "Beschläge Werner", "lamp-halo", 12, 0, "2026-12-20"),
    )

    private val workOrderList = mutableListOf(
        WorkOrder("WO-501", "Kitchen Alpen Oak — Familie Berger", "Familie Berger", "kitchen-alpen",
            ProductionStage.ASSEMBLY, assignee = "Marta Klein", dueLabel = "2026-12-20", progress = 55,
            materials = listOf("Oak veneer ×6", "Soft-close hinge ×14", "Worktop 320 cm")),
        WorkOrder("WO-502", "Wardrobe Nord ×2 — Hotel Seewinkel", "Hotel Seewinkel", "wardrobe-nord",
            ProductionStage.CUTTING, assignee = "Marta Klein", dueLabel = "2027-01-08", progress = 20,
            materials = listOf("Oak veneer ×4", "Sliding door kit ×2")),
        WorkOrder("WO-503", "Reading corner shelf — Café Morgenrot", "Café Morgenrot", "shelf-line",
            ProductionStage.QUALITY, assignee = "Bilal Demir", dueLabel = "2026-12-16", progress = 85,
            materials = listOf("Walnut veneer ×2")),
        WorkOrder("WO-504", "Desk row Flex ×6 — Büro Klarheit", "Büro Klarheit GmbH", "desk-flex",
            ProductionStage.PLANNED, dueLabel = "2027-01-15", progress = 0,
            materials = listOf("Desk frame kit ×6", "Cable tray ×6")),
    )

    private val serviceTicketList = mutableListOf(
        ServiceTicket("ST-501", "C-1", "Familie Berger", "Wardrobe door alignment",
            "Right sliding door drags and leaves a gap.", "Normal", ServiceStatus.OPEN, parts = listOf("hinge-softclose ×1")),
        ServiceTicket("ST-502", "C-2", "Büro Klarheit GmbH", "Desk motor warranty",
            "Flex desk no. 3 stops at 82 cm.", "High", ServiceStatus.SCHEDULED, technician = "Jonas Weber", dueLabel = "2026-12-17"),
        ServiceTicket("ST-503", "C-4", "Café Morgenrot", "Chair leg repair",
            "Two Form chairs wobble after daily use.", "Normal", ServiceStatus.IN_PROGRESS, technician = "Jonas Weber", dueLabel = "2026-12-13",
            parts = listOf("hinge-softclose ×2")),
        ServiceTicket("ST-504", "C-3", "Hotel Seewinkel", "Bed frame creaks",
            "Room 12 bed frame creaks when guests move.", "Low", ServiceStatus.DONE, technician = "David Rossi", dueLabel = "2026-12-01"),
    )

    private val agreementList = mutableListOf(
        Agreement("AG-1", "Familie Berger", "Purchase + delivery agreement", "2026-12-12", signed = true),
        Agreement("AG-2", "Büro Klarheit GmbH", "Office equipment framework", "2026-12-09", signed = true),
        Agreement("AG-3", "Kindergarten Regenbogen", "Furniture quote confirmation", "awaiting signature", signed = false),
    )
    private var agreementCounter = 3

    private val boxTypes = listOf(
        BoxType("BXS-S", "Small box (S)", 5, 1200),
        BoxType("BXS-M", "Medium box (M)", 10, 1800),
        BoxType("BXS-L", "Large box (L)", 25, 3200),
        BoxType("BXS-XL", "Extra large box (XL)", 50, 5400),
    )

    private val shippingProviders = listOf(
        ShippingProvider("SRV-SPEDIT", "Spedition Nord", ShippingType.SPEDITION, 4900, rating = 5),
        ShippingProvider("SRV-POST", "Post bundesweit", ShippingType.POSTAL, 700, rating = 4),
        ShippingProvider("SRV-EXP", "Express courier", ShippingType.COURIER, 2900, rating = 5),
    )

    private var shipmentCounter = 0

    private fun notify(title: String, body: String) {
        val notification = Notification(
            id = "N-${++notificationCounter + 1}",
            title = title,
            body = body,
            createdAt = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).format(UTC_MINUTE_FORMATTER),
        )
        notificationList += notification
        // Bounded inbox: repeated actions must not grow the list (and every
        // rendered notifications page) without limit.
        if (notificationList.size > MAX_NOTIFICATIONS) {
            notificationList.subList(0, notificationList.size - MAX_NOTIFICATIONS).clear()
        }
        notificationFlow.tryEmit(notification)
    }

    // --- POS ---

    override suspend fun products(): List<Product> = catalog

    override suspend fun product(id: String): Product? = catalog.firstOrNull { it.id == id }

    override suspend fun cart(): List<CartLine> = locked { cart.values.toList() }

    override suspend fun addToCart(productId: String, quantity: Double, variant: String?) = locked(write = true) {
        val product = catalog.firstOrNull { it.id == productId } ?: return@locked
        val key = if (variant.isNullOrBlank()) productId else "$productId|$variant"
        val amount = product.normalizeQuantity(quantity)
        val existing = cart[key]
        cart[key] = existing?.copy(quantity = product.normalizeQuantity(existing.quantity + amount).coerceAtMost(99.0))
            ?: CartLine(product, amount.coerceAtMost(99.0), variant?.takeIf { it.isNotBlank() })
    }

    override suspend fun removeFromCart(productId: String) = locked(write = true) {
        cart.keys.filter { it == productId || it.startsWith("$productId|") }.forEach(cart::remove)
        Unit
    }

    override suspend fun cartDiscountPercent(): Int = locked { discountPercent }

    override suspend fun applyDiscount(code: String): Int = locked(write = true) {
        val normalized = code.trim().uppercase()
        discountPercent = discountCodes[normalized] ?: 0
        discountCode = normalized.takeIf { discountPercent > 0 }
        discountPercent
    }

    override suspend fun checkout(payment: String, customerId: String?): Order = locked(write = true) {
        val lines = cart.values.toList()
        if (lines.isEmpty()) {
            // Replayed checkout (e.g. Back on the success page re-POSTs the
            // order route): return the order just placed instead of minting
            // a phantom 0 € invoice. With no order yet, an empty shell.
            return@locked lastOrder ?: Order("O-0", emptyList(), 0, payment)
        }
        val subtotal = lines.sumOf { it.subtotalCents }
        val total = subtotal - (subtotal * discountPercent / 100)
        cart.clear()
        val codeBeforeClear = discountCode
        discountPercent = 0
        discountCode = null
        val order = Order("O-${++orderCounter}", lines, total, payment)
        // Sale movements + invoice for the revenue app.
        lines.filter { it.product.kind == "product" }.forEach { line ->
            val index = inventoryList.indexOfFirst { it.sku == line.product.id }
            if (index >= 0) {
                // Stock counts whole units (pieces or meters); fractional meter
                // sales consume at least one whole unit.
                val taken = line.quantity.roundToInt().coerceAtLeast(1)
                val item = inventoryList[index]
                inventoryList[index] = item.copy(onHand = (item.onHand - taken).coerceAtLeast(0))
                movementList += StockMovement(
                    "M-${++movementCounter}", line.product.id, "SALE", -taken,
                    "Order ${order.id}", todayLabel(),
                )
            }
        }
        val customer = customerId?.let { id -> customerList.firstOrNull { it.id == id } }
        val invoiceStatus = when (payment) {
            "prepaid", "card" -> InvoiceStatus.PAID
            else -> InvoiceStatus.OPEN
        }
        invoiceList += Invoice(
            id = "INV-${++invoiceCounter}",
            customerId = customer?.id ?: "C-1",
            customerName = customer?.name ?: "Walk-in customer",
            totalCents = total,
            status = invoiceStatus,
            issuedLabel = todayLabel(),
            dueLabel = when (payment) {
                "invoice" -> "30 days"
                "prepaid", "card" -> "paid"
                else -> "on delivery"
            },
            department = lines.firstOrNull { it.product.kind == "product" }?.product?.department ?: "Service",
            payment = payment,
            issuedDaysAgo = 0,
            lines = lines.map { line ->
                InvoiceLine(
                    name = line.product.name + (line.variant?.let { " ($it)" } ?: ""),
                    quantity = line.quantity,
                    priceCents = line.product.priceCents,
                    unit = line.product.unit,
                )
            },
        )
        notify("New order ${order.id}", "Order ${order.id} placed · ${total.toEuro()} · $payment.")
        lastOrder = order
        order
    }

    private fun todayLabel(): String = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()

    // --- Delivery ---

    override suspend fun deliveries(): List<Delivery> = locked { deliveryList.toList() }

    override suspend fun advanceDelivery(id: String): Delivery? = locked(write = true) {
        val index = deliveryList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        val current = deliveryList[index]
        val next = when (current.status) {
            DeliveryStatus.OPEN -> current.copy(status = DeliveryStatus.ON_THE_WAY)
            DeliveryStatus.ON_THE_WAY -> current.copy(status = DeliveryStatus.DELIVERED)
            DeliveryStatus.DELIVERED -> current
        }
        deliveryList[index] = next
        next
    }

    // --- Inhouse ---

    override suspend fun employees(): List<Employee> = employeeList

    override suspend fun tasks(): List<InhouseTask> = locked { taskList.toList() }

    override suspend fun completeTask(id: String): InhouseTask? = locked(write = true) {
        val index = taskList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        taskList[index] = taskList[index].copy(done = true)
        taskList[index]
    }

    // --- Customers ---

    override suspend fun customers(): List<Customer> = locked { customerList.toList() }

    override suspend fun customer(id: String): Customer? = locked { customerList.firstOrNull { it.id == id } }

    override suspend fun searchCustomers(query: String): List<Customer> = locked {
        val q = query.trim().lowercase()
        if (q.isBlank()) customerList.toList()
        else customerList.filter {
            it.name.lowercase().contains(q) || it.email.lowercase().contains(q) ||
                it.phone.replace(" ", "").contains(q.replace(" ", "")) || it.city.lowercase().contains(q)
        }
    }

    override suspend fun createCustomer(name: String, email: String, phone: String, address: String, city: String): Customer =
        locked(write = true) {
            val customer = Customer("C-${++customerCounter}", name.trim(), email.trim(), phone.trim(), address.trim(), city.trim())
            customerList += customer
            notify("New customer", "${customer.name} was created in the POS/customer app.")
            customer
        }

    override suspend fun updateCustomer(id: String, email: String, phone: String, address: String, city: String): Customer? =
        locked(write = true) {
            val index = customerList.indexOfFirst { it.id == id }
            if (index < 0) return@locked null
            customerList[index] = customerList[index].copy(
                email = email.trim().ifBlank { customerList[index].email },
                phone = phone.trim().ifBlank { customerList[index].phone },
                address = address.trim().ifBlank { customerList[index].address },
                city = city.trim().ifBlank { customerList[index].city },
            )
            customerList[index]
        }

    override suspend fun addCustomerNote(id: String, note: String): Customer? = locked(write = true) {
        val index = customerList.indexOfFirst { it.id == id }
        if (index < 0 || note.isBlank()) return@locked customerList.getOrNull(index)
        customerList[index] = customerList[index].copy(notes = customerList[index].notes + note.trim().take(200))
        customerList[index]
    }

    // --- Revenue / invoices ---

    override suspend fun invoices(): List<Invoice> = locked { invoiceList.toList() }

    override suspend fun invoice(id: String): Invoice? = locked { invoiceList.firstOrNull { it.id == id } }

    override suspend fun recordPayment(id: String): Invoice? = locked(write = true) {
        val index = invoiceList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        invoiceList[index] = invoiceList[index].copy(status = InvoiceStatus.PAID, dueLabel = "paid")
        notify("Payment recorded", "${invoiceList[index].id} marked paid · ${invoiceList[index].total}.")
        invoiceList[index]
    }

    override suspend fun sendReminder(id: String): Invoice? = locked(write = true) {
        val index = invoiceList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        invoiceList[index] = invoiceList[index].copy(reminderSent = true)
        notify("Reminder sent", "Payment reminder sent for ${invoiceList[index].id}.")
        invoiceList[index]
    }

    override suspend fun revenueSummary(): RevenueSummary = locked {
        val paid = invoiceList.filter { it.status == InvoiceStatus.PAID }
        RevenueSummary(
            todayCents = paid.filter { it.issuedDaysAgo == 0 }.sumOf { it.totalCents },
            weekCents = paid.filter { it.issuedDaysAgo <= 7 }.sumOf { it.totalCents },
            monthCents = paid.filter { it.issuedDaysAgo <= 30 }.sumOf { it.totalCents },
            openCents = invoiceList.filter { it.status == InvoiceStatus.OPEN }.sumOf { it.totalCents },
            overdueCents = invoiceList.filter { it.status == InvoiceStatus.OVERDUE }.sumOf { it.totalCents },
            paidCount = paid.size,
            openCount = invoiceList.count { it.status != InvoiceStatus.PAID },
            byDepartment = paid.groupBy { it.department }.map { (dept, invs) -> dept to invs.sumOf { it.totalCents } }
                .sortedByDescending { it.second },
        )
    }

    override suspend fun exportInvoicesCsv(): String = locked {
        buildString {
            appendLine("invoice,customer,total,status,issued,due,department,payment")
            invoiceList.forEach { inv ->
                appendLine(
                    listOf(inv.id, inv.customerName, inv.totalCents.toString(), inv.status.name, inv.issuedLabel, inv.dueLabel, inv.department, inv.payment)
                        .joinToString(",") { value -> "\"" + value.replace("\"", "\"\"") + "\"" },
                )
            }
        }
    }

    // --- Inventory ---

    override suspend fun inventoryItems(): List<InventoryItem> = locked { inventoryList.toList() }

    override suspend fun inventoryItem(sku: String): InventoryItem? =
        locked { inventoryList.firstOrNull { it.sku == sku } }

    override suspend fun stockMovements(sku: String): List<StockMovement> = locked {
        movementList.filter { it.sku == sku }.reversed()
    }

    private fun moveLocked(sku: String, kind: String, quantity: Int, detail: String) {
        movementList += StockMovement("M-${++movementCounter}", sku, kind, quantity, detail, todayLabel())
    }

    override suspend fun adjustStock(sku: String, delta: Int, reason: String): InventoryItem? = locked(write = true) {
        val index = inventoryList.indexOfFirst { it.sku == sku }
        if (index < 0 || delta == 0) return@locked inventoryList.getOrNull(index)
        val item = inventoryList[index]
        inventoryList[index] = item.copy(onHand = (item.onHand + delta).coerceAtLeast(0))
        moveLocked(sku, "ADJUSTMENT", delta, reason.ifBlank { "Stock adjustment" })
        notify("Stock adjusted", "$sku ${if (delta > 0) "+" else ""}$delta · ${reason.ifBlank { "adjustment" }}")
        inventoryList[index]
    }

    override suspend fun reserveStock(sku: String, quantity: Int, release: Boolean): InventoryItem? = locked(write = true) {
        val index = inventoryList.indexOfFirst { it.sku == sku }
        if (index < 0) return@locked null
        val item = inventoryList[index]
        val qty = quantity.coerceAtLeast(1)
        inventoryList[index] = if (release) {
            item.copy(reserved = (item.reserved - qty).coerceAtLeast(0))
        } else {
            item.copy(reserved = (item.reserved + qty).coerceAtMost(item.onHand))
        }
        moveLocked(sku, if (release) "RELEASE" else "RESERVE", if (release) qty else -qty, if (release) "Reservation released" else "Reserved for order")
        inventoryList[index]
    }

    override suspend fun transferStock(sku: String, toWarehouse: String, quantity: Int, fromWarehouse: String): InventoryItem? = locked(write = true) {
        val index = inventoryList.indexOfFirst { it.sku == sku }
        if (index < 0 || quantity <= 0) return@locked inventoryList.getOrNull(index)
        val item = inventoryList[index]
        val qty = quantity.coerceAtMost(item.onHand)
        inventoryList[index] = item.copy(onHand = item.onHand - qty, warehouse = toWarehouse)
        moveLocked(sku, "TRANSFER", -qty, "Transfer $fromWarehouse → $toWarehouse")
        moveLocked(sku, "TRANSFER", qty, "Transfer in · $toWarehouse")
        inventoryList[index]
    }

    // --- Purchasing ---

    override suspend fun suppliers(): List<Supplier> = supplierList

    override suspend fun purchaseOrders(): List<PurchaseOrder> = locked { purchaseOrderList.toList() }

    override suspend fun purchaseOrder(id: String): PurchaseOrder? =
        locked { purchaseOrderList.firstOrNull { it.id == id } }

    override suspend fun receivePurchaseOrder(id: String, quantity: Int): PurchaseOrder? = locked(write = true) {
        val index = purchaseOrderList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        val po = purchaseOrderList[index]
        val qty = quantity.coerceIn(1, (po.quantity - po.received).coerceAtLeast(1))
        purchaseOrderList[index] = po.copy(received = po.received + qty)
        val itemIndex = inventoryList.indexOfFirst { it.sku == po.sku }
        if (itemIndex >= 0) {
            val item = inventoryList[itemIndex]
            inventoryList[itemIndex] = item.copy(onHand = item.onHand + qty)
            moveLocked(po.sku, "RECEIPT", qty, "$id received from ${po.supplierName}")
        }
        notify("Goods received", "$id: $qty × ${po.sku} booked into stock.")
        purchaseOrderList[index]
    }

    // --- Production ---

    override suspend fun workOrders(): List<WorkOrder> = locked { workOrderList.toList() }

    override suspend fun workOrder(id: String): WorkOrder? = locked { workOrderList.firstOrNull { it.id == id } }

    override suspend fun advanceWorkOrder(id: String): WorkOrder? = locked(write = true) {
        val index = workOrderList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        val order = workOrderList[index]
        val stages = ProductionStage.entries
        val nextIndex = (stages.indexOf(order.stage) + 1).coerceAtMost(stages.lastIndex)
        val nextStage = stages[nextIndex]
        val finished = nextStage == ProductionStage.PACKED && order.stage != ProductionStage.PACKED
        workOrderList[index] = order.copy(stage = nextStage, progress = (nextIndex + 1) * 100 / stages.size)
        if (finished) {
            val itemIndex = inventoryList.indexOfFirst { it.sku == order.sku }
            if (itemIndex >= 0) {
                val item = inventoryList[itemIndex]
                inventoryList[itemIndex] = item.copy(onHand = item.onHand + 1)
                moveLocked(order.sku, "PRODUCTION", 1, "${order.id} packed")
            }
            notify("Production packed", "${order.id} finished and booked into stock.")
        }
        workOrderList[index]
    }

    override suspend fun assignWorkOrder(id: String, assignee: String): WorkOrder? = locked(write = true) {
        val index = workOrderList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        if (assignee.isBlank()) return@locked workOrderList[index]
        workOrderList[index] = workOrderList[index].copy(assignee = assignee.trim())
        workOrderList[index]
    }

    override suspend fun reportWorkOrderIssue(id: String, note: String): WorkOrder? = locked(write = true) {
        if (note.isBlank()) return@locked workOrderList.firstOrNull { it.id == id }
        notify("Workshop issue", "$id: ${note.trim().take(120)}")
        workOrderList.firstOrNull { it.id == id }
    }

    // --- Service & repairs ---

    override suspend fun serviceTickets(): List<ServiceTicket> = locked { serviceTicketList.toList() }

    override suspend fun serviceTicket(id: String): ServiceTicket? =
        locked { serviceTicketList.firstOrNull { it.id == id } }

    override suspend fun scheduleService(id: String, dateLabel: String, technician: String): ServiceTicket? = locked(write = true) {
        val index = serviceTicketList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        serviceTicketList[index] = serviceTicketList[index].copy(
            status = ServiceStatus.SCHEDULED,
            dueLabel = dateLabel.ifBlank { serviceTicketList[index].dueLabel },
            technician = technician.ifBlank { serviceTicketList[index].technician },
        )
        notify("Service scheduled", "$id scheduled for ${serviceTicketList[index].dueLabel}.")
        serviceTicketList[index]
    }

    override suspend fun startService(id: String): ServiceTicket? = locked(write = true) {
        val index = serviceTicketList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        serviceTicketList[index] = serviceTicketList[index].copy(status = ServiceStatus.IN_PROGRESS)
        serviceTicketList[index]
    }

    override suspend fun completeService(id: String): ServiceTicket? = locked(write = true) {
        val index = serviceTicketList.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        val ticket = serviceTicketList[index]
        ticket.parts.forEach { part ->
            // Parts encode "sku ×qty" (e.g. "hinge-softclose ×2"); decrement when known.
            val sku = part.substringBefore(" ×").trim()
            val qty = part.substringAfter("×", "1").trim().toIntOrNull() ?: 1
            val itemIndex = inventoryList.indexOfFirst { it.sku == sku }
            if (itemIndex >= 0) {
                val item = inventoryList[itemIndex]
                inventoryList[itemIndex] = item.copy(onHand = (item.onHand - qty).coerceAtLeast(0))
                moveLocked(sku, "SERVICE", -qty, "Service $id completed")
            }
        }
        serviceTicketList[index] = ticket.copy(status = ServiceStatus.DONE)
        notify("Service completed", "$id completed for ${ticket.customerName}.")
        serviceTicketList[index]
    }

    // --- Team tasks / contracts / delivery detail ---

    override suspend fun addTask(title: String, assignee: String?, dueLabel: String): InhouseTask? = locked(write = true) {
        if (title.isBlank()) return@locked null
        val task = InhouseTask("T-${taskList.size + 1}-${System.nanoTime() % 1000}", title.trim().take(120),
            assignee?.takeIf { it.isNotBlank() }, false, dueLabel.trim())
        taskList += task
        task
    }

    override suspend fun agreements(): List<Agreement> = locked { agreementList.toList() }

    override suspend fun recordAgreement(signer: String): Agreement = locked(write = true) {
        val agreement = Agreement("AG-${++agreementCounter}", signer.ifBlank { "Customer" },
            "Service agreement", todayLabel(), signed = true)
        agreementList.add(0, agreement)
        agreement
    }

    override suspend fun deliveryById(id: String): Delivery? = locked { deliveryList.firstOrNull { it.id == id } }

    override suspend fun reportDeliveryIssue(id: String, note: String): Delivery? = locked(write = true) {
        if (note.isNotBlank()) notify("Delivery issue", "$id: ${note.trim().take(120)}")
        deliveryList.firstOrNull { it.id == id }
    }

    // --- Warehouse picking

    override suspend fun warehouseNames(): List<String> = warehouses

    override suspend fun pickingOrders(warehouse: String): List<PickingOrder> = locked {
        pickingOrders.filter { it.warehouse == warehouse }
    }

    override suspend fun createPicking(warehouse: String): PickingOrder = locked(write = true) {
        val order = PickingOrder(
            id = "A-${1000 + ++pickingCounter + pickingOrders.size}",
            warehouse = warehouse,
            sku = "SKU-${(1000..9999).random()}",
            quantity = (1..10).random(),
            location = locationMap.keys.random(),
            expectedCode = "SKU-${(1000..9999).random()}",
        )
        pickingOrders += order
        emit(order, "created")
        order
    }

    override suspend fun claimPicking(id: String, user: String): PickingOrder? = locked(write = true) {
        val index = pickingOrders.indexOfFirst { it.id == id }
        if (index < 0) return@locked null
        val order = pickingOrders[index]
        if (order.status != PickingStatus.OPEN) return@locked order
        pickingOrders[index] = order.copy(status = PickingStatus.CLAIMED, assignee = user)
        emit(pickingOrders[index], "claimed")
        pickingOrders[index]
    }

    override suspend fun completePicking(id: String, scannedCode: String): Result<PickingOrder> = locked(write = true) {
        val index = pickingOrders.indexOfFirst { it.id == id }
        if (index < 0) return@locked Result.failure(NoSuchElementException("Unknown order $id"))
        val order = pickingOrders[index]
        if (scannedCode != order.expectedCode) {
            return@locked Result.failure(
                IllegalArgumentException("Scanned $scannedCode does not match ${order.expectedCode}"),
            )
        }
        pickingOrders[index] = order.copy(status = PickingStatus.DONE)
        emit(pickingOrders[index], "done")
        Result.success(pickingOrders[index])
    }

    override fun warehouseEvents(warehouse: String) = warehouseEventFlow.filter { it.warehouse == warehouse }

    private fun emit(order: PickingOrder, type: String) {
        warehouseEventFlow.tryEmit(
            WarehouseEvent(order.warehouse, type, order.id, "Order ${order.id} $type by ${order.assignee ?: "system"}"),
        )
        // The generalized inbox gets picking activity too (title stays language-neutral
        // demo copy, like the warehouse event text above).
        val verb = when (type) {
            "created" -> "created"
            "claimed" -> "claimed by ${order.assignee ?: "someone"}"
            else -> "done"
        }
        notify("Picking order ${order.id}", "Order ${order.id} ($verb) in ${order.warehouse}.")
    }

    // --- Notifications inbox ---

    override suspend fun notifications(user: String): List<Notification> = locked {
        notificationList.reversed()
    }

    override suspend fun clearNotifications(user: String) {
        locked(write = true) { notificationList.clear() }
    }

    override fun notificationEvents(user: String) = notificationFlow

    // --- HR: shift clocking & leave ---

    private var shiftCounter = 0
    private val shiftHistory = mutableListOf<Shift>()
    /** Start instant and minutes already worked before the current pause, per open shift id. */
    private val shiftClock = mutableMapOf<String, Pair<java.time.Instant?, Int>>()
    /** Seeded overtime balances (minutes); closed shifts add to them. */
    private val overtimeBalance = mutableMapOf("E-1" to 750, "E-2" to 320, "E-3" to -90, "E-4" to 1240, "E-5" to 45, "E-6" to 0)
    private val overtimeUsed = mutableMapOf("E-1" to 240, "E-4" to 480)
    private var leaveCounter = 2
    private val leaveList = mutableListOf(
        LeaveRequest("LR-1", "E-1", "Anna Mayer", LeaveType.VACATION, "2026-12-27", "2026-12-31", 3, LeaveStatus.APPROVED),
        LeaveRequest("LR-2", "E-4", "David Rossi", LeaveType.VACATION, "2027-01-12", "2027-01-16", 5, LeaveStatus.PENDING),
    )

    /** Regular daily working time; minutes beyond it count as overtime. */
    private val regularShiftMinutes = 8 * 60

    private fun timestamp(): String =
        java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).format(UTC_MINUTE_FORMATTER)

    private fun openShiftIndex(employeeId: String): Int =
        shiftHistory.indexOfLast { it.employeeId == employeeId && it.status != ShiftStatus.CLOSED }

    private fun workedSoFar(shiftId: String): Int {
        val (since, banked) = shiftClock[shiftId] ?: return 0
        val running = since?.let { java.time.Duration.between(it, java.time.Instant.now()).toMinutes().toInt() } ?: 0
        return banked + running
    }

    override suspend fun employee(id: String): Employee? = employeeList.firstOrNull { it.id == id }

    override suspend fun shifts(employeeId: String): List<Shift> =
        locked {
            shiftHistory.filter { it.employeeId == employeeId }
                .map { if (it.status == ShiftStatus.CLOSED) it else it.copy(workedMinutes = workedSoFar(it.id)) }
                .reversed()
        }

    override suspend fun clockIn(employeeId: String): Shift =
        locked(write = true) {
            val emp = employeeList.firstOrNull { it.id == employeeId }
                ?: throw IllegalArgumentException("Unknown employee $employeeId")
            val index = openShiftIndex(employeeId)
            if (index >= 0) {
                // Clocking in during a pause resumes the shift.
                val open = shiftHistory[index]
                if (open.status == ShiftStatus.PAUSED) {
                    shiftClock[open.id] = java.time.Instant.now() to (shiftClock[open.id]?.second ?: 0)
                    shiftHistory[index] = open.copy(status = ShiftStatus.ACTIVE, pausedAt = "")
                }
                return@locked shiftHistory[index]
            }
            val shift = Shift("SH-${++shiftCounter}", employeeId, emp.name, ShiftStatus.ACTIVE, timestamp())
            shiftClock[shift.id] = java.time.Instant.now() to 0
            shiftHistory += shift
            shift
        }

    override suspend fun clockOut(employeeId: String): Shift? =
        locked(write = true) {
            val index = openShiftIndex(employeeId)
            if (index < 0) return@locked null
            val open = shiftHistory[index]
            val worked = workedSoFar(open.id)
            shiftClock.remove(open.id)
            val overtime = (worked - regularShiftMinutes).coerceAtLeast(0)
            if (overtime > 0) overtimeBalance[employeeId] = (overtimeBalance[employeeId] ?: 0) + overtime
            val closed = open.copy(status = ShiftStatus.CLOSED, workedMinutes = worked, overtimeMinutes = overtime)
            shiftHistory[index] = closed
            closed
        }

    override suspend fun pauseShift(employeeId: String): Shift? =
        locked(write = true) {
            val index = openShiftIndex(employeeId)
            if (index < 0) return@locked null
            val open = shiftHistory[index]
            if (open.status == ShiftStatus.PAUSED) return@locked open
            shiftClock[open.id] = null to workedSoFar(open.id)
            val paused = open.copy(status = ShiftStatus.PAUSED, pausedAt = timestamp())
            shiftHistory[index] = paused
            paused
        }

    override suspend fun overtimeAccount(employeeId: String): OvertimeAccount =
        locked {
            val emp = employeeList.firstOrNull { it.id == employeeId }
                ?: return@locked OvertimeAccount(employeeId, "unknown", 0, 0)
            OvertimeAccount(emp.id, emp.name, overtimeBalance[emp.id] ?: 0, overtimeUsed[emp.id] ?: 0)
        }

    override suspend fun requestLeave(
        employeeId: String,
        type: LeaveType,
        from: String,
        to: String,
        days: Int,
    ): LeaveRequest =
        locked(write = true) {
            val emp = employeeList.firstOrNull { it.id == employeeId }
                ?: throw IllegalArgumentException("Unknown employee $employeeId")
            require(days > 0) { "A leave request needs at least one day" }
            // Sick notes are recorded, not approved.
            val status = if (type == LeaveType.SICK) LeaveStatus.APPROVED else LeaveStatus.PENDING
            val request = LeaveRequest("LR-${++leaveCounter}", employeeId, emp.name, type, from, to, days, status)
            leaveList += request
            notify("Leave request ${request.id}", "${emp.name}: ${type.name.lowercase()} $from - $to ($days days)")
            request
        }

    override suspend fun leaveRequests(employeeId: String): List<LeaveRequest> =
        locked { leaveList.filter { it.employeeId == employeeId }.reversed() }

    override suspend fun allLeaveRequests(): List<LeaveRequest> = locked { leaveList.reversed() }

    override suspend fun approveLeave(id: String): LeaveRequest? = decideLeave(id, LeaveStatus.APPROVED)

    override suspend fun rejectLeave(id: String): LeaveRequest? = decideLeave(id, LeaveStatus.REJECTED)

    private suspend fun decideLeave(id: String, status: LeaveStatus): LeaveRequest? =
        locked(write = true) {
            val index = leaveList.indexOfFirst { it.id == id }
            if (index < 0 || leaveList[index].status != LeaveStatus.PENDING) return@locked leaveList.getOrNull(index)
            val updated = leaveList[index].copy(status = status)
            leaveList[index] = updated
            updated
        }

    // --- Contracts info / packaging & shipping ---

    override suspend fun contactSummary(customerId: String): ContactSummary =
        locked { contactSummariesLocked(listOf(customerId)).single() }

    override suspend fun contactSummaries(customerIds: List<String>): List<ContactSummary> =
        locked { contactSummariesLocked(customerIds) }

    private fun contactSummariesLocked(customerIds: List<String>): List<ContactSummary> {
        if (customerIds.isEmpty()) return emptyList()
        val customersById = customerList.associateBy { it.id }
        val openInvoices = invoiceList
            .filter { it.status != InvoiceStatus.PAID }
            .groupBy { it.customerId }
        val deliveries = deliveryList.groupBy { it.customer }
        val agreements = agreementList.groupBy { it.signer }
        return customerIds.map { id ->
            val customer = customersById[id]
                ?: return@map ContactSummary(id, "Unknown", emptyList(), 0, emptyList(), emptyList())
            val open = openInvoices[id].orEmpty()
            ContactSummary(
                id,
                customer.name,
                open.map { it.id },
                open.sumOf { it.totalCents },
                deliveries[customer.name].orEmpty().map { it.id },
                agreements[customer.name].orEmpty().map { it.id },
            )
        }
    }

    private val shipmentList = mutableListOf<Shipment>()

    override suspend fun boxTypes(): List<BoxType> = boxTypes

    override suspend fun shippingProviders(): List<ShippingProvider> = shippingProviders

    override suspend fun shipments(): List<Shipment> = locked { shipmentList.reversed() }

    override suspend fun createShipment(customerId: String, items: List<String>, boxCode: String, providerId: String): Shipment = locked(write = true) {
        val customer = customerList.firstOrNull { it.id == customerId }
            ?: throw IllegalArgumentException("Unknown customer $customerId")
        val box = boxTypes.firstOrNull { it.code == boxCode }
            ?: throw IllegalArgumentException("Unknown box type $boxCode")
        val provider = shippingProviders.firstOrNull { it.id == providerId }
            ?: throw IllegalArgumentException("Unknown shipping provider $providerId")
        require(items.isNotEmpty()) { "A shipment needs at least one item" }
        val number = ++shipmentCounter
        val shipment = Shipment(
            id = "SHIP-$number",
            customerId = customer.id,
            items = items,
            providerId = provider.id,
            boxCode = box.code,
            tracking = "${provider.id.removePrefix("SRV-")}-${100000 + number}",
            customerName = customer.name,
            priceCents = box.priceCents + provider.priceCents,
        )
        shipmentList += shipment
        notify("Shipment ${shipment.id}", "${customer.name}: ${provider.name}, ${box.label}")
        shipment
    }

    // --- Warehouse ---

    override suspend fun stock(): Map<String, Int> = locked {
        palletMap.values.groupBy { it.sku }.mapValues { (_, pallets) -> pallets.sumOf { it.quantity } }
    }

    override suspend fun pallets(): List<Pallet> = locked { palletMap.values.toList() }

    override suspend fun locations(): List<StorageLocation> = locked {
        locationMap.values.map { it.toModel() }
    }

    override suspend fun receive(sku: String, quantity: Int): Pallet = locked(write = true) {
        Pallet("P-${++palletCounter}", sku, quantity).also { palletMap[it.id] = it }
    }

    override suspend fun putAway(palletId: String, locationCode: String): Result<StorageLocation> =
        locked(write = true) {
            val pallet = palletMap[palletId]
                ?: return@locked Result.failure(NoSuchElementException("Unknown pallet $palletId"))
            val location = locationMap[locationCode]
                ?: return@locked Result.failure(NoSuchElementException("Unknown location $locationCode"))
            if (location.free <= 0) {
                return@locked Result.failure(IllegalStateException("${location.code} is full"))
            }
            pallet.location?.let { previous -> locationMap[previous]?.pallets?.remove(palletId) }
            val updatedPallet = pallet.copy(location = location.code)
            palletMap[palletId] = updatedPallet
            location.pallets.add(palletId)
            Result.success(location.toModel())
        }

    private class MutableLocation(val code: String, val capacity: Int) {
        val pallets = mutableListOf<String>()
        val free: Int get() = capacity - pallets.size
        fun toModel() = StorageLocation(code, capacity, pallets.toList())
    }

    private companion object {
        val IMAGES = listOf(
            "https://picsum.photos/seed/espresso/200/200",
            "https://picsum.photos/seed/cappuccino/200/200",
            "https://picsum.photos/seed/gnocchi/200/200",
            "https://picsum.photos/seed/lasagna/200/200",
        )
    }
}

/** Oldest notifications are dropped beyond this - keeps the demo inbox bounded. */
private const val MAX_NOTIFICATIONS = 100

private val UTC_MINUTE_FORMATTER: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
