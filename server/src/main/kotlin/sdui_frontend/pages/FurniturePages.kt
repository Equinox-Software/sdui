package sdui_frontend.pages

import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.viewmodel.CustomerDetailUiState
import sdui_frontend.viewmodel.CustomerDetailViewModel
import sdui_frontend.viewmodel.CustomersUiState
import sdui_frontend.viewmodel.CustomersViewModel
import sdui_frontend.viewmodel.InventoryItemUiState
import sdui_frontend.viewmodel.InventoryItemViewModel
import sdui_frontend.viewmodel.InventoryUiState
import sdui_frontend.viewmodel.InventoryViewModel
import sdui_frontend.viewmodel.InvoiceDetailUiState
import sdui_frontend.viewmodel.InvoiceDetailViewModel
import sdui_frontend.viewmodel.RevenueUiState
import sdui_frontend.viewmodel.RevenueViewModel
import sdui_frontend.viewmodel.CheckoutViewModel
import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.InvoiceStatus
import sdui_frontend.domain.ProductUnit
import sdui_frontend.domain.toEuro
import sdui_frontend.domain.toQuantityLabel
import sdui_frontend.i18n.Messages
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.download
import sdui_frontend.ui.dsl.dialog
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.toast

internal fun invoiceStatusColor(status: InvoiceStatus): Long = when (status) {
    InvoiceStatus.PAID -> C_SUCCESS
    InvoiceStatus.OPEN -> C_AMBER
    InvoiceStatus.OVERDUE -> 0xFFB3261E
}

internal fun UiScope.navRow(
    icon: String,
    title: String,
    subtitle: String,
    color: Long = C_CARD,
    route: String,
    vararg payload: Pair<String, String>,
) {
    Row(
        Modifier.fillMaxWidth().color(color).corner(18).padding(14),
        action = { navigate(route, *payload) },
    ) {
        Box(Modifier.width(46).height(46).color(C_GHOST).corner(15).center()) {
            Text(icon, Modifier.color(C_INK).fontSize(22))
        }
        Column(Modifier.padding(start = 12).weight(1f).spacing(2)) {
            Text(title, Modifier.color(C_INK).fontSize(16).bold())
            if (subtitle.isNotBlank()) {
                Text(subtitle, Modifier.color(C_MUTED).fontSize(12))
            }
        }
        Text("›", Modifier.padding(start = 8, top = 4).color(C_MUTED).fontSize(24).bold())
    }
}

private fun UiScope.kpiCard(label: String, cents: Int, icon: String, color: Long) {
    Column(
        Modifier.fillMaxWidth().color(color).corner(18).padding(14).spacing(2),
    ) {
        Text(icon, Modifier.color(C_WHITE).fontSize(20))
        Text(label, Modifier.color(C_WHITE_SOFT).fontSize(12).bold())
        Text(cents.toEuro(), Modifier.color(C_WHITE).fontSize(18).bold())
    }
}

// --- Revenue ---

