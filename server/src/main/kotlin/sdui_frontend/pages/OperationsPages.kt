package sdui_frontend.pages

import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.viewmodel.AgreementsUiState
import sdui_frontend.viewmodel.AgreementsViewModel
import sdui_frontend.viewmodel.DeliveryDetailUiState
import sdui_frontend.viewmodel.DeliveryDetailViewModel
import sdui_frontend.viewmodel.ProductionUiState
import sdui_frontend.viewmodel.ProductionViewModel
import sdui_frontend.viewmodel.PurchaseOrderDetailUiState
import sdui_frontend.viewmodel.PurchaseOrderDetailViewModel
import sdui_frontend.viewmodel.PurchasingUiState
import sdui_frontend.viewmodel.PurchasingViewModel
import sdui_frontend.viewmodel.ServiceDetailUiState
import sdui_frontend.viewmodel.ServiceDetailViewModel
import sdui_frontend.viewmodel.ServiceUiState
import sdui_frontend.viewmodel.ServiceViewModel
import sdui_frontend.viewmodel.WorkOrderDetailUiState
import sdui_frontend.viewmodel.WorkOrderDetailViewModel
import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.Delivery
import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.ProductionStage
import sdui_frontend.domain.PurchaseStatus
import sdui_frontend.domain.ServiceStatus
import sdui_frontend.domain.toEuro
import sdui_frontend.i18n.Messages
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.viewport.ViewportBucket
import sdui_frontend.ui.dsl.dialog
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.toast

private fun purchaseStatusColor(status: PurchaseStatus): Long = when (status) {
    PurchaseStatus.OPEN -> C_AMBER
    PurchaseStatus.PARTIAL -> C_BLUE
    PurchaseStatus.RECEIVED -> C_SUCCESS
}

private fun serviceStatusColor(status: ServiceStatus): Long = when (status) {
    ServiceStatus.OPEN -> C_AMBER
    ServiceStatus.SCHEDULED -> C_BLUE
    ServiceStatus.IN_PROGRESS -> C_PRIMARY
    ServiceStatus.DONE -> C_SUCCESS
}

private fun deliveryStatusColorShared(status: DeliveryStatus): Long = when (status) {
    DeliveryStatus.OPEN -> C_AMBER
    DeliveryStatus.ON_THE_WAY -> C_BLUE
    DeliveryStatus.DELIVERED -> C_SUCCESS
}

// --- Production / workshop ---

fun productionView(messages: Messages, state: ProductionUiState): AppComponent {
    val orders = state.orders
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["production.title"],
            subtitle = messages["production.subtitle"],
            badge = messages.format("production.openCount", orders.count { it.stage != ProductionStage.PACKED }),
            color = C_SLATE,
        )
        sectionTitle(messages["production.pipeline"])
        card {
            BarChart(
                orders.groupBy { it.stage }.map { (stage, group) ->
                    messages["production.stage." + stage.name.lowercase()] to group.size.toFloat()
                },
                Modifier.fillMaxWidth(),
            )
        }
        orders.forEach { order ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(6),
                action = { navigate("production/detail", "id" to order.id) },
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f).spacing(6)) {
                        Text(order.title, Modifier.color(C_INK).fontSize(16).bold())
                        Text(
                            "${order.id} · ${order.customer} · ${messages["production.due"]}: ${order.dueLabel}",
                            Modifier.color(C_MUTED).fontSize(12),
                        )
                        Text(
                            messages["production.stage." + order.stage.name.lowercase()] +
                                (order.assignee.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                            Modifier.color(C_PRIMARY).fontSize(13).bold(),
                        )
                    }
                    Text("›", Modifier.padding(start = 8, top = 4).color(C_MUTED).fontSize(24).bold())
                }
                Progress((order.progress.coerceIn(0, 100)) / 100f, Modifier.fillMaxWidth())
            }
        }
    }
}

