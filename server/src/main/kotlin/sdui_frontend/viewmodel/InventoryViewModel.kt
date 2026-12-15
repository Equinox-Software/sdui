package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.StockMovement
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

// --- Inventory list ---

/** Immutable state for the inventory page: low-stock count plus the (already filtered) items. */
data class InventoryUiState(
    val items: List<InventoryItem>,
    val lowCount: Int,
    val query: String?,
    val lowOnly: Boolean,
)

class InventoryViewModel(private val api: BackendApi) : PageViewModel<InventoryUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): InventoryUiState {
        val query = input.stringOrNull("inv-query") ?: input.stringOrNull("q")
        val lowOnly = input.isOne("low")
        val all = api.inventoryItems()
        val q = query?.trim()?.lowercase().orEmpty()
        val items = all.filter { item ->
            (!lowOnly || item.low) &&
                (q.isBlank() || item.name.lowercase().contains(q) || item.sku.lowercase().contains(q) || item.department.lowercase().contains(q))
        }
        return InventoryUiState(
            items = items,
            lowCount = all.count { it.low },
            query = query,
            lowOnly = lowOnly,
        )
    }
}

// --- Inventory item detail ---

data class InventoryItemUiState(
    val item: InventoryItem?,
    val movements: List<StockMovement>,
)

class InventoryItemViewModel(private val api: BackendApi) : PageViewModel<InventoryItemUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): InventoryItemUiState {
        val sku = input.stringOrNull("sku")
        if (sku != null) {
            if (input.has("reserve")) api.reserveStock(sku, 1, release = false)
            if (input.has("release")) api.reserveStock(sku, 1, release = true)
            if (input.has("adjust")) {
                api.adjustStock(sku, input.int("adj-delta", 0), input.string("adj-reason"))
            }
            if (input.has("transfer")) {
                val from = api.inventoryItem(sku)?.warehouse ?: "WH-1"
                api.transferStock(
                    sku = sku,
                    // Untouched dropdowns arrive empty from older clients; the
                    // page displayed the other warehouse as selected.
                    toWarehouse = input.stringOrBlank("transfer-to") ?: if (from == "WH-1") "WH-2" else "WH-1",
                    quantity = input.int("transfer-qty", 1),
                    fromWarehouse = from,
                )
            }
        }
        val item = sku?.let { api.inventoryItem(it) }
        return InventoryItemUiState(
            item = item,
            movements = item?.let { api.stockMovements(it.sku) }.orEmpty(),
        )
    }
}
