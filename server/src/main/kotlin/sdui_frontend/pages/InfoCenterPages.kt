package sdui_frontend.pages

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.ContactSummary
import sdui_frontend.domain.toEuro
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.viewmodel.InfoCenterUiState
import sdui_frontend.viewmodel.InfoCenterViewModel

private fun UiScope.contactCard(messages: Messages, contact: ContactSummary) {
    Column(
        Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(6),
        action = { navigate("customers/detail", "id" to contact.customerId) },
    ) {
        Row(Modifier.fillMaxWidth().spacing(12)) {
            Box(Modifier.width(46).height(46).color(C_GREEN).corner(23).center()) {
                Text(initials(contact.name), Modifier.color(C_WHITE).fontSize(15).bold())
            }
            Column(Modifier.weight(1f).spacing(2)) {
                Text(contact.name, Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    if (contact.openInvoices.isEmpty()) {
                        messages["info.allPaid"]
                    } else {
                        messages.format("info.openInvoices", contact.openInvoices.size, contact.openTotalCents.toEuro())
                    },
                    Modifier.color(if (contact.openInvoices.isEmpty()) C_SUCCESS else C_AMBER).fontSize(13).bold(),
                )
            }
            Text("›", Modifier.padding(start = 8, top = 4).color(C_MUTED).fontSize(24).bold())
        }
        Text(
            messages.format("info.counts", contact.agreements.size, contact.deliveries.size),
            Modifier.color(C_MUTED).fontSize(12),
        )
    }
}

fun infoCenterView(messages: Messages, state: InfoCenterUiState): AppComponent =
    LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(12)) {
        hero(
            messages["info.title"],
            messages["info.subtitle"],
            badge = messages.format("info.openTotal", state.openInvoiceCount, state.openTotalCents.toEuro()),
            color = C_GREEN,
        )
        card {
            TextField(
                "info-query",
                value = state.query.orEmpty(),
                modifier = Modifier.fillMaxWidth(),
                label = messages["customers.search"],
            )
            primaryButton(messages["customers.searchButton"]) {
                carry("info-query")
                navigate("info")
            }
        }
        sectionTitle(messages["info.listCustomers"])
        if (state.customers.isEmpty()) {
            card { Text(messages["customers.empty"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        state.customers.forEach { contactCard(messages, it) }
    }

suspend fun infoCenterPage(messages: Messages, api: BackendApi, query: String? = null): AppComponent =
    infoCenterView(
        messages,
        InfoCenterViewModel(api).uiState(
            query?.let { PageInput.of("info-query" to it) } ?: PageInput.Empty,
            PageContext(messages),
        ),
    )
