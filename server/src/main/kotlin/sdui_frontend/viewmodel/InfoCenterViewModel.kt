package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.ContactSummary
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

/** Info center: one summarized row per customer (contracts, open invoices, deliveries). */
data class InfoCenterUiState(
    val customers: List<ContactSummary>,
    val query: String?,
) {
    val openTotalCents: Int get() = customers.sumOf { it.openTotalCents }
    val openInvoiceCount: Int get() = customers.sumOf { it.openInvoices.size }
}

class InfoCenterViewModel(private val api: BackendApi) : PageViewModel<InfoCenterUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): InfoCenterUiState {
        val query = input.stringOrBlank("info-query")
        val customers = if (query == null) api.customers() else api.searchCustomers(query)
        return InfoCenterUiState(
            customers = api.contactSummaries(customers.map { it.id })
                .sortedByDescending { it.openTotalCents },
            query = query,
        )
    }
}
