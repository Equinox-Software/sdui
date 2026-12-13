package sdui_frontend.pages

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.toEuro
import sdui_frontend.i18n.Messages
import sdui_frontend.plugins.ServerInfo
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.download
import sdui_frontend.ui.dsl.live
import sdui_frontend.ui.dsl.requestCapability
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.requestCapability
import sdui_frontend.ui.style.FILL

/** Home page linking to the apps the signed-in user may open. */
fun indexPage(
    messages: Messages,
    apps: List<SduiApp>,
    username: String?,
    info: ServerInfo,
) = Column {
    Text(messages["index.title"])
    Text(messages["index.subtitle"])
    username?.let { Text(messages.format("index.signedIn", it)) }
    Text(messages.format("index.server", info.serverVersion, info.apiVersion))
    Text(messages.format("index.runningSince", info.startedAt, info.uptime))
    Text(messages.format("index.deployed", info.builtAt))
    if (info.demoData) Text(messages["index.demoData"])
    apps.forEach { app ->
        Button(messages[app.titleKey]) { navigate(app.route) }
    }
}

/** Shows images in different sizes to exercise loading and caching. */
fun imagesPage(messages: Messages) = Column {
    Text(messages["index.images"])
    LazyRow(Modifier.fillMaxWidth()) {
        items(1..8) { index ->
            Image("https://picsum.photos/seed/sdui-$index/300/200", Modifier.width(160).height(90))
        }
    }
    Text("Small icon:")
    Image("https://picsum.photos/seed/icon/48/48", Modifier.width(48).height(48))
    Text("Large image:")
    Image("https://picsum.photos/seed/large/800/400", Modifier.fillMaxWidth())
}

fun capabilitiesPage(messages: Messages) = Column {
    Text(messages["capabilities.title"])
    Capability.entries.forEach { capability ->
        CapabilityButton(capability)
    }
}

// --- POS ---

suspend fun posPage(messages: Messages, api: BackendApi): AppComponent {
    val products = api.products()
    val cartSize = api.cart().sumOf { it.quantity }
    return Column {
        Text(messages["shop.title"])
        Button("${messages["shop.cart"]} ($cartSize)") { navigate("pos/cart") }
        products.forEach { product ->
            Column {
                Text(product.name)
                Image(product.imageUrl, Modifier.width(64).height(64))
                Text(product.price)
                Button(messages["shop.add"]) {
                    navigate("pos/cart", "add" to product.id)
                }
            }
        }
    }
}

suspend fun cartPage(messages: Messages, api: BackendApi, add: String?, remove: String?): AppComponent {
    add?.let { api.addToCart(it) }
    remove?.let { api.removeFromCart(it) }
    val lines = api.cart()
    val total = lines.sumOf { it.subtotalCents }
    return Column {
        Text(messages["shop.cart"])
        if (lines.isEmpty()) {
            Text(messages["shop.empty"])
        } else {
            lines.forEach { line ->
                Column {
                    Text("${line.product.name} x${line.quantity}")
                    Text(line.subtotalCents.toEuro())
                    Button(messages["shop.remove"]) {
                        navigate("pos/cart", "remove" to line.product.id)
                    }
                }
            }
            Text("${messages["shop.total"]}: ${total.toEuro()}")
            Button(messages["shop.checkout"]) { navigate("pos/checkout") }
        }
        Button(messages["common.back"]) { navigate("pos") }
    }
}

suspend fun checkoutPage(messages: Messages, api: BackendApi): AppComponent {
    val total = api.cart().sumOf { it.subtotalCents }
    return Column {
        Text(messages["checkout.title"])
        Text("${messages["shop.total"]}: ${total.toEuro()}")
        TextField("address", value = "")
        Text(messages["checkout.payment"])
        Button(messages["checkout.payOnDelivery"]) {
            carry("address")
            navigate("pos/order", "payment" to "on-delivery")
        }
        Button(messages["checkout.payNow"]) {
            requestCapability(Capability.PAYMENT, parameters = mapOf("amount" to total.toEuro()))
        }
        Button(messages["common.back"]) { navigate("pos/cart") }
    }
}

suspend fun orderPage(messages: Messages, api: BackendApi, payment: String): AppComponent {
    val order = api.checkout(payment)
    return Column {
        Text(messages["order.title"])
        Text("${messages["order.number"]}: ${order.id}")
        order.lines.forEach { line ->
            Text("${line.product.name} x${line.quantity}")
        }
        Text("${messages["shop.total"]}: ${order.total}")
        Text(
            "${messages["order.payment"]}: " +
                if (payment == "on-delivery") messages["order.onDelivery"] else payment,
        )
        Text(messages["order.thanks"])
        Button(messages["index.pos"]) { navigate("pos") }
    }
}

// --- Contract ---

fun contractPage(messages: Messages) = Column {
    Text(messages["contract.title"])
    Text(messages["contract.text"])
    TextField("name", value = "")
    Text(messages["contract.signature"])
    Signature("signature")
    Button(messages["contract.finish"]) {
        carry("name", "signature")
        download("content/contract/pdf")
    }
    Button(messages["common.back"]) { navigate("index") }
}

// --- Delivery ---

suspend fun deliveryPage(messages: Messages, api: BackendApi): AppComponent {
    val deliveries = api.deliveries()
    return Column {
        Text(messages["delivery.title"])
        deliveries.forEach { delivery ->
            Column {
                Text("${delivery.id} - ${delivery.customer}")
                Text(delivery.address)
                Text(messages["delivery.status." + delivery.status.name.lowercase()])
                if (delivery.status != DeliveryStatus.DELIVERED) {
                    Button(messages["delivery.advance"]) {
                        navigate("delivery", "advance" to delivery.id)
                    }
                }
            }
        }
    }
}

