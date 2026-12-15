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
        val customers = api.customers()
        val boxes = api.boxTypes()
        val providers = api.shippingProviders()
        var created: Shipment? = null
        var error: String? = null
        if (input.has("ship")) {
            val items = input.string("ship-items").split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
            // Older clients only report a dropdown value after the user taps
            // it, so an untouched dropdown arrives empty: fall back to the
            // option the page displayed as selected (the first one).
            runCatching {
                api.createShipment(
                    customerId = input.stringOrBlank("ship-customer") ?: customers.firstOrNull()?.id.orEmpty(),
                    items = items,
                    boxCode = input.stringOrBlank("ship-box") ?: boxes.firstOrNull()?.code.orEmpty(),
                    providerId = input.stringOrBlank("ship-provider") ?: providers.firstOrNull()?.id.orEmpty(),
                )
            }.onSuccess { created = it }.onFailure { error = it.message ?: "Shipment failed" }
        }
        return ShippingUiState(
            customers = customers,
            boxes = boxes,
            providers = providers,
            shipments = api.shipments(),
            created = created,
            error = error,
        )
    }
}
