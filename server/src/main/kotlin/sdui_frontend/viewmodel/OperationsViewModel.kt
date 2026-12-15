package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.Agreement
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.Employee
import sdui_frontend.domain.InhouseTask
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.Notification
import sdui_frontend.domain.PurchaseOrder
import sdui_frontend.domain.ServiceTicket
import sdui_frontend.domain.Supplier
import sdui_frontend.domain.WorkOrder
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel
import sdui_frontend.ui.viewport.ViewportBucket

// --- Delivery list ---

data class DeliveryUiState(val deliveries: List<Delivery>)

class DeliveryViewModel(private val api: BackendApi) : PageViewModel<DeliveryUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): DeliveryUiState {
        input.stringOrNull("advance")?.let { api.advanceDelivery(it) }
        return DeliveryUiState(deliveries = api.deliveries())
    }
}

// --- Delivery detail ---

data class DeliveryDetailUiState(
    val delivery: Delivery?,
    val viewport: ViewportBucket,
)

class DeliveryDetailViewModel(private val api: BackendApi) : PageViewModel<DeliveryDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): DeliveryDetailUiState {
        val id = input.stringOrNull("id")
        if (input.has("advance") && id != null) api.advanceDelivery(id)
        if (input.has("issue") && id != null) {
            api.reportDeliveryIssue(id, input.string("delivery-issue"))
        }
        return DeliveryDetailUiState(
            delivery = id?.let { api.deliveryById(it) },
            viewport = context.viewport,
        )
    }
}

// --- Inhouse team & tasks ---

data class InhouseUiState(
    val employees: List<Employee>,
    val tasks: List<InhouseTask>,
)

class InhouseViewModel(private val api: BackendApi) : PageViewModel<InhouseUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): InhouseUiState {
        input.stringOrNull("done")?.let { api.completeTask(it) }
        val employees = api.employees()
        if (input.has("add")) {
            api.addTask(
                title = input.string("task-title"),
                // Untouched dropdowns arrive empty from older clients; the
                // page displayed the first employee as selected.
                assignee = input.stringOrBlank("task-assignee") ?: employees.firstOrNull()?.id,
                dueLabel = input.string("task-due"),
            )
        }
        return InhouseUiState(employees = employees, tasks = api.tasks())
    }
}

// --- Production ---

data class ProductionUiState(val orders: List<WorkOrder>)

class ProductionViewModel(private val api: BackendApi) : PageViewModel<ProductionUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): ProductionUiState =
        ProductionUiState(orders = api.workOrders())
}

data class WorkOrderDetailUiState(val order: WorkOrder?)

class WorkOrderDetailViewModel(private val api: BackendApi) : PageViewModel<WorkOrderDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): WorkOrderDetailUiState {
        val id = input.stringOrNull("id")
        if (id != null && input.has("advance")) api.advanceWorkOrder(id)
        if (id != null && input.has("assign")) {
            // Untouched dropdowns arrive empty from older clients; keep the
            // current assignee (or the displayed default) instead of clearing it.
            val current = api.workOrder(id)
            val assignee = input.stringOrBlank("wo-assignee")
                ?: current?.assignee?.takeIf { it.isNotBlank() }
                ?: "Marta Klein"
            api.assignWorkOrder(id, assignee)
        }
        if (id != null && input.has("issue")) {
            api.reportWorkOrderIssue(id, input.string("wo-issue"))
        }
        return WorkOrderDetailUiState(order = id?.let { api.workOrder(it) })
    }
}

// --- Purchasing ---

data class PurchasingUiState(
    val orders: List<PurchaseOrder>,
    val suppliers: List<Supplier>,
)

class PurchasingViewModel(private val api: BackendApi) : PageViewModel<PurchasingUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): PurchasingUiState =
        PurchasingUiState(orders = api.purchaseOrders(), suppliers = api.suppliers())
}

data class PurchaseOrderDetailUiState(
    val order: PurchaseOrder?,
    val stockItem: InventoryItem?,
)

class PurchaseOrderDetailViewModel(private val api: BackendApi) : PageViewModel<PurchaseOrderDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): PurchaseOrderDetailUiState {
        val id = input.stringOrNull("id")
        if (id != null && input.has("receive")) {
            api.receivePurchaseOrder(id, input.int("receive-qty", 1))
        }
        val order = id?.let { api.purchaseOrder(it) }
        return PurchaseOrderDetailUiState(
            order = order,
            stockItem = order?.let { api.inventoryItem(it.sku) },
        )
    }
}

// --- Service & repairs ---

data class ServiceUiState(val tickets: List<ServiceTicket>)

class ServiceViewModel(private val api: BackendApi) : PageViewModel<ServiceUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): ServiceUiState =
        ServiceUiState(tickets = api.serviceTickets())
}

data class ServiceDetailUiState(val ticket: ServiceTicket?)

class ServiceDetailViewModel(private val api: BackendApi) : PageViewModel<ServiceDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): ServiceDetailUiState {
        val id = input.stringOrNull("id")
        if (id != null && input.has("schedule")) {
            val ticket = api.serviceTicket(id)
            api.scheduleService(
                id = id,
                dateLabel = input.stringOrBlank("svc-date") ?: ticket?.dueLabel.orEmpty(),
                // Untouched dropdowns arrive empty from older clients; the
                // page displayed the current (or first) technician.
                technician = input.stringOrBlank("svc-tech")
                    ?: ticket?.technician?.takeIf { it.isNotBlank() }
                    ?: "Jonas Weber",
            )
        }
        if (id != null && input.has("start")) api.startService(id)
        if (id != null && input.has("complete")) api.completeService(id)
        return ServiceDetailUiState(ticket = id?.let { api.serviceTicket(it) })
    }
}

// --- Contracts list ---

data class AgreementsUiState(val agreements: List<Agreement>)

class AgreementsViewModel(private val api: BackendApi) : PageViewModel<AgreementsUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): AgreementsUiState =
        AgreementsUiState(agreements = api.agreements())
}

// --- Notifications inbox ---

data class NotificationsUiState(val notifications: List<Notification>)

/**
 * The inbox for the signed-in user. The `notifications/clear` route sends
 * the `clear` intent; the plain route just loads.
 */
class NotificationsViewModel(private val api: BackendApi) : PageViewModel<NotificationsUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): NotificationsUiState {
        val username = context.username.orEmpty()
        if (input.has("clear")) api.clearNotifications(username)
        return NotificationsUiState(notifications = api.notifications(username))
    }
}
