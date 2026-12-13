package sdui_frontend.domain

import kotlinx.serialization.Serializable

@Serializable
data class Product(
    val id: String,
    val name: String,
    val priceCents: Int,
    val imageUrl: String,
) {
    val price: String get() = priceCents.toEuro()
}

@Serializable
data class CartLine(val product: Product, val quantity: Int) {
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
)

@Serializable
data class Employee(val id: String, val name: String, val role: String)

@Serializable
data class InhouseTask(val id: String, val title: String, val assignee: String?, val done: Boolean)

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

fun Int.toEuro(): String = "%.2f €".format(this / 100.0)