fun workOrderDetailView(messages: Messages, state: WorkOrderDetailUiState): AppComponent {
    val order = state.order
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (order == null) {
            hero(messages["production.missing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("production") }
            return@LazyColumn
        }
        hero(order.title, "${order.id} · ${order.sku}", color = C_SLATE)
        card {
            Text(
                messages["production.stage." + order.stage.name.lowercase()],
                Modifier.color(C_PRIMARY).fontSize(18).bold(),
            )
            Progress((order.progress.coerceIn(0, 100)) / 100f, Modifier.fillMaxWidth())
            Text(
                "${messages["production.due"]}: ${order.dueLabel}" +
                    (order.assignee.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                Modifier.color(C_MUTED).fontSize(13),
            )
        }
        // Stage pipeline at a glance.
        card {
            ProductionStage.entries.forEach { stage ->
                val reached = stage.ordinal <= order.stage.ordinal
                Text(
                    (if (stage == order.stage) "▶ " else if (reached) "✓ " else "· ") +
                        messages["production.stage." + stage.name.lowercase()],
                    Modifier.color(if (reached) C_SUCCESS else C_MUTED).fontSize(14).bold(),
                )
            }
        }
        sectionTitle(messages["production.materials"])
        card {
            order.materials.forEach { material -> Text("• $material", Modifier.color(C_INK).fontSize(14)) }
            if (order.materials.isEmpty()) {
                Text(messages["production.noMaterials"], Modifier.color(C_MUTED).fontSize(14))
            }
        }
        sectionTitle(messages["production.assign"])
        card {
            Dropdown(
                key = "wo-assignee",
                options = listOf("Marta Klein", "Bilal Demir", "Jonas Weber", "Anna Mayer"),
                selected = order.assignee.ifBlank { "Marta Klein" },
                label = messages["production.assignee"],
                modifier = Modifier.fillMaxWidth(),
            )
            ghostButton(messages["production.doAssign"]) {
                carry("wo-assignee")
                navigate("production/detail", "id" to order.id, "assign" to "1")
            }
        }
        if (order.stage != ProductionStage.PACKED) {
            primaryButton(messages["production.advance"]) {
                navigate("production/detail", "id" to order.id, "advance" to "1")
            }
        } else {
            Column(Modifier.fillMaxWidth().color(C_SUCCESS_BG).corner(18).padding(16)) {
                Text("✅ " + messages["production.packed"], Modifier.color(C_SUCCESS).fontSize(15).bold())
            }
        }
        sectionTitle(messages["production.reportIssue"])
        card {
            TextField(
                "wo-issue",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["production.issue"],
                validation = Validation(required = true, minLength = 3, message = messages["production.issueHint"]),
            )
            ghostButton(messages["production.sendIssue"]) {
                carry("wo-issue")
                dialog(
                    title = messages["production.issueDialogTitle"],
                    message = messages["production.issueDialogText"],
                ) {
                    carry("wo-issue")
                    navigate("production/detail", "id" to order.id, "issue" to "1")
                }
            }
        }
        ghostButton(messages["common.back"]) { navigate("production") }
    }
}

// --- Purchasing ---

fun purchasingView(messages: Messages, state: PurchasingUiState): AppComponent {
    val orders = state.orders
    val suppliers = state.suppliers
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["purchasing.title"],
            subtitle = messages["purchasing.subtitle"],
            badge = messages.format(
                "purchasing.openCount",
                orders.count { it.status != PurchaseStatus.RECEIVED },
            ),
            color = C_PRIMARY_DARK,
        )
        sectionTitle(messages["purchasing.orders"])
        orders.forEach { order ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(4),
                action = { navigate("purchasing/detail", "id" to order.id) },
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f).spacing(2)) {
                        Text("${order.id} · ${order.supplierName}", Modifier.color(C_INK).fontSize(16).bold())
                        Text(
                            "${order.sku}: ${order.received}/${order.quantity} · ${order.dueLabel}",
                            Modifier.color(C_MUTED).fontSize(12),
                        )
                    }
                    Text("›", Modifier.color(C_MUTED).fontSize(24).bold())
                }
                Text(
                    messages["purchasing.status." + order.status.name.lowercase()],
                    Modifier.color(purchaseStatusColor(order.status)).fontSize(13).bold(),
                )
                Progress(
                    if (order.quantity > 0) order.received.toFloat() / order.quantity else 0f,
                    Modifier.fillMaxWidth(),
                )
            }
        }
        sectionTitle(messages["purchasing.suppliers"])
        suppliers.forEach { supplier ->
            card {
                Text(supplier.name, Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    "${supplier.city} · ${messages.format("purchasing.lead", supplier.leadDays)} · " +
                        "★".repeat(supplier.rating.coerceIn(1, 5)),
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
        }
    }
}