// --- Inhouse ---

suspend fun inhousePage(messages: Messages, api: BackendApi): AppComponent {
    val employees = api.employees()
    val tasks = api.tasks()
    return Column {
        Text(messages["inhouse.title"])
        Text(messages["inhouse.team"])
        employees.forEach { employee ->
            Text("${employee.name} (${employee.role})")
        }
        Text(messages["inhouse.tasks"])
        tasks.forEach { task ->
            Column {
                Text((if (task.done) "[x] " else "[ ] ") + task.title + (task.assignee?.let { " - $it" } ?: ""))
                if (!task.done) {
                    Button(messages["inhouse.done"]) {
                        navigate("inhouse", "done" to task.id)
                    }
                }
            }
        }
    }
}

// --- Warehouse ---

suspend fun warehousePage(
    messages: Messages,
    api: BackendApi,
    warehouse: String,
    username: String,
    notice: String? = null,
): AppComponent {
    val stock = api.stock()
    val pallets = api.pallets()
    val locations = api.locations()
    val orders = api.pickingOrders(warehouse)
    val warehouses = api.warehouseNames()
    return Column {
        Text("${messages["warehouse.title"]} - $warehouse")
        Row {
            warehouses.forEach { name ->
                Button(name) { navigate("warehouse", "warehouse" to name) }
            }
        }

        notice?.let { Text(it) }

        Text(messages["warehouse.picking"])
        Button(messages["warehouse.create"]) { navigate("warehouse", "create" to "1") }
        orders.forEach { order ->
            Column {
                Text("${order.id}: ${order.sku} x${order.quantity} @ ${order.location} - ${order.status} ${order.assignee ?: ""}")
                when {
                    order.status == PickingStatus.OPEN -> Button(messages["warehouse.claim"]) {
                        navigate("warehouse", "claim" to order.id)
                    }
                    order.status == PickingStatus.CLAIMED && order.assignee == username -> {
                        Button(messages["warehouse.scan"]) {
                            requestCapability(Capability.BARCODE_SCANNER, resultKey = "scan")
                        }
                        Text(bind = "scan")
                        Button(messages["warehouse.confirmScan"]) {
                            carry("scan")
                            navigate("warehouse", "complete" to order.id)
                        }
                    }
                    else -> Unit
                }
            }
        }

        Text(messages["warehouse.stock"])
        if (stock.isEmpty()) Text("-") else stock.forEach { (sku, quantity) -> Text("$sku: $quantity") }

        Text(messages["warehouse.pallets"])
        pallets.forEach { pallet ->
            Text("${pallet.id} - ${pallet.sku} x${pallet.quantity} -> ${pallet.location ?: "-"}")
        }

        Text(messages["warehouse.locations"])
        locations.forEach { location ->
            Text("${location.code}: ${location.pallets.size}/${location.capacity}")
        }

        Button(messages["warehouse.receive"]) { navigate("warehouse/receive") }
    }.live("/events/warehouse?warehouse=$warehouse")
}

fun receivePage(messages: Messages) = Column {
    Text(messages["warehouse.receive"])
    TextField("sku", value = "")
    TextField("quantity", value = "1")
    Button(messages["warehouse.receive"]) {
        carry("sku", "quantity")
        navigate("warehouse/pallet")
    }
    Button(messages["common.back"]) { navigate("warehouse") }
}

suspend fun palletPage(
    messages: Messages,
    api: BackendApi,
    sku: String?,
    quantity: Int?,
): AppComponent {
    val locations = api.locations()
    val pallet = if (sku.isNullOrBlank() || quantity == null || quantity <= 0) {
        null
    } else {
        api.receive(sku, quantity)
    }
    return Column {
        if (pallet == null) {
            Text(messages["warehouse.invalid"])
        } else {
            Text("${messages["warehouse.pallet"]} ${pallet.id}: ${pallet.sku} x${pallet.quantity}")
            Text(messages["warehouse.locations"])
            locations.forEach { location ->
                Text("${location.code}: ${messages["warehouse.free"]} ${location.free}")
            }
            TextField("stellplatz", value = "")
            Button(messages["warehouse.putAway"]) {
                carry("stellplatz")
                navigate("warehouse/storage", "pallet" to pallet.id)
            }
        }
        Button(messages["common.back"]) { navigate("warehouse") }
    }
}

suspend fun storagePage(
    messages: Messages,
    api: BackendApi,
    palletId: String?,
    stellplatz: String?,
): AppComponent {
    val result = palletId?.let { api.putAway(it, stellplatz.orEmpty()) }
    val locations = api.locations()
    return Column {
        when {
            palletId == null -> Text(messages["warehouse.unknownPallet"])
            result == null -> Text(messages["warehouse.unknownPallet"])
            result.isSuccess -> Text(
                "${messages["warehouse.pallet"]} $palletId -> ${messages["warehouse.location"]} ${result.getOrThrow().code}",
            )
            else -> Text(result.exceptionOrNull()?.message ?: messages["warehouse.locationFull"])
        }
        locations.forEach { location ->
            Text("${location.code}: ${location.pallets.size}/${location.capacity}")
        }
        Button(messages["common.back"]) { navigate("warehouse") }
    }
}
