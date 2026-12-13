package sdui_frontend.backend

import sdui_frontend.domain.CartLine
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.Employee
import sdui_frontend.domain.InhouseTask
import sdui_frontend.domain.Order
import sdui_frontend.domain.Pallet
import sdui_frontend.domain.Product
import sdui_frontend.domain.StorageLocation

/**
 * Everything the example pages need from a backend. The Vercel deployment uses
 * [MockBackendApi]; a real backend can be plugged in through [HttpBackendApi].
 */
interface BackendApi {

    // POS
    suspend fun products(): List<Product>
    suspend fun cart(): List<CartLine>
    suspend fun addToCart(productId: String)
    suspend fun removeFromCart(productId: String)
    suspend fun checkout(payment: String): Order

    // Delivery
    suspend fun deliveries(): List<Delivery>
    suspend fun advanceDelivery(id: String): Delivery?

    // Inhouse
    suspend fun employees(): List<Employee>
    suspend fun tasks(): List<InhouseTask>
    suspend fun completeTask(id: String): InhouseTask?

    // Warehouse
    suspend fun stock(): Map<String, Int>
    suspend fun pallets(): List<Pallet>
    suspend fun locations(): List<StorageLocation>
    suspend fun receive(sku: String, quantity: Int): Pallet
    suspend fun putAway(palletId: String, locationCode: String): Result<StorageLocation>
}