fun revenueView(messages: Messages, state: RevenueUiState): AppComponent {
    val summary = state.summary
    val invoices = state.invoices
    val statusFilter = state.statusFilter
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["revenue.title"],
            subtitle = messages["revenue.subtitle"],
            badge = messages.format("revenue.paidCount", summary.paidCount),
            color = C_GREEN,
        )
        // Responsive: 2x2 on phones/tablets, all four in a row on wide screens.
        Grid(
            phoneColumns = 2,
            tabletColumns = 2,
            expandedColumns = 4,
            modifier = Modifier.fillMaxWidth().spacing(10),
        ) {
            kpiCard(messages["revenue.today"], summary.todayCents, "☀️", C_GREEN)
            kpiCard(messages["revenue.week"], summary.weekCents, "📅", C_TEAL)
            kpiCard(messages["revenue.month"], summary.monthCents, "🗓️", C_BLUE)
            kpiCard(messages["revenue.open"], summary.openCents, "🧾", C_AMBER)
        }
        if (summary.overdueCents > 0) {
            Column(
                Modifier.fillMaxWidth().color(0xFFF9DEDC).corner(18).padding(16).spacing(4),
            ) {
                Text("⚠️ " + messages["revenue.overdue"], Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    messages.format("revenue.overdueAmount", summary.overdueCents.toEuro()),
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
        }
        sectionTitle(messages["revenue.byDepartment"])
        card {
            if (summary.byDepartment.isEmpty()) {
                Text(messages["revenue.noData"], Modifier.color(C_MUTED).fontSize(14))
            } else {
                BarChart(
                    summary.byDepartment.map { (dept, cents) -> dept to (cents / 100f) },
                    Modifier.fillMaxWidth(),
                )
                summary.byDepartment.forEach { (dept, cents) ->
                    Text("$dept: ${cents.toEuro()}", Modifier.color(C_INK).fontSize(13))
                }
            }
        }
        Row(Modifier.spacing(8)) {
            listOf("ALL", "OPEN", "OVERDUE", "PAID").forEach { filter ->
                val selected = (statusFilter ?: "ALL") == filter
                Button(
                    messages["revenue.filter.$filter"],
                    Modifier.color(if (selected) C_GREEN else C_CARD).corner(14).fontSize(14).bold(),
                ) { navigate("revenue", "status" to filter) }
            }
        }
        sectionTitle(messages["revenue.invoices"])
        if (invoices.isEmpty()) {
            card { Text(messages["revenue.noInvoices"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        invoices.forEach { invoice ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(4),
                action = { navigate("revenue/invoice", "id" to invoice.id) },
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f).spacing(2)) {
                        Text("${invoice.id} · ${invoice.customerName}", Modifier.color(C_INK).fontSize(16).bold())
                        Text(
                            "${invoice.department} · ${messages["revenue.due"]}: ${invoice.dueLabel}",
                            Modifier.color(C_MUTED).fontSize(12),
                        )
                    }
                    Text(invoice.total, Modifier.color(C_PRIMARY).fontSize(16).bold())
                }
                Text(
                    messages["revenue.status." + invoice.status.name.lowercase()] +
                        if (invoice.reminderSent) " · " + messages["revenue.reminderSent"] else "",
                    Modifier.color(invoiceStatusColor(invoice.status)).fontSize(13).bold(),
                )
            }
        }
        ghostButton(messages["revenue.export"]) { download("content/revenue/export") }
    }
}

fun invoiceDetailView(messages: Messages, state: InvoiceDetailUiState): AppComponent {
    val invoice = state.invoice
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (invoice == null) {
            hero(messages["revenue.invoiceMissing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("revenue") }
            return@LazyColumn
        }
        hero(
            title = invoice.id,
            subtitle = invoice.customerName,
            badge = messages["revenue.status." + invoice.status.name.lowercase()],
            color = C_GREEN,
        )
        card {
            Row(Modifier.fillMaxWidth().spacing(12)) {
                Text(messages["revenue.total"], Modifier.color(C_MUTED).fontSize(14).bold().weight(1f))
                Text(invoice.total, Modifier.color(C_PRIMARY).fontSize(20).bold())
            }
            Text(
                "${messages["revenue.status." + invoice.status.name.lowercase()]} · " +
                    "${messages["revenue.due"]}: ${invoice.dueLabel}",
                Modifier.color(invoiceStatusColor(invoice.status)).fontSize(14).bold(),
            )
            Text(
                "${messages["revenue.issued"]}: ${invoice.issuedLabel} · ${invoice.department}",
                Modifier.color(C_MUTED).fontSize(13),
            )
            Text(
                "${messages["order.payment"]}: ${invoice.payment}",
                Modifier.color(C_MUTED).fontSize(13),
            )
            if (invoice.reminderSent) {
                Badge("✉️ " + messages["revenue.reminderSent"], Modifier)
            }
        }
        sectionTitle(messages["revenue.lines"])
        card {
            if (invoice.lines.isEmpty()) {
                Text(messages["revenue.linesEmpty"], Modifier.color(C_MUTED).fontSize(14))
            }
            invoice.lines.forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        "${line.name} ×${line.quantity.toQuantityLabel()}" +
                            if (line.unit == ProductUnit.METER) " " + messages["shop.unit.meter"] else "",
                        Modifier.color(C_INK).fontSize(14).weight(1f),
                    )
                    Text(line.totalCents.toEuro(), Modifier.color(C_INK).fontSize(14).bold())
                }
            }
        }
        navRow(
            icon = "🧑",
            title = invoice.customerName,
            subtitle = messages["customers.view"],
            route = "customers/detail",
            payload = arrayOf("id" to invoice.customerId),
        )
        if (invoice.status != InvoiceStatus.PAID) {
            primaryButton(messages["revenue.recordPayment"]) {
                dialog(
                    title = messages["revenue.payDialogTitle"],
                    message = messages.format("revenue.payDialogText", invoice.total),
                ) {
                    navigate("revenue/invoice", "id" to invoice.id, "pay" to "1")
                }
            }
            ghostButton(messages["revenue.sendReminder"]) {
                navigate("revenue/invoice", "id" to invoice.id, "remind" to "1")
            }
        } else {
            Column(Modifier.fillMaxWidth().color(C_SUCCESS_BG).corner(18).padding(16)) {
                Text("✅ " + messages["revenue.paidNote"], Modifier.color(C_SUCCESS).fontSize(15).bold())
            }
        }
        ghostButton(messages["common.back"]) { navigate("revenue") }
    }
}

