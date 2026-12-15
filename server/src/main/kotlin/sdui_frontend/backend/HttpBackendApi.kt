package sdui_frontend.backend

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import sdui_frontend.domain.CartLine
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.Employee
import sdui_frontend.domain.InhouseTask
import sdui_frontend.domain.Order
import sdui_frontend.domain.Pallet
import sdui_frontend.domain.PickingOrder
import sdui_frontend.domain.Product
import sdui_frontend.domain.StorageLocation
import sdui_frontend.domain.WarehouseEvent
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import sdui_frontend.domain.Agreement
import sdui_frontend.domain.BoxType
import sdui_frontend.domain.LeaveRequest
import sdui_frontend.domain.LeaveType
import sdui_frontend.domain.OvertimeAccount
import sdui_frontend.domain.Shift
import sdui_frontend.domain.ContactSummary
import sdui_frontend.domain.Customer
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.Invoice
import sdui_frontend.domain.PurchaseOrder
import sdui_frontend.domain.RevenueSummary
import sdui_frontend.domain.Shipment
import sdui_frontend.domain.ShippingProvider
import sdui_frontend.domain.ServiceTicket
import sdui_frontend.domain.StockMovement
import sdui_frontend.domain.Supplier
import sdui_frontend.domain.WorkOrder

class HttpBackendApi(
    private val client: HttpClient,
    private val baseUrl: String,
) : BackendApi {

    private val base = baseUrl.trimEnd('/')

    override suspend fun products(): List<Product> = client.get("$base/api/pos/products").body()

    override suspend fun cart(): List<CartLine> = client.get("$base/api/pos/cart").body()

    override suspend fun product(id: String): Product? =
        runCatching { client.get("$base/api/pos/products/$id").body<Product>() }.getOrNull()

    override suspend fun addToCart(productId: String, quantity: Double, variant: String?) {
        client.post("$base/api/pos/cart/$productId") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("quantity" to quantity, "variant" to variant))
        }
    }

    override suspend fun cartDiscountPercent(): Int =
        runCatching { client.get("$base/api/pos/cart/discount").body<Map<String, Int>>()["percent"] ?: 0 }.getOrDefault(0)

    override suspend fun applyDiscount(code: String): Int =
        runCatching {
            client.post("$base/api/pos/cart/discount") {
                contentType(ContentType.Application.Json)
                setBody(mapOf("code" to code))
            }.body<Map<String, Int>>()["percent"] ?: 0
        }.getOrDefault(0)

    override suspend fun removeFromCart(productId: String) {
        client.post("$base/api/pos/cart/$productId/remove")
    }

    override suspend fun checkout(payment: String, customerId: String?): Order =
        client.post("$base/api/pos/checkout") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("payment" to payment, "customerId" to customerId))
        }.body()

    override suspend fun deliveries(): List<Delivery> = client.get("$base/api/delivery/deliveries").body()

    override suspend fun advanceDelivery(id: String): Delivery? =
        client.post("$base/api/delivery/deliveries/$id/advance").body()

    override suspend fun employees(): List<Employee> = client.get("$base/api/inhouse/employees").body()

    override suspend fun tasks(): List<InhouseTask> = client.get("$base/api/inhouse/tasks").body()

    override suspend fun completeTask(id: String): InhouseTask? =
        client.post("$base/api/inhouse/tasks/$id/complete").body()

    override suspend fun warehouseNames(): List<String> = client.get("$base/api/warehouses").body()

    override suspend fun pickingOrders(warehouse: String): List<PickingOrder> =
        client.get("$base/api/warehouse/picking?warehouse=$warehouse").body()

    override suspend fun createPicking(warehouse: String): PickingOrder =
        client.post("$base/api/warehouse/picking") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("warehouse" to warehouse))
        }.body()

    override suspend fun claimPicking(id: String, user: String): PickingOrder? =
        client.post("$base/api/warehouse/picking/$id/claim").body()

    override suspend fun completePicking(id: String, scannedCode: String): Result<PickingOrder> = runCatching {
        client.post("$base/api/warehouse/picking/$id/complete") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("code" to scannedCode))
        }.body<PickingOrder>()
    }

    override fun warehouseEvents(warehouse: String): kotlinx.coroutines.flow.Flow<WarehouseEvent> =
        kotlinx.coroutines.flow.flow {
            client.sse("$base/api/warehouse/events?warehouse=$warehouse") {
                incoming.collect { event ->
                    event.data?.let { data ->
                        emit(kotlinx.serialization.json.Json.decodeFromString<WarehouseEvent>(data))
                    }
                }
            }
        }

    // Notifications are only implemented by the mock/self-contained backend for now.
    override suspend fun notifications(user: String): List<sdui_frontend.domain.Notification> = emptyList()

    override suspend fun clearNotifications(user: String) = Unit

    override fun notificationEvents(user: String): kotlinx.coroutines.flow.Flow<sdui_frontend.domain.Notification> =
        kotlinx.coroutines.flow.emptyFlow()

    override suspend fun stock(): Map<String, Int> = client.get("$base/api/warehouse/stock").body()

    override suspend fun pallets(): List<Pallet> = client.get("$base/api/warehouse/pallets").body()

    override suspend fun locations(): List<StorageLocation> = client.get("$base/api/warehouse/locations").body()

    override suspend fun receive(sku: String, quantity: Int): Pallet =
        client.post("$base/api/warehouse/pallets") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("sku" to sku, "quantity" to quantity))
        }.body()

    override suspend fun putAway(palletId: String, locationCode: String): Result<StorageLocation> =
        runCatching {
            client.post("$base/api/warehouse/putaway") {
                contentType(ContentType.Application.Json)
                setBody(mapOf("pallet" to palletId, "location" to locationCode))
            }.body<StorageLocation>()
        }

    // Customers
    override suspend fun customers(): List<Customer> = client.get("$base/api/customers").body()
    override suspend fun customer(id: String): Customer? =
        runCatching { client.get("$base/api/customers/$id").body<Customer>() }.getOrNull()
    override suspend fun searchCustomers(query: String): List<Customer> =
        client.get("$base/api/customers?search=${kotlinx.serialization.json.JsonPrimitive(query)}").body()
    override suspend fun createCustomer(name: String, email: String, phone: String, address: String, city: String): Customer =
        client.post("$base/api/customers") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("name" to name, "email" to email, "phone" to phone, "address" to address, "city" to city))
        }.body()
    override suspend fun updateCustomer(id: String, email: String, phone: String, address: String, city: String): Customer? =
        client.post("$base/api/customers/$id/update") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("email" to email, "phone" to phone, "address" to address, "city" to city))
        }.body()
    override suspend fun addCustomerNote(id: String, note: String): Customer? =
        client.post("$base/api/customers/$id/notes") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("note" to note))
        }.body()

    // Revenue / invoices
    override suspend fun invoices(): List<Invoice> = client.get("$base/api/revenue/invoices").body()
    override suspend fun invoice(id: String): Invoice? =
        runCatching { client.get("$base/api/revenue/invoices/$id").body<Invoice>() }.getOrNull()
    override suspend fun recordPayment(id: String): Invoice? =
        client.post("$base/api/revenue/invoices/$id/pay").body()
    override suspend fun sendReminder(id: String): Invoice? =
        client.post("$base/api/revenue/invoices/$id/remind").body()
    override suspend fun revenueSummary(): RevenueSummary =
        runCatching { client.get("$base/api/revenue/summary").body<RevenueSummary>() }
            .getOrDefault(RevenueSummary(0, 0, 0, 0, 0, 0, 0, emptyList()))
    override suspend fun exportInvoicesCsv(): String =
        runCatching { client.get("$base/api/revenue/export.csv").body<String>() }.getOrDefault("")

    // Inventory
    override suspend fun inventoryItems(): List<InventoryItem> = client.get("$base/api/inventory").body()
    override suspend fun inventoryItem(sku: String): InventoryItem? =
        runCatching { client.get("$base/api/inventory/$sku").body<InventoryItem>() }.getOrNull()
    override suspend fun stockMovements(sku: String): List<StockMovement> =
        runCatching { client.get("$base/api/inventory/$sku/movements").body<List<StockMovement>>() }.getOrDefault(emptyList())
    override suspend fun adjustStock(sku: String, delta: Int, reason: String): InventoryItem? =
        client.post("$base/api/inventory/$sku/adjust") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("delta" to delta, "reason" to reason))
        }.body()
    override suspend fun reserveStock(sku: String, quantity: Int, release: Boolean): InventoryItem? =
        client.post("$base/api/inventory/$sku/reserve") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("quantity" to quantity, "release" to release))
        }.body()
    override suspend fun transferStock(sku: String, toWarehouse: String, quantity: Int, fromWarehouse: String): InventoryItem? =
        client.post("$base/api/inventory/$sku/transfer") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("to" to toWarehouse, "quantity" to quantity, "from" to fromWarehouse))
        }.body()

    // Purchasing
    override suspend fun suppliers(): List<Supplier> = client.get("$base/api/purchasing/suppliers").body()
    override suspend fun purchaseOrders(): List<PurchaseOrder> = client.get("$base/api/purchasing/orders").body()
    override suspend fun purchaseOrder(id: String): PurchaseOrder? =
        runCatching { client.get("$base/api/purchasing/orders/$id").body<PurchaseOrder>() }.getOrNull()
    override suspend fun receivePurchaseOrder(id: String, quantity: Int): PurchaseOrder? =
        client.post("$base/api/purchasing/orders/$id/receive") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("quantity" to quantity))
        }.body()

    // Production
    override suspend fun workOrders(): List<WorkOrder> = client.get("$base/api/production/orders").body()
    override suspend fun workOrder(id: String): WorkOrder? =
        runCatching { client.get("$base/api/production/orders/$id").body<WorkOrder>() }.getOrNull()
    override suspend fun advanceWorkOrder(id: String): WorkOrder? =
        client.post("$base/api/production/orders/$id/advance").body()
    override suspend fun assignWorkOrder(id: String, assignee: String): WorkOrder? =
        client.post("$base/api/production/orders/$id/assign") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("assignee" to assignee))
        }.body()
    override suspend fun reportWorkOrderIssue(id: String, note: String): WorkOrder? =
        client.post("$base/api/production/orders/$id/issues") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("note" to note))
        }.body()

    // Service
    override suspend fun serviceTickets(): List<ServiceTicket> = client.get("$base/api/service/tickets").body()
    override suspend fun serviceTicket(id: String): ServiceTicket? =
        runCatching { client.get("$base/api/service/tickets/$id").body<ServiceTicket>() }.getOrNull()
    override suspend fun scheduleService(id: String, dateLabel: String, technician: String): ServiceTicket? =
        client.post("$base/api/service/tickets/$id/schedule") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("date" to dateLabel, "technician" to technician))
        }.body()
    override suspend fun startService(id: String): ServiceTicket? =
        client.post("$base/api/service/tickets/$id/start").body()
    override suspend fun completeService(id: String): ServiceTicket? =
        client.post("$base/api/service/tickets/$id/complete").body()

    override suspend fun addTask(title: String, assignee: String?, dueLabel: String): InhouseTask? =
        client.post("$base/api/inhouse/tasks") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("title" to title, "assignee" to assignee, "due" to dueLabel))
        }.body()

    override suspend fun agreements(): List<Agreement> = client.get("$base/api/contracts").body()
    override suspend fun recordAgreement(signer: String): Agreement =
        client.post("$base/api/contracts") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("signer" to signer))
        }.body()

    override suspend fun deliveryById(id: String): Delivery? =
        runCatching { client.get("$base/api/delivery/deliveries/$id").body<Delivery>() }.getOrNull()

    // HR: shift clocking & leave
    override suspend fun employee(id: String): Employee? =
        runCatching { client.get("$base/api/hr/employees/$id").body<Employee>() }.getOrNull()

    override suspend fun shifts(employeeId: String): List<Shift> =
        client.get("$base/api/hr/employees/$employeeId/shifts").body()

    override suspend fun clockIn(employeeId: String): Shift =
        client.post("$base/api/hr/employees/$employeeId/clock-in").body()

    override suspend fun clockOut(employeeId: String): Shift? =
        runCatching { client.post("$base/api/hr/employees/$employeeId/clock-out").body<Shift>() }.getOrNull()

    override suspend fun pauseShift(employeeId: String): Shift? =
        runCatching { client.post("$base/api/hr/employees/$employeeId/pause").body<Shift>() }.getOrNull()

    override suspend fun overtimeAccount(employeeId: String): OvertimeAccount =
        runCatching { client.get("$base/api/hr/employees/$employeeId/overtime").body<OvertimeAccount>() }
            .getOrDefault(OvertimeAccount(employeeId, "unknown", 0, 0))

    override suspend fun requestLeave(
        employeeId: String,
        type: LeaveType,
        from: String,
        to: String,
        days: Int,
    ): LeaveRequest =
        client.post("$base/api/hr/employees/$employeeId/leave") {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("type", type.name)
                    put("from", from)
                    put("to", to)
                    put("days", days)
                },
            )
        }.body()

    override suspend fun leaveRequests(employeeId: String): List<LeaveRequest> =
        client.get("$base/api/hr/employees/$employeeId/leave-requests").body()

    override suspend fun allLeaveRequests(): List<LeaveRequest> =
        client.get("$base/api/hr/leave-requests").body()

    override suspend fun approveLeave(id: String): LeaveRequest? =
        runCatching { client.post("$base/api/hr/leave-requests/$id/approve").body<LeaveRequest>() }.getOrNull()

    override suspend fun rejectLeave(id: String): LeaveRequest? =
        runCatching { client.post("$base/api/hr/leave-requests/$id/reject").body<LeaveRequest>() }.getOrNull()

    // --- Contracts info ---
    override suspend fun contactSummary(customerId: String): ContactSummary =
        client.get("$base/api/contracts/$customerId/summary").body()

    // --- Packaging & shipping ---
    override suspend fun boxTypes(): List<BoxType> = client.get("$base/api/packaging/box-types").body()
    override suspend fun shippingProviders(): List<ShippingProvider> =
        client.get("$base/api/packaging/shipping-providers").body()

    override suspend fun shipments(): List<Shipment> = client.get("$base/api/packaging/shipments").body()

    override suspend fun createShipment(customerId: String, items: List<String>, boxCode: String, providerId: String): Shipment =
        client.post("$base/api/packaging/shipments") {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("customerId", customerId)
                    putJsonArray("items") { items.forEach { add(it) } }
                    put("box", boxCode)
                    put("provider", providerId)
                },
            )
        }.body()
}
