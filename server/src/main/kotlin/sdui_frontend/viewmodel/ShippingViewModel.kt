package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.BoxType
import sdui_frontend.domain.Customer
import sdui_frontend.domain.Shipment
import sdui_frontend.domain.ShippingProvider
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

/** State of the packing & shipping page. */
data class ShippingUiState(
    val customers: List<Customer>,
    val boxes: List<BoxType>,
    val providers: List<ShippingProvider>,
    /** All shipments, newest first. */
    val shipments: List<Shipment>,
    /** The shipment just created by this request. */
    val created: Shipment?,
    /** Validation error of the create intent, if it failed. */
    val error: String?,
)

/** Intent: `ship=1` with ship-customer, ship-items (comma separated), ship-box, ship-provider. */
class ShippingViewModel(private val api: BackendApi) : PageViewModel<ShippingUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): ShippingUiState {
        var created: Shipment? = null
        var error: String? = null
        if (input.has("ship")) {
            val items = input.string("ship-items").split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
            runCatching {
                api.createShipment(
                    customerId = input.string("ship-customer"),
                    items = items,
                    boxCode = input.string("ship-box"),
                    providerId = input.string("ship-provider"),
                )
            }.onSuccess { created = it }.onFailure { error = it.message ?: "Shipment failed" }
        }
        return ShippingUiState(
            customers = api.customers(),
            boxes = api.boxTypes(),
            providers = api.shippingProviders(),
            shipments = api.shipments(),
            created = created,
            error = error,
        )
    }
}
