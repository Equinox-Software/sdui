package sdui_frontend.backend

import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import sdui_frontend.domain.StorageLocation

/**
 * In-memory backend used by the Vercel deployment (and by tests). Holds demo data for
 * POS, delivery, inhouse and warehouse so every app can be explored without a real
 * database or external services.
 */
class MockBackendApi : BackendApi {

    private val mutex = Mutex()

    private val catalog = listOf(
        Product("espresso", "Espresso", 249, IMAGES[0]),
        Product("cappuccino", "Cappuccino", 329, IMAGES[1]),
        Product("gnocchi", "Gnocchi", 890, IMAGES[2]),
        Product("lasagna", "Lasagna", 990, IMAGES[3]),
    )
    private val cart = linkedMapOf<String, Int>()

    private val deliveryList = mutableListOf(
        Delivery("D-1001", "Müller GmbH", "Hafenstraße 12, Lindau", DeliveryStatus.OPEN),
        Delivery("D-1002", "Café Italia", "Marktplatz 3, Lindau", DeliveryStatus.OPEN),
        Delivery("D-1003", "Hotel Bodensee", "Seepromenade 7, Bregenz", DeliveryStatus.ON_THE_WAY),
        Delivery("D-1004", "Bäckerei Krone", "Bahnhofstraße 1, Ravensburg", DeliveryStatus.DELIVERED),
    )

    private val employeeList = listOf(
        Employee("E-1", "Anna Mayer", "Store manager"),
        Employee("E-2", "Bilal Demir", "Warehouse"),
        Employee("E-3", "Clara Fischer", "Cashier"),
        Employee("E-4", "David Rossi", "Driver"),
    )
    private val taskList = mutableListOf(
        InhouseTask("T-1", "Clean the espresso machine", "E-3", false),
        InhouseTask("T-2", "Reorder milk", null, false),
        InhouseTask("T-3", "Check delivery truck", "E-4", true),
    )

    private val palletMap = linkedMapOf<String, Pallet>()
    private val locationMap = linkedMapOf(
        "A-01-1" to MutableLocation("A-01-1", 2),
        "A-01-2" to MutableLocation("A-01-2", 2),
        "B-02-1" to MutableLocation("B-02-1", 1),
    )
    private var palletCounter = 0
    private var orderCounter = 0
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

    private fun notify(title: String, body: String) {
        val notification = Notification(
            id = "N-${++notificationCounter + 1}",
            title = title,
            body = body,
            createdAt = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")),
        )
        notificationList += notification
        notificationFlow.tryEmit(notification)
    }

    // --- POS ---

    override suspend fun products(): List<Product> = catalog

    override suspend fun cart(): List<CartLine> = mutex.withLock {
        cart.mapNotNull { (id, quantity) ->
            catalog.firstOrNull { it.id == id }?.let { CartLine(it, quantity) }
        }
    }

    override suspend fun addToCart(productId: String) = mutex.withLock {
        if (catalog.any { it.id == productId }) {
            cart[productId] = (cart[productId] ?: 0) + 1
        }
    }

    override suspend fun removeFromCart(productId: String) = mutex.withLock {
        cart.remove(productId)
        Unit
    }

    override suspend fun checkout(payment: String): Order = mutex.withLock {
        val lines = cart.mapNotNull { (id, quantity) ->
            catalog.firstOrNull { it.id == id }?.let { CartLine(it, quantity) }
        }
        cart.clear()
        Order("O-${++orderCounter}", lines, lines.sumOf { it.subtotalCents }, payment)
    }

    // --- Delivery ---

    override suspend fun deliveries(): List<Delivery> = mutex.withLock { deliveryList.toList() }

    override suspend fun advanceDelivery(id: String): Delivery? = mutex.withLock {
        val index = deliveryList.indexOfFirst { it.id == id }
        if (index < 0) return@withLock null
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

    override suspend fun tasks(): List<InhouseTask> = mutex.withLock { taskList.toList() }

    override suspend fun completeTask(id: String): InhouseTask? = mutex.withLock {
        val index = taskList.indexOfFirst { it.id == id }
        if (index < 0) return@withLock null
        taskList[index] = taskList[index].copy(done = true)
        taskList[index]
    }

    // --- Warehouse picking

    override suspend fun warehouseNames(): List<String> = warehouses

    override suspend fun pickingOrders(warehouse: String): List<PickingOrder> = mutex.withLock {
        pickingOrders.filter { it.warehouse == warehouse }
    }

    override suspend fun createPicking(warehouse: String): PickingOrder = mutex.withLock {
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

    override suspend fun claimPicking(id: String, user: String): PickingOrder? = mutex.withLock {
        val index = pickingOrders.indexOfFirst { it.id == id }
        if (index < 0) return@withLock null
        val order = pickingOrders[index]
        if (order.status != PickingStatus.OPEN) return@withLock order
        pickingOrders[index] = order.copy(status = PickingStatus.CLAIMED, assignee = user)
        emit(pickingOrders[index], "claimed")
        pickingOrders[index]
    }

    override suspend fun completePicking(id: String, scannedCode: String): Result<PickingOrder> = mutex.withLock {
        val index = pickingOrders.indexOfFirst { it.id == id }
        if (index < 0) return@withLock Result.failure(NoSuchElementException("Unknown order $id"))
        val order = pickingOrders[index]
        if (scannedCode != order.expectedCode) {
            return@withLock Result.failure(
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

    override suspend fun notifications(user: String): List<Notification> = mutex.withLock {
        notificationList.reversed()
    }

    override suspend fun clearNotifications(user: String) {
        mutex.withLock { notificationList.clear() }
    }

    override fun notificationEvents(user: String) = notificationFlow

    // --- Warehouse ---

    override suspend fun stock(): Map<String, Int> = mutex.withLock {
        palletMap.values.groupBy { it.sku }.mapValues { (_, pallets) -> pallets.sumOf { it.quantity } }
    }

    override suspend fun pallets(): List<Pallet> = mutex.withLock { palletMap.values.toList() }

    override suspend fun locations(): List<StorageLocation> = mutex.withLock {
        locationMap.values.map { it.toModel() }
    }

    override suspend fun receive(sku: String, quantity: Int): Pallet = mutex.withLock {
        Pallet("P-${++palletCounter}", sku, quantity).also { palletMap[it.id] = it }
    }

    override suspend fun putAway(palletId: String, locationCode: String): Result<StorageLocation> =
        mutex.withLock {
            val pallet = palletMap[palletId]
                ?: return@withLock Result.failure(NoSuchElementException("Unknown pallet $palletId"))
            val location = locationMap[locationCode]
                ?: return@withLock Result.failure(NoSuchElementException("Unknown location $locationCode"))
            if (location.free <= 0) {
                return@withLock Result.failure(IllegalStateException("${location.code} is full"))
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
