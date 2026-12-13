package sdui_frontend.domain

import kotlinx.serialization.Serializable

enum class PickingStatus { OPEN, CLAIMED, DONE }

/** An outbound (put-away/retrieval) order: goods to pick from a storage location. */
@Serializable
data class PickingOrder(
    val id: String,
    val warehouse: String,
    val sku: String,
    val quantity: Int,
    val location: String,
    val expectedCode: String,
    val status: PickingStatus = PickingStatus.OPEN,
    val assignee: String? = null,
)

/** Live event pushed to warehouse clients over SSE. */
@Serializable
data class WarehouseEvent(
    val warehouse: String,
    val type: String,
    val orderId: String,
    val message: String,
)
