package sdui_frontend.pages

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.InvoiceStatus
import sdui_frontend.domain.ProductUnit
import sdui_frontend.domain.toEuro
import sdui_frontend.domain.toQuantityLabel
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.dialog
import sdui_frontend.ui.dsl.download
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.toast
import sdui_frontend.viewmodel.CheckoutViewModel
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

internal fun invoiceStatusColor(status: InvoiceStatus): Long = when (status) {
    InvoiceStatus.PAID -> C_SUCCESS
    InvoiceStatus.OPEN -> C_AMBER
    InvoiceStatus.OVERDUE -> C_ERROR
}

// --- Revenue ---

fun revenueView(messages: Messages, state: RevenueUiState): AppComponent {
    val summary = state.summary
    val invoices = state.invoices
    val statusFilter = state.statusFilter
    return pageRoot(title = messages["index.revenue"]) {
        pageHeader(
            route = "revenue",
            title = messages["revenue.title"],
            subtitle = messages["revenue.subtitle"],
            badge = messages.format("revenue.paidCount", summary.paidCount),
        )
        statGrid(
            listOf(
                StatCardInfo(messages["revenue.today"], summary.todayCents.toEuro(), "☀️", C_GREEN),
                StatCardInfo(messages["revenue.week"], summary.weekCents.toEuro(), "📅", C_TEAL),
                StatCardInfo(messages["revenue.month"], summary.monthCents.toEuro(), "🗓️", C_BLUE),
                StatCardInfo(messages["revenue.open"], summary.openCents.toEuro(), "🧾", C_AMBER),
            ),
        )
        if (summary.overdueCents > 0) {
            softPanel(C_ERROR) {
                Text("⚠️ " + messages["revenue.overdue"], Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    messages.format("revenue.overdueAmount", summary.overdueCents.toEuro()),
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
        }
        sectionTitle(messages["revenue.byDepartment"], accent = C_GREEN)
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
        filterRow(
            items = listOf("ALL", "OPEN", "OVERDUE", "PAID").map { filter ->
                FilterItem(
                    messages["revenue.filter.$filter"],
                    (statusFilter ?: "ALL") == filter,
                ) { navigate("revenue", "status" to filter) }
            },
            accent = C_GREEN,
        )
        sectionTitle(messages["revenue.invoices"], accent = C_GREEN)
        if (invoices.isEmpty()) {
            card {
                Text(messages["revenue.noInvoices"], Modifier.color(C_MUTED).fontSize(14))
            }
        }
        invoices.forEach { invoice ->
            val status = messages["revenue.status." + invoice.status.name.lowercase()]
            val statusColor = invoiceStatusColor(invoice.status)
            Row(
                Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(14),
                action = { navigate("revenue/invoice", "id" to invoice.id) },
            ) {
                iconTile("🧾", statusColor)
                Column(Modifier.padding(start = 12).weight(1f).spacing(3)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            "${invoice.id} · ${invoice.customerName}",
                            Modifier.weight(1f).color(C_INK).fontSize(16).bold(),
                        )
                        Text(
                            invoice.total,
                            Modifier.padding(start = 8).color(C_PRIMARY).fontSize(16).bold(),
                        )
                    }
                    Text(
                        "${invoice.department} · ${messages["revenue.due"]}: ${invoice.dueLabel}",
                        Modifier.color(C_MUTED).fontSize(13),
                    )
                    Row(Modifier.spacing(8)) {
                        statusPill(status, statusColor)
                        if (invoice.reminderSent) {
                            Text(
                                "✉️ " + messages["revenue.reminderSent"],
                                Modifier.color(C_MUTED).fontSize(12),
                            )
                        }
                    }
                }
            }
        }
        ghostButton(messages["revenue.export"]) { download("content/revenue/export") }
    }
}

