package sdui_frontend.domain

import kotlinx.serialization.Serializable
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToInt

/** How an article is sold: single pieces or cut-to-length by the meter. */
@Serializable
enum class ProductUnit { PIECE, METER }

@Serializable
data class Product(
    val id: String,
    val name: String,
    /** Price per [unit] (per piece or per meter). */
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
    /** Sold by the piece (default) or by the meter (fabric, veneer, cables). */
    val unit: ProductUnit = ProductUnit.PIECE,
) {
    val price: String get() = priceCents.toEuro()
    val articleLabel: String get() = if (articleNo.isBlank()) "" else "$articleNo · Rev. $version"

    /** Whole pieces are discrete; meters can be fractional. */
    fun normalizeQuantity(quantity: Double): Double =
        if (unit == ProductUnit.PIECE) quantity.roundToInt().coerceAtLeast(1).toDouble()
        else quantity.coerceAtLeast(0.1)
}

@Serializable
data class CartLine(val product: Product, val quantity: Double, val variant: String? = null) {
    val subtotalCents: Int get() = (product.priceCents * quantity).roundToInt()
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
data class InvoiceLine(
    val name: String,
    val quantity: Double,
    /** Price per [unit]. */
    val priceCents: Int,
    val unit: ProductUnit = ProductUnit.PIECE,
) {
    val totalCents: Int get() = (priceCents * quantity).roundToInt()
}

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

/** A box type used for packing goods before shipping. */
@Serializable
data class BoxType(
    val code: String,
    val label: String,
    val maxWeightKg: Int,
    val priceCents: Int,
)

/** Kind of carrier: freight forwarder, parcel post or courier. */
@Serializable
enum class ShippingType { SPEDITION, POSTAL, COURIER, EXPRESS }

/** A shipping provider (freight forwarder, postal, courier, ...). */

@Serializable
data class ShippingProvider(
    val id: String,
    val name: String,
    val type: ShippingType,
    val priceCents: Int,
    val rating: Int = 5,
)

@Serializable
data class Shipment(
    val id: String,
    val customerId: String,
    val items: List<String>,
    val providerId: String,
    val boxCode: String,
    val tracking: String,
    val customerName: String = "",
    /** Box plus carrier price. */
    val priceCents: Int = 0,
)

/** Consolidated customer overview used by the info center (contracts + invoices + deliveries). */
@Serializable
data class ContactSummary(
    val customerId: String,
    val name: String,
    val openInvoices: List<String>,
    val openTotalCents: Int,
    val deliveries: List<String>,
    val agreements: List<String>,
)

/** Time-keeping shift for an employee: ACTIVE, PAUSED or CLOSED (clocked out). */
@Serializable
enum class ShiftStatus { ACTIVE, PAUSED, CLOSED }

@Serializable
data class Shift(
    val id: String,
    val employeeId: String,
    val employeeName: String,
    val status: ShiftStatus,
    val startedAt: String,
    val pausedAt: String = "",
    val workedMinutes: Int = 0,
    val overtimeMinutes: Int = 0,
)

/** Type of leave an employee can request. */
@Serializable
enum class LeaveType { VACATION, SICK }

/** A leave request for an employee (approved / rejected / pending). */
@Serializable
enum class LeaveStatus { PENDING, APPROVED, REJECTED }

@Serializable
data class LeaveRequest(
    val id: String,
    val employeeId: String,
    val employeeName: String,
    val type: LeaveType,
    val from: String,
    val to: String,
    val days: Int,
    val status: LeaveStatus,
)

/** Accumulated overtime account for an employee. */
@Serializable
data class OvertimeAccount(
    val employeeId: String,
    val employeeName: String,
    val balanceMinutes: Int,
    val usedMinutes: Int,
)

private class EuroLocaleState {
    var locale: Locale? = null
    var separator: Char = '.'
    var fast: Boolean = true
}

private val euroLocale = ThreadLocal.withInitial { EuroLocaleState() }

fun Int.toEuro(): String {
    val cache = euroLocale.get()
    val locale = Locale.getDefault()
    if (cache.locale != locale) {
        val symbols = DecimalFormatSymbols.getInstance(locale)
        cache.locale = locale
        cache.separator = symbols.decimalSeparator
        // Match Formatter for the common locales; exotic numbering/sign conventions fall back.
        cache.fast = symbols.zeroDigit == '0' && symbols.minusSign == '-' &&
            (symbols.decimalSeparator == '.' || symbols.decimalSeparator == ',')
    }
    if (!cache.fast) return "%.2f €".format(this / 100.0)
    val value = this.toLong()
    val negative = value < 0
    val abs = if (negative) -value else value
    val out = StringBuilder(14)
    if (negative) out.append('-')
    out.append(abs / 100)
    out.append(cache.separator)
    val cents = (abs % 100).toInt()
    if (cents < 10) out.append('0')
    out.append(cents)
    out.append(' ').append('€')
    return out.toString()
}

/**
 * Quantity as shown to users: whole numbers plain ("2"), fractions with up to
 * two decimals and a comma ("2,5" / "1,25") - locale-independent on purpose.
 */
fun Double.toQuantityLabel(): String {
    val hundredths = kotlin.math.round(this * 100).toInt()
    val whole = hundredths / 100
    val fraction = hundredths % 100
    return when {
        fraction == 0 -> whole.toString()
        fraction % 10 == 0 -> "$whole,${fraction / 10}"
        else -> "$whole,${fraction.toString().padStart(2, '0')}"
    }
}
