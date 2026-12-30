package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.Pallet
import sdui_frontend.domain.PickingOrder
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.StorageLocation
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

// --- Warehouse picking (live page) ---

/** Immutable state for the warehouse page, after the picking intents ran. */
data class WarehouseUiState(
    val warehouse: String,
    val warehouses: List<String>,
    val orders: List<PickingOrder>,
    val stock: Map<String, Int>,
    val pallets: List<Pallet>,
    val locations: List<StorageLocation>,
    val openOrders: Int,
    val username: String,
    /** Result message of a just-completed scan, shown as a success banner. */
    val notice: String?,
)

class WarehouseViewModel(private val api: BackendApi) : PageViewModel<WarehouseUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): WarehouseUiState {
        val warehouses = api.warehouseNames()
        val warehouse = input.stringOrNull("warehouse") ?: warehouses.first()
        val username = context.username ?: "demo"
        if (input.has("create")) api.createPicking(warehouse)
        input.stringOrNull("claim")?.let { api.claimPicking(it, username) }
        val notice = input.stringOrNull("complete")?.let { id ->
            api.completePicking(id, input.string("scan"))
                .fold(onSuccess = { "Order ${it.id} done" }, onFailure = { it.message })
        }
        val orders = api.pickingOrders(warehouse)
        return WarehouseUiState(
            warehouse = warehouse,
            warehouses = warehouses,
            orders = orders,
            stock = api.stock(),
            pallets = api.pallets(),
            locations = api.locations(),
            openOrders = orders.count { it.status == PickingStatus.OPEN },
            username = username,
            notice = notice,
        )
    }
}

// --- Pallet receive ---

data class PalletUiState(
    /** The pallet just received, or null when the receive intent was invalid/incomplete. */
    val pallet: Pallet?,
    val locations: List<StorageLocation>,
)

class PalletViewModel(private val api: BackendApi) : PageViewModel<PalletUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): PalletUiState {
        val sku = input.stringOrNull("sku")
        val quantity = input.intOrNull("quantity")
        val locations = api.locations()
        val pallet = if (sku.isNullOrBlank() || quantity == null || quantity <= 0) {
            null
        } else {
            api.receive(sku, quantity)
        }
        return PalletUiState(pallet = pallet, locations = locations)
    }
}

// --- Put-away result ---

data class StorageUiState(
    val palletId: String?,
    val result: Result<StorageLocation>?,
    val locations: List<StorageLocation>,
)

class StorageViewModel(private val api: BackendApi) : PageViewModel<StorageUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): StorageUiState {
        val palletId = input.stringOrNull("pallet")
        val result = palletId?.let { api.putAway(it, input.string("stellplatz")) }
        return StorageUiState(
            palletId = palletId,
            result = result,
            locations = api.locations(),
        )
    }
}
