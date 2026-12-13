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
import sdui_frontend.domain.WarehouseEvent
import sdui_frontend.domain.Product
import sdui_frontend.domain.StorageLocation

/** Talks to a real backend over HTTP; endpoints mirror [BackendApi]. */
class HttpBackendApi(
    private val client: HttpClient,
    private val baseUrl: String,
) : BackendApi {

    private val base = baseUrl.trimEnd('/')

    override suspend fun products(): List<Product> = client.get("$base/api/pos/products").body()

    override suspend fun cart(): List<CartLine> = client.get("$base/api/pos/cart").body()

    override suspend fun addToCart(productId: String) {
        client.post("$base/api/pos/cart/$productId")
    }

    override suspend fun removeFromCart(productId: String) {
        client.post("$base/api/pos/cart/$productId/remove")
    }

    override suspend fun checkout(payment: String): Order =
        client.post("$base/api/pos/checkout") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("payment" to payment))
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
}
