package sdui_frontend.backend

import sdui_frontend.domain.CartLine
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.Employee
import sdui_frontend.domain.InhouseTask
import sdui_frontend.domain.Order
import sdui_frontend.domain.Pallet
import sdui_frontend.domain.PickingOrder
import sdui_frontend.domain.Product
import sdui_frontend.domain.PurchaseOrder
import sdui_frontend.domain.RevenueSummary
import sdui_frontend.domain.ServiceTicket
import sdui_frontend.domain.StorageLocation
import sdui_frontend.domain.Notification
import sdui_frontend.domain.OvertimeAccount
import sdui_frontend.domain.Shift
import sdui_frontend.domain.WarehouseEvent
import sdui_frontend.domain.Agreement
import sdui_frontend.domain.BoxType
import sdui_frontend.domain.ContactSummary
import sdui_frontend.domain.Customer
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.Invoice
import sdui_frontend.domain.LeaveRequest
import sdui_frontend.domain.LeaveType
import sdui_frontend.domain.Shipment
import sdui_frontend.domain.ShippingProvider
import sdui_frontend.domain.StockMovement
import sdui_frontend.domain.Supplier
import sdui_frontend.domain.WorkOrder

/**
 * Everything the example pages need from a backend. The Vercel deployment uses
 * [MockBackendApi]; a real backend can be plugged in through [HttpBackendApi].
 */
interface BackendApi {

    /**
     * Monotonic counter that changes on every state mutation of an in-process
     * backend; -1 when the backend cannot report revisions (external HTTP
     * backends), which disables rendered-page caching.
     */
    val stateRevision: Long get() = -1L

    // POS
    suspend fun products(): List<Product>
    suspend fun product(id: String): Product?
    suspend fun cart(): List<CartLine>
    /** [quantity] in the article's unit: whole pieces or fractional meters. */
    suspend fun addToCart(productId: String, quantity: Double = 1.0, variant: String? = null)
    suspend fun removeFromCart(productId: String)
    /** Currently applied cart discount in percent (0 = none). */
    suspend fun cartDiscountPercent(): Int = 0
    /** Applies a discount code; returns the applied percent (0 = code unknown). */
    suspend fun applyDiscount(code: String): Int = 0
    suspend fun checkout(payment: String, customerId: String? = null): Order

    // Delivery
    suspend fun deliveries(): List<Delivery>
    suspend fun advanceDelivery(id: String): Delivery?
    suspend fun deliveryById(id: String): Delivery? = null
    suspend fun reportDeliveryIssue(id: String, note: String): Delivery? = deliveryById(id)

    // Inhouse
    suspend fun employees(): List<Employee>
    suspend fun tasks(): List<InhouseTask>
    suspend fun completeTask(id: String): InhouseTask?
    suspend fun addTask(title: String, assignee: String?, dueLabel: String): InhouseTask?

    // Warehouse picking
    suspend fun warehouseNames(): List<String>
    suspend fun pickingOrders(warehouse: String): List<PickingOrder>
    suspend fun createPicking(warehouse: String): PickingOrder
    suspend fun claimPicking(id: String, user: String): PickingOrder?
    suspend fun completePicking(id: String, scannedCode: String): Result<PickingOrder>
    fun warehouseEvents(warehouse: String): kotlinx.coroutines.flow.Flow<WarehouseEvent>

    // Notifications inbox (generalizes the per-warehouse event stream)
    suspend fun notifications(user: String): List<Notification>
    suspend fun clearNotifications(user: String)
    fun notificationEvents(user: String): kotlinx.coroutines.flow.Flow<Notification>

    // Warehouse
    suspend fun stock(): Map<String, Int>
    suspend fun pallets(): List<Pallet>
    suspend fun locations(): List<StorageLocation>
    suspend fun receive(sku: String, quantity: Int): Pallet
    suspend fun putAway(palletId: String, locationCode: String): Result<StorageLocation>

    // Customers (CRM + POS checkout selection)
    suspend fun customers(): List<Customer>
    suspend fun customer(id: String): Customer?
    suspend fun searchCustomers(query: String): List<Customer>
    suspend fun createCustomer(name: String, email: String, phone: String, address: String, city: String): Customer
    suspend fun updateCustomer(id: String, email: String, phone: String, address: String, city: String): Customer?
    suspend fun addCustomerNote(id: String, note: String): Customer?

    // Revenue / invoices
    suspend fun invoices(): List<Invoice>
    suspend fun invoice(id: String): Invoice?
    suspend fun recordPayment(id: String): Invoice?
    suspend fun sendReminder(id: String): Invoice?
    suspend fun revenueSummary(): RevenueSummary
    suspend fun exportInvoicesCsv(): String

    // Inventory
    suspend fun inventoryItems(): List<InventoryItem>
    suspend fun inventoryItem(sku: String): InventoryItem?
    suspend fun stockMovements(sku: String): List<StockMovement>
    suspend fun adjustStock(sku: String, delta: Int, reason: String): InventoryItem?
    suspend fun reserveStock(sku: String, quantity: Int, release: Boolean): InventoryItem?
    suspend fun transferStock(sku: String, toWarehouse: String, quantity: Int, fromWarehouse: String): InventoryItem?

    // Purchasing
    suspend fun suppliers(): List<Supplier>
    suspend fun purchaseOrders(): List<PurchaseOrder>
    suspend fun purchaseOrder(id: String): PurchaseOrder?
    suspend fun receivePurchaseOrder(id: String, quantity: Int): PurchaseOrder?

    // Production / workshop
    suspend fun workOrders(): List<WorkOrder>
    suspend fun workOrder(id: String): WorkOrder?
    suspend fun advanceWorkOrder(id: String): WorkOrder?
    suspend fun assignWorkOrder(id: String, assignee: String): WorkOrder?
    suspend fun reportWorkOrderIssue(id: String, note: String): WorkOrder?

    // Service & repairs
    suspend fun serviceTickets(): List<ServiceTicket>
    suspend fun serviceTicket(id: String): ServiceTicket?
    suspend fun scheduleService(id: String, dateLabel: String, technician: String): ServiceTicket?
    suspend fun startService(id: String): ServiceTicket?
    suspend fun completeService(id: String): ServiceTicket?

    // HR: shift clocking & leave
    suspend fun employee(id: String): Employee?
    suspend fun shifts(employeeId: String): List<Shift>
    suspend fun clockIn(employeeId: String): Shift
    suspend fun clockOut(employeeId: String): Shift?
    suspend fun pauseShift(employeeId: String): Shift?
    suspend fun overtimeAccount(employeeId: String): OvertimeAccount
    suspend fun requestLeave(
        employeeId: String,
        type: LeaveType,
        from: String,
        to: String,
        days: Int,
    ): LeaveRequest
    suspend fun leaveRequests(employeeId: String): List<LeaveRequest>
    suspend fun allLeaveRequests(): List<LeaveRequest>
    suspend fun approveLeave(id: String): LeaveRequest?
    suspend fun rejectLeave(id: String): LeaveRequest?

    // Contracts
    suspend fun agreements(): List<Agreement>
    suspend fun recordAgreement(signer: String): Agreement
    suspend fun contactSummary(customerId: String): ContactSummary
    suspend fun contactSummaries(customerIds: List<String>): List<ContactSummary> =
        customerIds.map { contactSummary(it) }

    // Packaging & shipping
    suspend fun boxTypes(): List<BoxType>
    suspend fun shippingProviders(): List<ShippingProvider>
    suspend fun shipments(): List<Shipment>
    suspend fun createShipment(customerId: String, items: List<String>, boxCode: String, providerId: String): Shipment
}
