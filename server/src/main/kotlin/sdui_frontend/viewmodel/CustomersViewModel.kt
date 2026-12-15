package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.Customer
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.Invoice
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

/**
 * State of the customers page. Creating a customer while picking one for
 * POS checkout is a navigation decision, not a rendering one, so it comes
 * back as its own variant - the controller (Routing) turns it into the
 * checkout page for the new customer.
 */
sealed interface CustomersUiState {

    data class Listing(
        val customers: List<Customer>,
        /** All invoices (the view counts the open ones per customer). */
        val invoices: List<Invoice>,
        val query: String?,
        val select: Boolean,
        val returnTo: String?,
    ) : CustomersUiState

    /** A customer was created in select mode: continue at checkout with them preselected. */
    data class RedirectToCheckout(
        val customerId: String,
        val payment: String,
    ) : CustomersUiState
}

class CustomersViewModel(private val api: BackendApi) : PageViewModel<CustomersUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): CustomersUiState {
        val select = input.isOne("select")
        val returnTo = input.stringOrBlank("returnTo")
        if (input.has("create")) {
            val created = api.createCustomer(
                name = input.string("new-name"),
                email = input.string("new-email"),
                phone = input.string("new-phone"),
                address = input.string("new-address"),
                city = input.string("new-city"),
            )
            if (select) {
                return CustomersUiState.RedirectToCheckout(
                    customerId = created.id,
                    payment = input.string("payment", "on-delivery"),
                )
            }
        }
        val query = input.stringOrNull("customer-query") ?: input.stringOrNull("q")
        val customers = if (query.isNullOrBlank()) api.customers() else api.searchCustomers(query)
        return CustomersUiState.Listing(
            customers = customers,
            invoices = api.invoices(),
            query = query,
            select = select,
            returnTo = returnTo,
        )
    }
}

// --- Customer detail ---

data class CustomerDetailUiState(
    val customer: Customer?,
    val invoices: List<Invoice>,
    val deliveries: List<Delivery>,
)

class CustomerDetailViewModel(private val api: BackendApi) : PageViewModel<CustomerDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): CustomerDetailUiState {
        val id = input.stringOrNull("id")
        if (id != null && input.has("save")) {
            // Fields the client never touched may be absent entirely (older
            // clients only report changed values): keep the stored value for
            // those instead of blanking it.
            val current = api.customer(id)
            api.updateCustomer(
                id = id,
                email = if (input.has("cust-email")) input.string("cust-email") else current?.email.orEmpty(),
                phone = if (input.has("cust-phone")) input.string("cust-phone") else current?.phone.orEmpty(),
                address = if (input.has("cust-address")) input.string("cust-address") else current?.address.orEmpty(),
                city = if (input.has("cust-city")) input.string("cust-city") else current?.city.orEmpty(),
            )
        }
        if (id != null && input.has("addNote")) {
            api.addCustomerNote(id, input.string("cust-note"))
        }
        val customer = id?.let { api.customer(it) }
        return CustomerDetailUiState(
            customer = customer,
            invoices = customer?.let { api.invoices().filter { inv -> inv.customerId == it.id } }.orEmpty(),
            deliveries = customer?.let { api.deliveries().filter { d -> d.customer == it.name } }.orEmpty(),
        )
    }
}