fun purchaseOrderDetailView(messages: Messages, state: PurchaseOrderDetailUiState): AppComponent {
    val order = state.order
    val stockItem = state.stockItem
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (order == null) {
            hero(messages["purchasing.missing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("purchasing") }
            return@LazyColumn
        }
        hero(
            title = order.id,
            subtitle = "${order.supplierName} · ${order.sku}",
            badge = messages["purchasing.status." + order.status.name.lowercase()],
            color = C_PRIMARY_DARK,
        )
        card {
            Text(
                "${messages["purchasing.received"]}: ${order.received}/${order.quantity}",
                Modifier.color(C_INK).fontSize(16).bold(),
            )
            Progress(
                if (order.quantity > 0) order.received.toFloat() / order.quantity else 0f,
                Modifier.fillMaxWidth(),
            )
            Text("${messages["production.due"]}: ${order.dueLabel}", Modifier.color(C_MUTED).fontSize(13))
            stockItem?.let {
                Text(
                    "${messages["inventory.available"]}: ${it.available} · ${it.warehouse}/${it.location}",
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
        }
        if (order.status != PurchaseStatus.RECEIVED) {
            sectionTitle(messages["purchasing.receiveTitle"])
            card {
                Slider(
                    key = "receive-qty",
                    min = 1f,
                    max = (order.quantity - order.received).coerceAtLeast(1).toFloat(),
                    value = 1f,
                    label = messages["purchasing.receiveQty"],
                )
                primaryButton(messages["purchasing.receive"]) {
                    carry("receive-qty")
                    navigate("purchasing/detail", "id" to order.id, "receive" to "1")
                }
                Text(
                    messages["purchasing.receiveHint"],
                    Modifier.color(C_MUTED).fontSize(12),
                )
            }
        }
        navRow(
            icon = "🗄️",
            title = messages["inventory.title"],
            subtitle = order.sku,
            route = "inventory/item",
            payload = *arrayOf("sku" to order.sku),
        )
        ghostButton(messages["common.back"]) { navigate("purchasing") }
    }
}

// --- Service & repairs ---

fun serviceView(messages: Messages, state: ServiceUiState): AppComponent {
    val tickets = state.tickets
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["service.title"],
            subtitle = messages["service.subtitle"],
            badge = messages.format("service.openCount", tickets.count { it.status != ServiceStatus.DONE }),
            color = C_TEAL,
        )
        tickets.forEach { ticket ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(4),
                action = { navigate("service/detail", "id" to ticket.id) },
            ) {
                Text(ticket.title, Modifier.color(C_INK).fontSize(16).bold())
                Text(
                    "${ticket.id} · ${ticket.customerName} · ${ticket.priority}",
                    Modifier.color(C_MUTED).fontSize(12),
                )
                Text(
                    messages["service.status." + ticket.status.name.lowercase()] +
                        (ticket.technician.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") +
                        (ticket.dueLabel.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                    Modifier.color(serviceStatusColor(ticket.status)).fontSize(13).bold(),
                )
            }
        }
    }
}

fun serviceDetailView(messages: Messages, state: ServiceDetailUiState): AppComponent {
    val ticket = state.ticket
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (ticket == null) {
            hero(messages["service.missing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("service") }
            return@LazyColumn
        }
        hero(ticket.title, "${ticket.id} · ${ticket.customerName}", color = C_TEAL)
        card {
            Text(ticket.detail, Modifier.color(C_INK).fontSize(14))
            Divider()
            Text(
                messages["service.status." + ticket.status.name.lowercase()] +
                    " · ${ticket.priority}",
                Modifier.color(serviceStatusColor(ticket.status)).fontSize(14).bold(),
            )
            if (ticket.parts.isNotEmpty()) {
                Text(ticket.parts.joinToString(" · ") { "🔩 $it" }, Modifier.color(C_MUTED).fontSize(13))
            }
        }
        navRow(
            icon = "🧑",
            title = ticket.customerName,
            subtitle = messages["customers.view"],
            route = "customers/detail",
            payload = *arrayOf("id" to ticket.customerId),
        )
        sectionTitle(messages["service.scheduleTitle"])
        card {
            DatePicker(key = "svc-date", label = messages["service.date"], value = ticket.dueLabel.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) } ?: "", modifier = Modifier.fillMaxWidth())
            Dropdown(
                key = "svc-tech",
                options = listOf("Jonas Weber", "David Rossi", "Marta Klein", "Anna Mayer"),
                selected = ticket.technician.ifBlank { "Jonas Weber" },
                label = messages["service.technician"],
                modifier = Modifier.fillMaxWidth(),
            )
            primaryButton(messages["service.schedule"]) {
                carry("svc-date", "svc-tech")
                navigate("service/detail", "id" to ticket.id, "schedule" to "1")
            }
        }
        when (ticket.status) {
            ServiceStatus.SCHEDULED, ServiceStatus.OPEN -> {
                ghostButton(messages["service.start"]) {
                    navigate("service/detail", "id" to ticket.id, "start" to "1")
                }
            }
            ServiceStatus.IN_PROGRESS -> {
                primaryButton(messages["service.complete"]) {
                    dialog(
                        title = messages["service.completeTitle"],
                        message = messages["service.completeText"],
                    ) {
                        navigate("service/detail", "id" to ticket.id, "complete" to "1")
                    }
                }
            }
            ServiceStatus.DONE -> {
                Column(Modifier.fillMaxWidth().color(C_SUCCESS_BG).corner(18).padding(16)) {
                    Text("✅ " + messages["service.doneNote"], Modifier.color(C_SUCCESS).fontSize(15).bold())
                }
            }
        }
        ghostButton(messages["common.back"]) { navigate("service") }
    }
}

// --- Delivery detail ---

fun deliveryDetailView(messages: Messages, state: DeliveryDetailUiState): AppComponent {
    val delivery = state.delivery
    val viewport = state.viewport
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (delivery == null) {
            hero(messages["delivery.missing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("delivery") }
            return@LazyColumn
        }
        hero(
            title = "${delivery.id} · ${delivery.customer}",
            subtitle = delivery.address,
            badge = messages["delivery.status." + delivery.status.name.lowercase()],
            color = C_TEAL,
        )
        if (viewport == ViewportBucket.COMPACT) {
            // Phones: info and items stacked in one column.
            deliveryInfoCard(messages, delivery)
            sectionTitle(messages["delivery.items"])
            deliveryItemsCard(messages, delivery)
        } else {
            // Tablets/desktop: info and items side by side instead of one long scroll.
            Row(Modifier.fillMaxWidth().spacing(14)) {
                Column(Modifier.weight(1f).spacing(14)) {
                    deliveryInfoCard(messages, delivery)
                }
                Column(Modifier.weight(1f).spacing(14)) {
                    sectionTitle(messages["delivery.items"])
                    deliveryItemsCard(messages, delivery)
                }
            }
        }
        sectionTitle(messages["delivery.route"])
        card {
            MapTrail(
                listOf(52.5200 to 13.4050, 52.5140 to 13.4230, 52.5050 to 13.4380),
                Modifier.fillMaxWidth(),
            )
        }
        if (delivery.status != DeliveryStatus.DELIVERED) {
            primaryButton(messages["delivery.advance"]) {
                navigate("delivery/detail", "id" to delivery.id, "advance" to "1")
            }
            if (delivery.status == DeliveryStatus.ON_THE_WAY) {
                sectionTitle(messages["delivery.proof"])
                card {
                    ImageCapture("delivery-photo", messages["delivery.photo"], Modifier.fillMaxWidth())
                    Text(messages["delivery.photoHint"], Modifier.color(C_MUTED).fontSize(12))
                }
                sectionTitle(messages["delivery.signatureTitle"])
                Signature("delivery-signature", modifier = Modifier.fillMaxWidth())
                sectionTitle(messages["delivery.reportIssue"])
                card {
                    TextField(
                        "delivery-issue",
                        value = "",
                        modifier = Modifier.fillMaxWidth(),
                        label = messages["delivery.issue"],
                    )
                    ghostButton(messages["delivery.sendIssue"]) {
                        carry("delivery-issue")
                        dialog(
                            title = messages["delivery.issueDialogTitle"],
                            message = messages["delivery.issueDialogText"],
                        ) {
                            carry("delivery-issue")
                            navigate("delivery/detail", "id" to delivery.id, "issue" to "1")
                        }
                    }
                    Text(messages["delivery.issueHint"], Modifier.color(C_MUTED).fontSize(12))
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().color(C_SUCCESS_BG).corner(18).padding(16)) {
                Text("✅ " + messages["delivery.deliveredNote"], Modifier.color(C_SUCCESS).fontSize(15).bold())
            }
        }
        ghostButton(messages["common.back"]) { navigate("delivery") }
    }
}

private fun UiScope.deliveryInfoCard(messages: Messages, delivery: Delivery) {
    card {
        Text("🕐 ${delivery.windowLabel}", Modifier.color(C_INK).fontSize(15).bold())
        if (delivery.phone.isNotBlank()) {
            Text("📞 ${delivery.phone}", Modifier.color(C_MUTED).fontSize(13))
        }
        if (delivery.driver.isNotBlank()) {
            Text("🧑 ${delivery.driver}", Modifier.color(C_MUTED).fontSize(13))
        }
        if (delivery.assembly) {
            Text("🔧 " + messages["delivery.assembly"], Modifier.color(C_TEAL).fontSize(14).bold())
        }
    }
}

private fun UiScope.deliveryItemsCard(messages: Messages, delivery: Delivery) {
    card {
        if (delivery.items.isEmpty()) {
            Text(messages["delivery.itemsEmpty"], Modifier.color(C_MUTED).fontSize(14))
        }
        delivery.items.forEach { item -> Text("📦 $item", Modifier.color(C_INK).fontSize(14)) }
    }
}

// --- Contracts list ---

fun agreementsView(messages: Messages, state: AgreementsUiState): AppComponent {
    val agreements = state.agreements
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(messages["contract.agreements"], messages["contract.agreementsSubtitle"], color = C_GREEN)
        if (agreements.isEmpty()) {
            card { Text(messages["contract.noAgreements"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        agreements.forEach { agreement ->
            Column(Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(4)) {
                Text(agreement.title, Modifier.color(C_INK).fontSize(16).bold())
                Text("${agreement.signer} · ${agreement.dateLabel}", Modifier.color(C_MUTED).fontSize(13))
                Text(
                    if (agreement.signed) "✅ " + messages["contract.signed"] else "✍️ " + messages["contract.pending"],
                    Modifier.color(if (agreement.signed) C_SUCCESS else C_AMBER).fontSize(13).bold(),
                )
                if (!agreement.signed) {
                    Button(
                        messages["contract.signNow"],
                        Modifier.fillMaxWidth().color(C_GREEN).corner(14).fontSize(15).bold().padding(top = 6),
                    ) { navigate("contract") }
                }
            }
        }
        ghostButton(messages["common.back"]) { navigate("index") }
    }
}


// --- Compatibility adapters (pre-MVVM page signatures) ---
// See ExamplePages: build typed input, run the ViewModel, render the View.

suspend fun productionPage(messages: Messages, api: BackendApi): AppComponent =
    productionView(messages, ProductionViewModel(api).uiState(PageInput.Empty, PageContext(messages)))

suspend fun workOrderDetailPage(messages: Messages, api: BackendApi, orderId: String?): AppComponent =
    workOrderDetailView(messages, WorkOrderDetailViewModel(api).uiState(PageInput.of("id" to orderId), PageContext(messages)))

suspend fun purchasingPage(messages: Messages, api: BackendApi): AppComponent =
    purchasingView(messages, PurchasingViewModel(api).uiState(PageInput.Empty, PageContext(messages)))

suspend fun purchaseOrderDetailPage(messages: Messages, api: BackendApi, orderId: String?): AppComponent =
    purchaseOrderDetailView(messages, PurchaseOrderDetailViewModel(api).uiState(PageInput.of("id" to orderId), PageContext(messages)))

suspend fun servicePage(messages: Messages, api: BackendApi): AppComponent =
    serviceView(messages, ServiceViewModel(api).uiState(PageInput.Empty, PageContext(messages)))

suspend fun serviceDetailPage(messages: Messages, api: BackendApi, ticketId: String?): AppComponent =
    serviceDetailView(messages, ServiceDetailViewModel(api).uiState(PageInput.of("id" to ticketId), PageContext(messages)))

suspend fun deliveryDetailPage(
    messages: Messages,
    api: BackendApi,
    deliveryId: String?,
    viewport: ViewportBucket = ViewportBucket.COMPACT,
): AppComponent = deliveryDetailView(
    messages,
    DeliveryDetailViewModel(api).uiState(PageInput.of("id" to deliveryId), PageContext(messages, viewport = viewport)),
)

suspend fun agreementsPage(messages: Messages, api: BackendApi): AppComponent =
    agreementsView(messages, AgreementsViewModel(api).uiState(PageInput.Empty, PageContext(messages)))
