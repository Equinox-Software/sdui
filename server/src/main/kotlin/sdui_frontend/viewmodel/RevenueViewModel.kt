package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.Invoice
import sdui_frontend.domain.RevenueSummary
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

// --- Revenue overview ---

/** Immutable state for the revenue page: KPIs plus the (already filtered) invoices. */
data class RevenueUiState(
    val summary: RevenueSummary,
    val invoices: List<Invoice>,
    val statusFilter: String?,
)

class RevenueViewModel(private val api: BackendApi) : PageViewModel<RevenueUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): RevenueUiState {
        val statusFilter = input.stringOrNull("status")
        val invoices = api.invoices().filter { invoice ->
            statusFilter.isNullOrBlank() || statusFilter == "ALL" || invoice.status.name == statusFilter
        }
        return RevenueUiState(
            summary = api.revenueSummary(),
            invoices = invoices,
            statusFilter = statusFilter,
        )
    }
}

// --- Invoice detail ---

data class InvoiceDetailUiState(val invoice: Invoice?)

class InvoiceDetailViewModel(private val api: BackendApi) : PageViewModel<InvoiceDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): InvoiceDetailUiState {
        val id = input.stringOrNull("id")
        if (input.has("pay") && id != null) api.recordPayment(id)
        if (input.has("remind") && id != null) api.sendReminder(id)
        return InvoiceDetailUiState(invoice = id?.let { api.invoice(it) })
    }
}
