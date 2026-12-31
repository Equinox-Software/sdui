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
import sdui_frontend.i18n.Messages
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.viewport.ViewportBucket
import sdui_frontend.ui.dsl.dialog
import sdui_frontend.ui.dsl.navigate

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

// --- Production / workshop ---

fun productionView(messages: Messages, state: ProductionUiState): AppComponent {
    val orders = state.orders
    return pageRoot(title = messages["index.production"]) {
        pageHeader(
            route = "production",
            title = messages["production.title"],
            subtitle = messages["production.subtitle"],
            badge = messages.format("production.openCount", orders.count { it.stage != ProductionStage.PACKED }),
        )
        sectionTitle(messages["production.pipeline"])
        card {
            BarChart(
                ProductionStage.entries.map { stage ->
                    messages["production.stage." + stage.name.lowercase()] to
                        orders.count { it.stage == stage }.toFloat()
                },
                Modifier.fillMaxWidth(),
            )
        }
        if (orders.isNotEmpty()) {
            Grid(
                phoneColumns = 1,
                tabletColumns = 2,
                expandedColumns = 3,
                modifier = Modifier.fillMaxWidth().spacing(12),
            ) {
                orders.forEach { order ->
                    Column(
                        Modifier.fillMaxWidth().color(C_CARD).corner(22).padding(16).spacing(8),
                        action = { navigate("production/detail", "id" to order.id) },
                    ) {
                        Row(Modifier.fillMaxWidth().spacing(12)) {
                            iconTile("🪚", C_SLATE)
                            Column(Modifier.weight(1f).spacing(4)) {
                                Text(order.title, Modifier.color(C_INK).fontSize(16).bold())
                                Text(
                                    "${order.id} · ${order.customer} · ${messages["production.due"]}: ${order.dueLabel}",
                                    Modifier.color(C_MUTED).fontSize(12),
                                )
                            }
                            Text("›", Modifier.padding(start = 4, top = 2).color(C_MUTED).fontSize(24).bold())
                        }
                        Row(Modifier.fillMaxWidth().spacing(8)) {
                            statusPill(
                                messages["production.stage." + order.stage.name.lowercase()],
                                C_SLATE,
                            )
                            if (order.assignee.isNotBlank()) {
                                pill(order.assignee, C_PRIMARY)
                            }
                        }
                        Progress((order.progress.coerceIn(0, 100)) / 100f, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

fun workOrderDetailView(messages: Messages, state: WorkOrderDetailUiState): AppComponent {
    val order = state.order
    return pageRoot(title = messages["index.production"]) {
        if (order == null) {
            pageHeader(route = "production", title = messages["production.title"])
            emptyState(messages["production.missing"], icon = "🪚", accent = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("production") }
            return@pageRoot
        }
        val stageLabel = messages["production.stage." + order.stage.name.lowercase()]
        pageHeader(
            route = "production",
            title = order.title,
            subtitle = "${order.id} · ${order.sku}",
            badge = stageLabel,
        )
        card {
            Row(Modifier.fillMaxWidth().spacing(8)) {
                statusPill(stageLabel, C_SLATE)
                if (order.assignee.isNotBlank()) {
                    pill(order.assignee, C_PRIMARY)
                }
            }
            Progress((order.progress.coerceIn(0, 100)) / 100f, Modifier.fillMaxWidth())
            Text(
                "${messages["production.due"]}: ${order.dueLabel}" +
                    (order.assignee.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                Modifier.color(C_MUTED).fontSize(13),
            )
        }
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
            noticeBanner("✅ " + messages["production.packed"], color = C_SUCCESS)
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
    return pageRoot(title = messages["index.purchasing"]) {
        pageHeader(
            route = "purchasing",
            title = messages["purchasing.title"],
            subtitle = messages["purchasing.subtitle"],
            badge = messages.format(
                "purchasing.openCount",
                orders.count { it.status != PurchaseStatus.RECEIVED },
            ),
        )
        sectionTitle(messages["purchasing.orders"])
        if (orders.isNotEmpty()) {
            Grid(
                phoneColumns = 1,
                tabletColumns = 2,
                expandedColumns = 3,
                modifier = Modifier.fillMaxWidth().spacing(12),
            ) {
                orders.forEach { order ->
                    Column(
                        Modifier.fillMaxWidth().color(C_CARD).corner(22).padding(16).spacing(8),
                        action = { navigate("purchasing/detail", "id" to order.id) },
                    ) {
                        Row(Modifier.fillMaxWidth().spacing(12)) {
                            iconTile("🧾", C_PRIMARY_DARK)
                            Column(Modifier.weight(1f).spacing(4)) {
                                Text("${order.id} · ${order.supplierName}", Modifier.color(C_INK).fontSize(16).bold())
                                Text(
                                    "${order.sku}: ${order.received}/${order.quantity} · ${order.dueLabel}",
                                    Modifier.color(C_MUTED).fontSize(12),
                                )
                            }
                            Text("›", Modifier.padding(start = 4, top = 2).color(C_MUTED).fontSize(24).bold())
                        }
                        statusPill(
                            messages["purchasing.status." + order.status.name.lowercase()],
                            purchaseStatusColor(order.status),
                        )
                        Progress(
                            if (order.quantity > 0) order.received.toFloat() / order.quantity else 0f,
                            Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        sectionTitle(messages["purchasing.suppliers"])
        suppliers.forEach { supplier ->
            card {
                Row(Modifier.fillMaxWidth().spacing(12)) {
                    iconTile("🏭", C_BROWN)
                    Column(Modifier.weight(1f).spacing(4)) {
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
    }
}

fun purchaseOrderDetailView(messages: Messages, state: PurchaseOrderDetailUiState): AppComponent {
    val order = state.order
    val stockItem = state.stockItem
    return pageRoot(title = messages["index.purchasing"]) {
        if (order == null) {
            pageHeader(route = "purchasing", title = messages["purchasing.title"])
            emptyState(messages["purchasing.missing"], icon = "🧾", accent = C_PRIMARY_DARK)
            ghostButton(messages["common.back"]) { navigate("purchasing") }
            return@pageRoot
        }
        val statusLabel = messages["purchasing.status." + order.status.name.lowercase()]
        pageHeader(
            route = "purchasing",
            title = order.id,
            subtitle = "${order.supplierName} · ${order.sku}",
            badge = statusLabel,
        )
        card {
            statusPill(statusLabel, purchaseStatusColor(order.status))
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
            "🗄️",
            messages["inventory.title"],
            order.sku,
            C_CARD,
            "inventory/item",
            "sku" to order.sku,
        )
        ghostButton(messages["common.back"]) { navigate("purchasing") }
    }
}

// --- Service & repairs ---

fun serviceView(messages: Messages, state: ServiceUiState): AppComponent {
    val tickets = state.tickets
    return pageRoot(title = messages["index.service"]) {
        pageHeader(
            route = "service",
            title = messages["service.title"],
            subtitle = messages["service.subtitle"],
            badge = messages.format("service.openCount", tickets.count { it.status != ServiceStatus.DONE }),
        )
        if (tickets.isEmpty()) {
            emptyState(messages["service.missing"], icon = "🔧", accent = C_TEAL)
            return@pageRoot
        }
        Grid(
            phoneColumns = 1,
            tabletColumns = 2,
            expandedColumns = 3,
            modifier = Modifier.fillMaxWidth().spacing(12),
        ) {
            tickets.forEach { ticket ->
                Column(
                    Modifier.fillMaxWidth().color(C_CARD).corner(22).padding(16).spacing(8),
                    action = { navigate("service/detail", "id" to ticket.id) },
                ) {
                    Row(Modifier.fillMaxWidth().spacing(12)) {
                        iconTile("🔧", C_TEAL)
                        Column(Modifier.weight(1f).spacing(4)) {
                            Text(ticket.title, Modifier.color(C_INK).fontSize(16).bold())
                            Text(
                                "${ticket.id} · ${ticket.customerName} · ${ticket.priority}",
                                Modifier.color(C_MUTED).fontSize(12),
                            )
                        }
                        Text("›", Modifier.padding(start = 4, top = 2).color(C_MUTED).fontSize(24).bold())
                    }
                    Row(Modifier.fillMaxWidth().spacing(8)) {
                        statusPill(
                            messages["service.status." + ticket.status.name.lowercase()],
                            serviceStatusColor(ticket.status),
                        )
                        if (ticket.technician.isNotBlank()) {
                            pill(ticket.technician, C_SLATE)
                        }
                    }
                    if (ticket.dueLabel.isNotBlank()) {
                        Text("🗓 ${ticket.dueLabel}", Modifier.color(C_MUTED).fontSize(12))
                    }
                }
            }
        }
    }
}

fun serviceDetailView(messages: Messages, state: ServiceDetailUiState): AppComponent {
    val ticket = state.ticket
    return pageRoot(title = messages["index.service"]) {
        if (ticket == null) {
            pageHeader(route = "service", title = messages["service.title"])
            emptyState(messages["service.missing"], icon = "🔧", accent = C_TEAL)
            ghostButton(messages["common.back"]) { navigate("service") }
            return@pageRoot
        }
        val statusLabel = messages["service.status." + ticket.status.name.lowercase()]
        pageHeader(
            route = "service",
            title = ticket.title,
            subtitle = "${ticket.id} · ${ticket.customerName}",
            badge = statusLabel,
        )
        card {
            Text(ticket.detail, Modifier.color(C_INK).fontSize(14))
            Divider()
            statusPill("$statusLabel · ${ticket.priority}", serviceStatusColor(ticket.status))
            if (ticket.parts.isNotEmpty()) {
                Text(ticket.parts.joinToString(" · ") { "🔩 $it" }, Modifier.color(C_MUTED).fontSize(13))
            }
        }
        navRow(
            "🧑",
            ticket.customerName,
            messages["customers.view"],
            C_CARD,
            "customers/detail",
            "id" to ticket.customerId,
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
                noticeBanner("✅ " + messages["service.doneNote"], color = C_SUCCESS)
            }
        }
        ghostButton(messages["common.back"]) { navigate("service") }
    }
}

// --- Delivery detail ---

fun deliveryDetailView(messages: Messages, state: DeliveryDetailUiState): AppComponent {
    val delivery = state.delivery
    val viewport = state.viewport
    return pageRoot(title = messages["index.delivery"]) {
        if (delivery == null) {
            pageHeader(route = "delivery", title = messages["delivery.title"])
            emptyState(messages["delivery.missing"], icon = "🚚", accent = C_TEAL)
            ghostButton(messages["common.back"]) { navigate("delivery") }
            return@pageRoot
        }
        val statusLabel = messages["delivery.status." + delivery.status.name.lowercase()]
        val statusColor = deliveryStatusColor(delivery.status)
        pageHeader(
            route = "delivery",
            title = "${delivery.id} · ${delivery.customer}",
            subtitle = delivery.address,
            badge = statusLabel,
            accent = statusColor,
            tint = tintFor(statusColor),
        )
        if (viewport == ViewportBucket.COMPACT) {
            deliveryInfoCard(messages, delivery)
            sectionTitle(messages["delivery.items"])
            deliveryItemsCard(messages, delivery)
        } else {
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
            noticeBanner("✅ " + messages["delivery.deliveredNote"], color = C_SUCCESS)
        }
        ghostButton(messages["common.back"]) { navigate("delivery") }
    }
}

private fun UiScope.deliveryInfoCard(messages: Messages, delivery: Delivery) {
    card {
        Row(Modifier.fillMaxWidth().spacing(12)) {
            iconTile("🕐", C_PRIMARY)
            Column(Modifier.weight(1f).spacing(4)) {
                if (delivery.windowLabel.isNotBlank()) {
                    Text(delivery.windowLabel, Modifier.color(C_INK).fontSize(15).bold())
                }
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
    }
}

private fun UiScope.deliveryItemsCard(messages: Messages, delivery: Delivery) {
    card {
        if (delivery.items.isEmpty()) {
            Text(messages["delivery.itemsEmpty"], Modifier.color(C_MUTED).fontSize(14))
        }
        delivery.items.forEach { item ->
            Row(Modifier.fillMaxWidth().spacing(10)) {
                iconTile("📦", C_BROWN, size = 34, corner = 12)
                Text(item, Modifier.weight(1f).color(C_INK).fontSize(14))
            }
        }
    }
}

// --- Contracts list ---

fun agreementsView(messages: Messages, state: AgreementsUiState): AppComponent {
    val agreements = state.agreements
    return pageRoot(title = messages["index.contract"]) {
        pageHeader(
            route = "contract",
            title = messages["contract.agreements"],
            subtitle = messages["contract.agreementsSubtitle"],
        )
        if (agreements.isEmpty()) {
            emptyState(messages["contract.noAgreements"], icon = "✍️", accent = C_GREEN)
        }
        agreements.forEach { agreement ->
            val statusColor = if (agreement.signed) C_SUCCESS else C_AMBER
            card {
                Row(Modifier.fillMaxWidth().spacing(12)) {
                    avatarTile(initials(agreement.signer), if (agreement.signed) C_GREEN else C_AMBER)
                    Column(Modifier.weight(1f).spacing(4)) {
                        Text(agreement.title, Modifier.color(C_INK).fontSize(16).bold())
                        Text("${agreement.signer} · ${agreement.dateLabel}", Modifier.color(C_MUTED).fontSize(13))
                        statusPill(
                            if (agreement.signed) messages["contract.signed"] else messages["contract.pending"],
                            statusColor,
                        )
                    }
                }
                if (!agreement.signed) {
                    accentButton(messages["contract.signNow"], Modifier.fillMaxWidth(), C_GREEN) {
                        navigate("contract")
                    }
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