fun invoiceDetailView(messages: Messages, state: InvoiceDetailUiState): AppComponent {
    val invoice = state.invoice
    return pageRoot(title = messages["index.revenue"]) {
        if (invoice == null) {
            pageHeader(route = "revenue", title = messages["revenue.invoiceMissing"])
            ghostButton(messages["common.back"]) { navigate("revenue") }
            return@pageRoot
        }
        val status = messages["revenue.status." + invoice.status.name.lowercase()]
        val statusColor = invoiceStatusColor(invoice.status)
        pageHeader(
            route = "revenue",
            title = invoice.id,
            subtitle = invoice.customerName,
            badge = status,
        )
        card {
            Row(Modifier.fillMaxWidth().spacing(12)) {
                Text(messages["revenue.total"], Modifier.color(C_MUTED).fontSize(14).bold().weight(1f))
                Text(invoice.total, Modifier.color(C_PRIMARY).fontSize(20).bold())
            }
            Row(Modifier.fillMaxWidth().spacing(8)) {
                statusPill(status, statusColor)
                Text(
                    "${messages["revenue.due"]}: ${invoice.dueLabel}",
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
            Text(
                "${messages["revenue.issued"]}: ${invoice.issuedLabel} · ${invoice.department}",
                Modifier.color(C_MUTED).fontSize(13),
            )
            Text(
                "${messages["order.payment"]}: ${invoice.payment}",
                Modifier.color(C_MUTED).fontSize(13),
            )
            if (invoice.reminderSent) {
                statusPill("✉️ " + messages["revenue.reminderSent"], C_PRIMARY)
            }
        }
        sectionTitle(messages["revenue.lines"], accent = C_GREEN)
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
            "🧑",
            invoice.customerName,
            messages["customers.view"],
            C_CARD,
            "customers/detail",
            "id" to invoice.customerId,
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
            softPanel(C_SUCCESS) {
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
    return pageRoot(title = messages["index.inventory"]) {
        pageHeader(
            route = "inventory",
            title = messages["inventory.title"],
            subtitle = messages["inventory.subtitle"],
            badge = if (lowCount > 0) messages.format("inventory.lowCount", lowCount) else null,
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
        filterRow(
            items = listOf(
                FilterItem(messages["inventory.all"], !lowOnly) { navigate("inventory") },
                FilterItem(messages["inventory.lowOnly"], lowOnly) { navigate("inventory", "low" to "1") },
            ),
            accent = C_AMBER,
        )
        sectionTitle(messages["inventory.articles"], accent = C_AMBER)
        if (items.isEmpty()) {
            card {
                Text(messages["inventory.empty"], Modifier.color(C_MUTED).fontSize(14))
            }
        }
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
        Modifier.fillMaxWidth().color(C_CARD).corner(22).padding(16).spacing(10),
        action = { navigate("inventory/item", "sku" to item.sku) },
    ) {
        Row(Modifier.fillMaxWidth()) {
            iconTile(departmentIcon(item.department), C_AMBER)
            Column(Modifier.padding(start = 12).weight(1f).spacing(2)) {
                Text(item.name, Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    "${item.sku} · ${item.warehouse} · ${item.location}",
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
            Text("›", Modifier.padding(start = 8).color(C_MUTED).fontSize(24).bold())
        }
        Row(Modifier.spacing(8)) {
            statusPill("${messages["inventory.available"]}: ${item.available}", C_SUCCESS)
            if (item.low) {
                statusPill("⚠️ " + messages["inventory.low"], C_AMBER)
            }
        }
        Text(
            "${messages["inventory.onHand"]}: ${item.onHand} · ${messages["inventory.reserved"]}: ${item.reserved}",
            Modifier.color(C_MUTED).fontSize(13),
        )
    }
}

fun inventoryItemView(messages: Messages, state: InventoryItemUiState): AppComponent {
    val item = state.item
    val movements = state.movements
    return pageRoot(title = messages["index.inventory"]) {
        if (item == null) {
            pageHeader(route = "inventory", title = messages["inventory.itemMissing"])
            ghostButton(messages["common.back"]) { navigate("inventory") }
            return@pageRoot
        }
        pageHeader(
            route = "inventory",
            title = item.name,
            subtitle = "${item.sku} · ${item.department}",
        )
        statGrid(
            listOf(
                StatCardInfo(messages["inventory.available"], item.available.toString(), "📦", C_PRIMARY),
                StatCardInfo(messages["inventory.onHand"], item.onHand.toString(), "📊", C_TEAL),
                StatCardInfo(messages["inventory.reserved"], item.reserved.toString(), "🔖", C_AMBER),
            ),
            phoneColumns = 3,
            tabletColumns = 3,
            expandedColumns = 3,
        )
        card {
            Text(
                "${item.warehouse} · ${item.location} · " +
                    "${messages["inventory.reorderLevel"]}: ${item.reorderLevel}",
                Modifier.color(C_MUTED).fontSize(13),
            )
            if (item.low) {
                statusPill("⚠️ " + messages["inventory.low"], C_AMBER)
            }
        }
        sectionTitle(messages["inventory.reserveTitle"], accent = C_AMBER)
        Row(Modifier.fillMaxWidth().spacing(8)) {
            accentButton(
                messages["inventory.reserve"],
                modifier = Modifier.weight(1f),
                color = C_AMBER,
            ) { navigate("inventory/item", "sku" to item.sku, "reserve" to "1") }
            softButton(
                messages["inventory.release"],
                modifier = Modifier.weight(1f),
            ) { navigate("inventory/item", "sku" to item.sku, "release" to "1") }
        }
        sectionTitle(messages["inventory.adjustTitle"], accent = C_AMBER)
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
        sectionTitle(messages["inventory.transferTitle"], accent = C_AMBER)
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
        sectionTitle(messages["inventory.movements"], accent = C_AMBER)
        if (movements.isEmpty()) {
            card {
                Text(messages["inventory.noMovements"], Modifier.color(C_MUTED).fontSize(14))
            }
        }
        movements.forEach { movement ->
            val positive = movement.quantity >= 0
            val quantityColor = if (positive) C_SUCCESS else C_ERROR
            card {
                Row(Modifier.fillMaxWidth().spacing(10)) {
                    iconTile(if (positive) "📥" else "📤", quantityColor, size = 38, corner = 13)
                    Column(Modifier.weight(1f).spacing(2)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(movement.kind, Modifier.weight(1f).color(C_PRIMARY).fontSize(13).bold())
                            Text(
                                if (movement.quantity > 0) "+${movement.quantity}" else movement.quantity.toString(),
                                Modifier.color(quantityColor).fontSize(14).bold(),
                            )
                        }
                        Text(movement.detail, Modifier.color(C_INK).fontSize(13))
                        Text(movement.atLabel, Modifier.color(C_MUTED).fontSize(11))
                    }
                }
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
    return pageRoot(title = messages["index.customers"]) {
        pageHeader(
            route = "customers",
            title = messages["customers.title"],
            subtitle = messages["customers.subtitle"],
        )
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
        sectionTitle(messages["customers.list"], accent = C_BLUE)
        if (customers.isEmpty()) {
            card {
                Text(messages["customers.empty"], Modifier.color(C_MUTED).fontSize(14))
            }
        }
        customers.forEach { customer ->
            val openInvoices = invoices.count { it.customerId == customer.id && it.status != InvoiceStatus.PAID }
            Row(
                Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(14),
                action = {
                    if (select) {
                        navigate(returnTo ?: "pos/checkout", "customer" to customer.id)
                    } else {
                        navigate("customers/detail", "id" to customer.id)
                    }
                },
            ) {
                avatarTile(initials(customer.name), C_BLUE)
                Column(Modifier.padding(start = 12).weight(1f).spacing(3)) {
                    Text(customer.name, Modifier.color(C_INK).fontSize(16).bold())
                    Text(
                        listOf(customer.city, customer.phone).filter { it.isNotBlank() }.joinToString(" · "),
                        Modifier.color(C_MUTED).fontSize(13),
                    )
                    if (openInvoices > 0) {
                        statusPill(messages.format("customers.openInvoices", openInvoices), C_AMBER)
                    }
                }
                Text("›", Modifier.padding(start = 8).color(C_MUTED).fontSize(24).bold())
            }
        }
        sectionTitle(messages["customers.new"], accent = C_BLUE)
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
    return pageRoot(title = messages["index.customers"]) {
        if (customer == null) {
            pageHeader(route = "customers", title = messages["customers.missing"])
            ghostButton(messages["common.back"]) { navigate("customers") }
            return@pageRoot
        }
        pageHeader(
            route = "customers",
            title = customer.name,
            subtitle = listOf(customer.address, customer.city).filter { it.isNotBlank() }.joinToString(" "),
        )
        Row(Modifier.fillMaxWidth().spacing(8)) {
            accentButton(
                "📞 " + messages["customers.call"],
                modifier = Modifier.weight(1f),
                color = C_GREEN,
            ) { toast(customer.phone.ifBlank { messages["customers.noPhone"] }) }
            softButton(
                "✉️ " + messages["customers.mail"],
                modifier = Modifier.weight(1f),
            ) { toast(customer.email.ifBlank { messages["customers.noMail"] }) }
        }
        sectionTitle(messages["customers.edit"], accent = C_BLUE)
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
        sectionTitle(messages["customers.orders"], accent = C_BLUE)
        if (customerInvoices.isEmpty()) {
            card {
                Text(messages["customers.noOrders"], Modifier.color(C_MUTED).fontSize(14))
            }
        }
        customerInvoices.forEach { invoice ->
            navRow(
                "🧾",
                "${invoice.id} · ${invoice.total}",
                messages["revenue.status." + invoice.status.name.lowercase()],
                C_CARD,
                "revenue/invoice",
                "id" to invoice.id,
            )
        }
        if (customerDeliveries.isNotEmpty()) {
            sectionTitle(messages["customers.deliveries"], accent = C_BLUE)
            customerDeliveries.forEach { delivery ->
                navRow(
                    "🚚",
                    "${delivery.id} · ${delivery.windowLabel}",
                    messages["delivery.status." + delivery.status.name.lowercase()],
                    C_CARD,
                    "delivery/detail",
                    "id" to delivery.id,
                )
            }
        }
        sectionTitle(messages["customers.notes"], accent = C_BLUE)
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