// --- Inventory ---

private fun departmentIcon(department: String): String = when (department) {
    "Living" -> "🛋️"
    "Dining" -> "🍴"
    "Sleeping" -> "🛏️"
    "Office" -> "🗂️"
    "Kitchen" -> "🍳"
    "Material" -> "🪵"
    else -> "📦"
}

fun inventoryView(messages: Messages, state: InventoryUiState): AppComponent {
    val lowCount = state.lowCount
    val query = state.query
    val lowOnly = state.lowOnly
    val items = state.items
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["inventory.title"],
            subtitle = messages["inventory.subtitle"],
            badge = if (lowCount > 0) messages.format("inventory.lowCount", lowCount) else null,
            color = C_AMBER,
        )
        card {
            TextField(
                "inv-query",
                value = query ?: "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["inventory.search"],
            )
            ghostButton(messages["inventory.searchButton"]) {
                carry("inv-query")
                navigate("inventory", "low" to if (lowOnly) "1" else "0")
            }
        }
        Row(Modifier.spacing(8)) {
            Button(
                messages["inventory.all"],
                Modifier.color(if (!lowOnly) C_AMBER else C_CARD).corner(14).fontSize(14).bold(),
            ) { navigate("inventory") }
            Button(
                messages["inventory.lowOnly"],
                Modifier.color(if (lowOnly) C_AMBER else C_CARD).corner(14).fontSize(14).bold(),
            ) { navigate("inventory", "low" to "1") }
        }
        sectionTitle(messages["inventory.articles"])
        if (items.isEmpty()) {
            card { Text(messages["inventory.empty"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        // Responsive: stacked rows on phones, 2-3 cards per row on larger screens.
        // An empty grid (no search hits) is invalid, so only build it when there are cards.
        if (items.isNotEmpty()) {
            Grid(
                phoneColumns = 1,
                tabletColumns = 2,
                expandedColumns = 3,
                modifier = Modifier.fillMaxWidth().spacing(12),
            ) {
                items.forEach { item -> inventoryItemCard(messages, item) }
            }
        }
    }
}

private fun UiScope.inventoryItemCard(messages: Messages, item: InventoryItem) {
    Column(
        Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(4),
        action = { navigate("inventory/item", "sku" to item.sku) },
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(departmentIcon(item.department), Modifier.color(C_INK).fontSize(24))
            Column(Modifier.padding(start = 10).weight(1f).spacing(2)) {
                Text(item.name, Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    "${item.sku} · ${item.warehouse} · ${item.location}",
                    Modifier.color(C_MUTED).fontSize(12),
                )
            }
            Text("›", Modifier.color(C_MUTED).fontSize(24).bold())
        }
        Row(Modifier.spacing(8)) {
            Badge(
                messages.format("inventory.available", item.available),
                Modifier,
            )
            Text(
                "${messages["inventory.onHand"]}: ${item.onHand} · ${messages["inventory.reserved"]}: ${item.reserved}",
                Modifier.color(C_MUTED).fontSize(12),
            )
            if (item.low) {
                Text("⚠️ " + messages["inventory.low"], Modifier.color(C_AMBER).fontSize(12).bold())
            }
        }
    }
}

fun inventoryItemView(messages: Messages, state: InventoryItemUiState): AppComponent {
    val item = state.item
    val movements = state.movements
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (item == null) {
            hero(messages["inventory.itemMissing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("inventory") }
            return@LazyColumn
        }
        hero(item.name, "${item.sku} · ${item.department}", color = C_AMBER)
        card {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f).spacing(2)) {
                    Text(messages["inventory.available"], Modifier.color(C_MUTED).fontSize(12).bold())
                    Text(item.available.toString(), Modifier.color(C_PRIMARY).fontSize(24).bold())
                }
                Column(Modifier.weight(1f).spacing(2)) {
                    Text(messages["inventory.onHand"], Modifier.color(C_MUTED).fontSize(12).bold())
                    Text(item.onHand.toString(), Modifier.color(C_INK).fontSize(20).bold())
                }
                Column(Modifier.weight(1f).spacing(2)) {
                    Text(messages["inventory.reserved"], Modifier.color(C_MUTED).fontSize(12).bold())
                    Text(item.reserved.toString(), Modifier.color(C_INK).fontSize(20).bold())
                }
            }
            Text(
                "${item.warehouse} · ${item.location} · " +
                    "${messages["inventory.reorderLevel"]}: ${item.reorderLevel}",
                Modifier.color(C_MUTED).fontSize(13),
            )
            if (item.low) {
                Text("⚠️ " + messages["inventory.low"], Modifier.color(C_AMBER).fontSize(13).bold())
            }
        }
        sectionTitle(messages["inventory.reserveTitle"])
        Row(Modifier.spacing(8)) {
            Button(
                messages["inventory.reserve"],
                Modifier.color(C_AMBER).corner(14).fontSize(14).bold().weight(1f),
            ) { navigate("inventory/item", "sku" to item.sku, "reserve" to "1") }
            Button(
                messages["inventory.release"],
                Modifier.color(C_GHOST).corner(14).fontSize(14).bold().weight(1f),
            ) { navigate("inventory/item", "sku" to item.sku, "release" to "1") }
        }
        sectionTitle(messages["inventory.adjustTitle"])
        card {
            TextField(
                "adj-delta",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["inventory.delta"],
                validation = Validation(required = true, message = messages["inventory.deltaHint"]),
            )
            TextField(
                "adj-reason",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["inventory.reason"],
            )
            primaryButton(messages["inventory.adjust"]) {
                carry("adj-delta", "adj-reason")
                dialog(
                    title = messages["inventory.adjustDialogTitle"],
                    message = messages["inventory.adjustDialogText"],
                ) {
                    carry("adj-delta", "adj-reason")
                    navigate("inventory/item", "sku" to item.sku, "adjust" to "1")
                }
            }
        }
        sectionTitle(messages["inventory.transferTitle"])
        card {
            Dropdown(
                key = "transfer-to",
                options = listOf("WH-1", "WH-2"),
                selected = if (item.warehouse == "WH-1") "WH-2" else "WH-1",
                label = messages["inventory.transferTo"],
                modifier = Modifier.fillMaxWidth(),
            )
            Slider(key = "transfer-qty", min = 1f, max = 10f, value = 1f, label = messages["inventory.quantity"])
            ghostButton(messages["inventory.transfer"]) {
                carry("transfer-to", "transfer-qty")
                navigate("inventory/item", "sku" to item.sku, "transfer" to "1")
            }
        }
        sectionTitle(messages["inventory.movements"])
        if (movements.isEmpty()) {
            card { Text(messages["inventory.noMovements"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        movements.forEach { movement ->
            card {
                Row(Modifier.fillMaxWidth()) {
                    Text(movement.kind, Modifier.color(C_PRIMARY).fontSize(13).bold())
                    Text(
                        if (movement.quantity > 0) "+${movement.quantity}" else movement.quantity.toString(),
                        Modifier.color(if (movement.quantity >= 0) C_SUCCESS else 0xFFB3261E).fontSize(14).bold(),
                    )
                }
                Text(movement.detail, Modifier.color(C_INK).fontSize(13))
                Text(movement.atLabel, Modifier.color(C_MUTED).fontSize(11))
            }
        }
        ghostButton(messages["common.back"]) { navigate("inventory") }
    }
}

// --- Customers ---

fun customersView(messages: Messages, state: CustomersUiState.Listing): AppComponent {
    val customers = state.customers
    val invoices = state.invoices
    val query = state.query
    val select = state.select
    val returnTo = state.returnTo
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(messages["customers.title"], messages["customers.subtitle"], color = C_BLUE)
        card {
            TextField(
                "customer-query",
                value = query ?: "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["customers.search"],
            )
            ghostButton(messages["customers.searchButton"]) {
                carry("customer-query")
                navigate(
                    "customers",
                    "select" to if (select) "1" else "0",
                    "returnTo" to (returnTo ?: ""),
                )
            }
        }
        sectionTitle(messages["customers.list"])
        if (customers.isEmpty()) {
            card { Text(messages["customers.empty"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        customers.forEach { customer ->
            val openInvoices = invoices.count { it.customerId == customer.id && it.status != InvoiceStatus.PAID }
            Row(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14),
                action = {
                    if (select) {
                        navigate(returnTo ?: "pos/checkout", "customer" to customer.id)
                    } else {
                        navigate("customers/detail", "id" to customer.id)
                    }
                },
            ) {
                Box(Modifier.width(46).height(46).color(C_BLUE).corner(23).center()) {
                    Text(initials(customer.name), Modifier.color(C_WHITE).fontSize(14).bold())
                }
                Column(Modifier.padding(start = 12).weight(1f).spacing(2)) {
                    Text(customer.name, Modifier.color(C_INK).fontSize(16).bold())
                    Text(
                        listOf(customer.city, customer.phone).filter { it.isNotBlank() }.joinToString(" · "),
                        Modifier.color(C_MUTED).fontSize(12),
                    )
                    if (openInvoices > 0) {
                        Text(
                            messages.format("customers.openInvoices", openInvoices),
                            Modifier.color(C_AMBER).fontSize(12).bold(),
                        )
                    }
                }
                Text("›", Modifier.padding(start = 8, top = 4).color(C_MUTED).fontSize(24).bold())
            }
        }
        sectionTitle(messages["customers.new"])
        card {
            TextField(
                "new-name",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["customers.name"],
                validation = Validation(required = true, minLength = 2, message = messages["customers.nameHint"]),
            )
            TextField("new-email", value = "", modifier = Modifier.fillMaxWidth(), label = messages["customers.email"])
            TextField("new-phone", value = "", modifier = Modifier.fillMaxWidth(), label = messages["customers.phone"])
            TextField("new-address", value = "", modifier = Modifier.fillMaxWidth(), label = messages["customers.address"])
            TextField("new-city", value = "", modifier = Modifier.fillMaxWidth(), label = messages["customers.city"])
            primaryButton(messages["customers.create"]) {
                carry("new-name", "new-email", "new-phone", "new-address", "new-city")
                navigate(
                    "customers",
                    "create" to "1",
                    "select" to if (select) "1" else "0",
                    "returnTo" to (returnTo ?: ""),
                )
            }
        }
    }
}

fun customerDetailView(messages: Messages, state: CustomerDetailUiState): AppComponent {
    val customer = state.customer
    val customerInvoices = state.invoices
    val customerDeliveries = state.deliveries
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (customer == null) {
            hero(messages["customers.missing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("customers") }
            return@LazyColumn
        }
        hero(customer.name, listOf(customer.address, customer.city).filter { it.isNotBlank() }.joinToString(" "), color = C_BLUE)
        Row(Modifier.spacing(8)) {
            Button(
                "📞 " + messages["customers.call"],
                Modifier.color(C_GREEN).corner(14).fontSize(14).bold().weight(1f),
            ) { toast(customer.phone.ifBlank { messages["customers.noPhone"] }) }
            Button(
                "✉️ " + messages["customers.mail"],
                Modifier.color(C_GHOST).corner(14).fontSize(14).bold().weight(1f),
            ) { toast(customer.email.ifBlank { messages["customers.noMail"] }) }
        }
        sectionTitle(messages["customers.edit"])
        card {
            TextField("cust-email", value = customer.email, modifier = Modifier.fillMaxWidth(), label = messages["customers.email"])
            TextField("cust-phone", value = customer.phone, modifier = Modifier.fillMaxWidth(), label = messages["customers.phone"])
            TextField("cust-address", value = customer.address, modifier = Modifier.fillMaxWidth(), label = messages["customers.address"])
            TextField("cust-city", value = customer.city, modifier = Modifier.fillMaxWidth(), label = messages["customers.city"])
            primaryButton(messages["customers.save"]) {
                carry("cust-email", "cust-phone", "cust-address", "cust-city")
                navigate("customers/detail", "id" to customer.id, "save" to "1")
            }
        }
        sectionTitle(messages["customers.orders"])
        if (customerInvoices.isEmpty()) {
            card { Text(messages["customers.noOrders"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        customerInvoices.forEach { invoice ->
            navRow(
                icon = "🧾",
                title = "${invoice.id} · ${invoice.total}",
                subtitle = messages["revenue.status." + invoice.status.name.lowercase()],
                route = "revenue/invoice",
                payload = arrayOf("id" to invoice.id),
            )
        }
        if (customerDeliveries.isNotEmpty()) {
            sectionTitle(messages["customers.deliveries"])
            customerDeliveries.forEach { delivery ->
                navRow(
                    icon = "🚚",
                    title = "${delivery.id} · ${delivery.windowLabel}",
                    subtitle = messages["delivery.status." + delivery.status.name.lowercase()],
                    route = "delivery/detail",
                    payload = arrayOf("id" to delivery.id),
                )
            }
        }
        sectionTitle(messages["customers.notes"])
        customer.notes.forEach { note ->
            card { Text("📝 $note", Modifier.color(C_INK).fontSize(14)) }
        }
        card {
            TextField(
                "cust-note",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["customers.newNote"],
                validation = Validation(required = true, minLength = 2, message = messages["customers.noteHint"]),
            )
            ghostButton(messages["customers.addNote"]) {
                carry("cust-note")
                navigate("customers/detail", "id" to customer.id, "addNote" to "1")
            }
        }
    }
}


// --- Compatibility adapters (pre-MVVM page signatures) ---
// See ExamplePages: build typed input, run the ViewModel, render the View.

suspend fun revenuePage(messages: Messages, api: BackendApi, statusFilter: String? = null): AppComponent =
    revenueView(messages, RevenueViewModel(api).uiState(PageInput.of("status" to statusFilter), PageContext(messages)))

suspend fun invoiceDetailPage(messages: Messages, api: BackendApi, invoiceId: String?): AppComponent =
    invoiceDetailView(messages, InvoiceDetailViewModel(api).uiState(PageInput.of("id" to invoiceId), PageContext(messages)))

suspend fun inventoryPage(
    messages: Messages,
    api: BackendApi,
    query: String? = null,
    lowOnly: Boolean = false,
): AppComponent = inventoryView(
    messages,
    InventoryViewModel(api).uiState(
        PageInput.of("inv-query" to query, "low" to if (lowOnly) "1" else "0"),
        PageContext(messages),
    ),
)

suspend fun inventoryItemPage(messages: Messages, api: BackendApi, sku: String?): AppComponent =
    inventoryItemView(messages, InventoryItemViewModel(api).uiState(PageInput.of("sku" to sku), PageContext(messages)))

suspend fun customersPage(
    messages: Messages,
    api: BackendApi,
    query: String? = null,
    select: Boolean = false,
    returnTo: String? = null,
): AppComponent {
    val state = CustomersViewModel(api).uiState(
        PageInput.of("customer-query" to query, "select" to if (select) "1" else "0", "returnTo" to returnTo),
        PageContext(messages),
    )
    return when (state) {
        is CustomersUiState.Listing -> customersView(messages, state)
        is CustomersUiState.RedirectToCheckout -> checkoutView(
            messages,
            CheckoutViewModel(api).uiState(
                PageInput.of("payment" to state.payment, "customer" to state.customerId),
                PageContext(messages),
            ),
        )
    }
}

suspend fun customerDetailPage(messages: Messages, api: BackendApi, customerId: String?): AppComponent =
    customerDetailView(messages, CustomerDetailViewModel(api).uiState(PageInput.of("id" to customerId), PageContext(messages)))
