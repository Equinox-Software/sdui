package sdui_frontend.pages

import sdui_frontend.demo.DemoShop
import sdui_frontend.demo.DemoWarehouse
import sdui_frontend.i18n.Messages
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.requestCapability
import sdui_frontend.ui.style.FILL

/** Home page linking to every example. */
fun indexPage(messages: Messages) = Column {
    Text(messages["index.title"])
    Text(messages["index.subtitle"])
    Button(messages["index.shop"]) { navigate("shop") }
    Button(messages["index.warehouse"]) { navigate("warehouse") }
    Button(messages["index.images"]) { navigate("images") }
    Button(messages["index.basics"]) { navigate("b") }
    Button(messages["index.capabilities"]) { navigate("capabilities") }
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

// --- shop ---

fun shopPage(messages: Messages, shop: DemoShop) = Column {
    Text(messages["shop.title"])
    Button(messages["shop.cart"]) { navigate("shop/cart") }
    shop.catalog().forEach { product ->
        Column {
            Text(product.name)
            Image(product.imageUrl, Modifier.width(64).height(64))
            Text(product.price)
            Button(messages["shop.add"]) {
                navigate("shop/cart", "add" to product.id)
            }
        }
    }
}

fun cartPage(messages: Messages, shop: DemoShop) = Column {
    Text(messages["shop.cart"])
    val lines = shop.lines()
    if (lines.isEmpty()) {
        Text(messages["shop.empty"])
    } else {
        lines.forEach { line ->
            Column {
                Text("${line.product.name} x${line.quantity}")
                Text(line.subtotalCents.let { "%.2f €".format(it / 100.0) })
                Button(messages["shop.remove"]) {
                    navigate("shop/cart", "remove" to line.product.id)
                }
            }
        }
        Text("${messages["shop.total"]}: ${shop.total()}")
        Button(messages["shop.checkout"]) { navigate("shop/checkout") }
    }
    Button(messages["common.back"]) { navigate("shop") }
}

fun checkoutPage(messages: Messages, shop: DemoShop) = Column {
    Text(messages["checkout.title"])
    Text("${messages["shop.total"]}: ${shop.total()}")
    TextField("address", value = "")
    Text(messages["checkout.payment"])
    Button(messages["checkout.payOnDelivery"]) {
        carry("address")
        navigate("shop/order", "payment" to "on-delivery")
    }
    Button(messages["checkout.payNow"]) {
        requestCapability(Capability.PAYMENT, parameters = mapOf("amount" to shop.total()))
    }
    Button(messages["common.back"]) { navigate("shop/cart") }
}

fun orderPage(messages: Messages, shop: DemoShop, payment: String) = Column {
    Text(messages["order.title"])
    val lines = shop.checkout()
    Text("${messages["order.number"]}: ${lines.size}-${lines.sumOf { it.quantity }}")
    Text("${messages["order.payment"]}: ${if (payment == "on-delivery") messages["order.onDelivery"] else payment}")
    Text(messages["order.thanks"])
    Button(messages["index.shop"]) { navigate("shop") }
}

// --- warehouse ---

fun warehousePage(messages: Messages, warehouse: DemoWarehouse) = Column {
    Text(messages["warehouse.title"])

    Text(messages["warehouse.stock"])
    warehouse.stock().forEach { (sku, quantity) ->
        Text("$sku: $quantity")
    }

    Text(messages["warehouse.pallets"])
    warehouse.pallets().forEach { pallet ->
        Text("${pallet.id} - ${pallet.sku} x${pallet.quantity} -> ${pallet.location ?: "-"}")
    }

    Text(messages["warehouse.locations"])
    warehouse.locations().forEach { location ->
        Text("${location.code}: ${location.pallets.size}/${location.capacity}")
    }

    Button(messages["warehouse.receive"]) { navigate("warehouse/receive") }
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

fun palletPage(
    messages: Messages,
    warehouse: DemoWarehouse,
    sku: String?,
    quantity: Int?,
) = Column {
    if (sku.isNullOrBlank() || quantity == null || quantity <= 0) {
        Text(messages["warehouse.invalid"])
    } else {
        val pallet = warehouse.receive(sku, quantity)
        Text("${messages["warehouse.pallet"]} ${pallet.id}: ${pallet.sku} x${pallet.quantity}")
        Text(messages["warehouse.locations"])
        warehouse.locations().forEach { location ->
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

fun storagePage(
    messages: Messages,
    warehouse: DemoWarehouse,
    palletId: String?,
    stellplatz: String?,
) = Column {
    if (palletId == null) {
        Text(messages["warehouse.unknownPallet"])
    } else {
        val result = warehouse.putAway(palletId, stellplatz.orEmpty())
        result.fold(
            onSuccess = { location ->
                Text("${messages["warehouse.pallet"]} $palletId -> ${messages["warehouse.location"]} ${location.code}")
            },
            onFailure = { error ->
                Text(error.message ?: messages["warehouse.locationFull"])
            },
        )
        warehouse.locations().forEach { location ->
            Text("${location.code}: ${location.pallets.size}/${location.capacity}")
        }
    }
    Button(messages["common.back"]) { navigate("warehouse") }
}
