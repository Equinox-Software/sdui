package sdui_frontend.domain

import kotlinx.serialization.Serializable

@Serializable
data class Product(
    val id: String,
    val name: String,
    val priceCents: Int,
    val imageUrl: String,
    /** Article number incl. variant, e.g. "5766/00". */
    val articleNo: String = "",
    /** Article revision/version, e.g. "C". */
    val version: String = "A",
    /** Collection/room this article belongs to (POS filter chips). */
    val department: String = "Living",
    /** "product" or "service" (bookable service articles). */
    val kind: String = "product",
    /** Short factual detail line (dimensions/material). */
    val detail: String = "",
) {
    val price: String get() = priceCents.toEuro()
    val articleLabel: String get() = if (articleNo.isBlank()) "" else "$articleNo · Rev. $version"
}

@Serializable
data class CartLine(val product: Product, val quantity: Int, val variant: String? = null) {
    val subtotalCents: Int get() = product.priceCents * quantity
}

@Serializable
data class Order(
    val id: String,
    val lines: List<CartLine>,
    val totalCents: Int,
    val payment: String,
) {
    val total: String get() = totalCents.toEuro()
}

@Serializable
enum class DeliveryStatus { OPEN, ON_THE_WAY, DELIVERED }

@Serializable
data class Delivery(
    val id: String,
    val customer: String,
    val address: String,
    val status: DeliveryStatus,
    val phone: String = "",
    val windowLabel: String = "",
    val items: List<String> = emptyList(),
    val assembly: Boolean = false,
    val driver: String = "",
)

@Serializable
data class Employee(val id: String, val name: String, val role: String)

@Serializable
data class InhouseTask(
    val id: String,
    val title: String,
    val assignee: String?,
    val done: Boolean,
    val dueLabel: String = "",
)

@Serializable
data class Pallet(val id: String, val sku: String, val quantity: Int, val location: String? = null)

@Serializable
data class StorageLocation(val code: String, val capacity: Int, val pallets: List<String>) {
    val free: Int get() = capacity - pallets.size
}

/** One entry in a user's notification inbox. */
@Serializable
data class Notification(
    val id: String,
    val title: String,
    val body: String,
    /** Display timestamp (server-local, already formatted). */
    val createdAt: String,
)

/** A customer of the furniture store (CRM + POS checkout). */
@Serializable
data class Customer(
    val id: String,
    val name: String,
    val email: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    val notes: List<String> = emptyList(),
)

@Serializable
data class InvoiceLine(val name: String, val quantity: Int, val priceCents: Int)

@Serializable
enum class InvoiceStatus { PAID, OPEN, OVERDUE }

@Serializable
data class Invoice(
    val id: String,
    val customerId: String,
    val customerName: String,
    val totalCents: Int,
    val status: InvoiceStatus,
    val issuedLabel: String,
    val dueLabel: String,
    val department: String,
    val payment: String = "on-delivery",
    val reminderSent: Boolean = false,
    val issuedDaysAgo: Int = 0,
    val lines: List<InvoiceLine> = emptyList(),
) {
    val total: String get() = totalCents.toEuro()
}

@Serializable
data class RevenueSummary(
    val todayCents: Int,
    val weekCents: Int,
    val monthCents: Int,
    val openCents: Int,
    val overdueCents: Int,
    val paidCount: Int,
    val openCount: Int,
    /** Department totals for the chart (label = department, value = cents). */
    val byDepartment: List<Pair<String, Int>>,
)

/** One stocked article in the inventory app (finished goods and materials). */
@Serializable
data class InventoryItem(
    val sku: String,
    val name: String,
    val department: String,
    val warehouse: String,
    val location: String,
    val onHand: Int,
    val reserved: Int = 0,
    val reorderLevel: Int = 0,
    val supplierId: String = "",
) {
    val available: Int get() = onHand - reserved
    val low: Boolean get() = available <= reorderLevel
}

@Serializable
data class StockMovement(
    val id: String,
    val sku: String,
    val kind: String,
    val quantity: Int,
    val detail: String,
    val atLabel: String,
)

@Serializable
data class Supplier(
    val id: String,
    val name: String,
    val city: String = "",
    val leadDays: Int = 7,
    val rating: Int = 5,
)

@Serializable
enum class PurchaseStatus { OPEN, PARTIAL, RECEIVED }

@Serializable
data class PurchaseOrder(
    val id: String,
    val supplierId: String,
    val supplierName: String,
    val sku: String,
    val quantity: Int,
    val received: Int = 0,
    val dueLabel: String = "",
) {
    val status: PurchaseStatus
        get() = when {
            received >= quantity -> PurchaseStatus.RECEIVED
            received > 0 -> PurchaseStatus.PARTIAL
            else -> PurchaseStatus.OPEN
        }
}

@Serializable
enum class ProductionStage { PLANNED, CUTTING, ASSEMBLY, QUALITY, PACKED }

@Serializable
data class WorkOrder(
    val id: String,
    val title: String,
    val customer: String,
    val sku: String,
    val stage: ProductionStage,
    val assignee: String = "",
    val dueLabel: String = "",
    val progress: Int = 0,
    val materials: List<String> = emptyList(),
)

@Serializable
enum class ServiceStatus { OPEN, SCHEDULED, IN_PROGRESS, DONE }

@Serializable
data class ServiceTicket(
    val id: String,
    val customerId: String,
    val customerName: String,
    val title: String,
    val detail: String = "",
    val priority: String = "Normal",
    val status: ServiceStatus = ServiceStatus.OPEN,
    val technician: String = "",
    val dueLabel: String = "",
    val parts: List<String> = emptyList(),
)

/** A signed (or pending) customer agreement shown in the contract app. */
@Serializable
data class Agreement(
    val id: String,
    val signer: String,
    val title: String,
    val dateLabel: String,
    val signed: Boolean,
)

fun Int.toEuro(): String = "%.2f €".format(this / 100.0)
