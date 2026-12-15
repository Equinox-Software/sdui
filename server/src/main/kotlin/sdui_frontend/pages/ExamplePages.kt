package sdui_frontend.pages

import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.viewmodel.CartUiState
import sdui_frontend.viewmodel.CartViewModel
import sdui_frontend.viewmodel.CheckoutUiState
import sdui_frontend.viewmodel.CheckoutViewModel
import sdui_frontend.viewmodel.DeliveryUiState
import sdui_frontend.viewmodel.DeliveryViewModel
import sdui_frontend.viewmodel.IndexUiState
import sdui_frontend.viewmodel.InhouseUiState
import sdui_frontend.viewmodel.InhouseViewModel
import sdui_frontend.viewmodel.NotificationsUiState
import sdui_frontend.viewmodel.OrderUiState
import sdui_frontend.viewmodel.OrderViewModel
import sdui_frontend.viewmodel.PalletUiState
import sdui_frontend.viewmodel.PalletViewModel
import sdui_frontend.viewmodel.PosUiState
import sdui_frontend.viewmodel.PosViewModel
import sdui_frontend.viewmodel.ProductDetailUiState
import sdui_frontend.viewmodel.ProductDetailViewModel
import sdui_frontend.viewmodel.StorageUiState
import sdui_frontend.viewmodel.StorageViewModel
import sdui_frontend.viewmodel.WarehouseUiState
import sdui_frontend.viewmodel.WarehouseViewModel
import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.CartLine
import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.Product
import sdui_frontend.domain.ProductUnit
import sdui_frontend.domain.toEuro
import sdui_frontend.domain.toQuantityLabel
import sdui_frontend.i18n.Messages
import sdui_frontend.plugins.ServerInfo
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.TableColumn
import sdui_frontend.ui.component.TableRow
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.ChartType
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.SduiModifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.bottomSheet
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.dialog
import sdui_frontend.ui.dsl.download
import sdui_frontend.ui.dsl.live
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.pageMeta
import sdui_frontend.ui.dsl.requestCapability
import sdui_frontend.ui.dsl.toast

// --- design tokens (mirrors of the theme.json palette, so pages look branded
//     even before the client has fetched /theme) ---

internal val C_PRIMARY = 0xFF6650A4
internal val C_PRIMARY_DARK = 0xFF381E72
internal val C_LAVENDER = 0xFFEADDFF
internal val C_WHITE = 0xFFFFFFFF
internal val C_WHITE_SOFT = 0xD9FFFFFF
internal val C_INK = 0xFF1C1B1F
internal val C_MUTED = 0xFF625B71
internal val C_CARD = 0xFFF4EFFA
internal val C_GHOST = 0xFFE8DEF8
internal val C_SUCCESS = 0xFF2E7D32
internal val C_SUCCESS_BG = 0xFFE4F2E7
internal val C_TEAL = 0xFF00696D
internal val C_BLUE = 0xFF1565C0
internal val C_AMBER = 0xFF8A5A00
internal val C_ROSE = 0xFF7D5260
internal val C_GREEN = 0xFF2E5E4E
internal val C_SLATE = 0xFF455A64
internal val C_BROWN = 0xFF6D4C41

internal data class AppStyle(val icon: String, val color: Long, val descKey: String)

internal val appStyles = mapOf(
    "pos" to AppStyle("🛒", C_PRIMARY, "index.pos.desc"),
    "revenue" to AppStyle("💶", C_GREEN, "index.revenue.desc"),
    "customers" to AppStyle("🧑‍🤝‍🧑", C_BLUE, "index.customers.desc"),
    "delivery" to AppStyle("🚚", C_TEAL, "index.delivery.desc"),
    "inhouse" to AppStyle("👥", C_ROSE, "index.inhouse.desc"),
    "inventory" to AppStyle("🗄️", C_AMBER, "index.inventory.desc"),
    "warehouse" to AppStyle("📦", C_BROWN, "index.warehouse.desc"),
    "production" to AppStyle("🪚", C_SLATE, "index.production.desc"),
    "purchasing" to AppStyle("🧾", C_PRIMARY_DARK, "index.purchasing.desc"),
    "service" to AppStyle("🔧", C_TEAL, "index.service.desc"),
    "contract" to AppStyle("✍️", C_GREEN, "index.contract.desc"),
    "images" to AppStyle("🖼️", C_SLATE, "index.images.desc"),
    "capabilities" to AppStyle("📟", C_PRIMARY_DARK, "index.capabilities.desc"),
    "gallery" to AppStyle("🎛️", C_TEAL, "index.gallery.desc"),
    "notifications" to AppStyle("🔔", C_ROSE, "index.notifications.desc"),
    "b" to AppStyle("🧩", C_BROWN, "index.basics.desc"),
    "info" to AppStyle("📇", C_GREEN, "index.info.desc"),
)

// --- shared building blocks ---

/** Short unit name of an article ("piece" / "m"). */
internal fun Product.unitLabel(messages: Messages): String =
    if (unit == ProductUnit.METER) messages["shop.unit.meter"] else messages["shop.unit.piece"]

/** Price line: pieces stay plain, cut-to-length goods name their unit ("12,90 € / m"). */
internal fun Product.priceLabel(messages: Messages): String =
    if (unit == ProductUnit.METER) "$price / ${unitLabel(messages)}" else price

/** Unit suffix for stock counts (" m" for meter articles, nothing for pieces). */
internal fun unitSuffix(messages: Messages, unit: ProductUnit): String =
    if (unit == ProductUnit.METER) " " + messages["shop.unit.meter"] else ""

/** Cart quantity as shown to users: "2" for pieces, "2,5 m" for meters. */
internal fun CartLine.quantityLabel(messages: Messages): String =
    quantity.toQuantityLabel() + unitSuffix(messages, product.unit)

internal fun UiScope.hero(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    color: Long = C_PRIMARY,
) {
    Box(Modifier.fillMaxWidth().color(color).corner(24).padding(24)) {
        Column(Modifier.spacing(4)) {
            Text(title, Modifier.color(C_WHITE).fontSize(27).bold())
            subtitle?.let { Text(it, Modifier.color(C_WHITE_SOFT).fontSize(14)) }
            badge?.let {
                Text(it, Modifier.color(C_WHITE).fontSize(13).bold().padding(top = 10))
            }
        }
    }
}

internal fun UiScope.sectionTitle(text: String) {
    Text(text, Modifier.color(C_INK).fontSize(19).bold().padding(top = 14, bottom = 4))
}

internal fun UiScope.card(
    background: Long = C_CARD,
    content: UiScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().color(background).corner(20).padding(16).spacing(8),
    ) {
        content()
    }
}

internal fun UiScope.primaryButton(text: String, onClick: CAction.() -> Unit) {
    Button(
        text,
        Modifier.fillMaxWidth().color(C_PRIMARY).corner(16).fontSize(16).bold(),
        onClick,
    )
}

internal fun UiScope.ghostButton(text: String, onClick: CAction.() -> Unit) {
    Button(
        text,
        Modifier.fillMaxWidth().color(C_GHOST).corner(16).fontSize(15).bold(),
        onClick,
    )
}

internal fun UiScope.totalCard(label: String, totalCents: Int) {
    Column(
        Modifier.fillMaxWidth().color(C_PRIMARY).corner(20).padding(18).spacing(2),
    ) {
        Text(label, Modifier.color(C_LAVENDER).fontSize(13).bold())
        Text(totalCents.toEuro(), Modifier.color(C_WHITE).fontSize(28).bold())
    }
}

/** App icon tile on the homescreen: big icon, title, one-line description. Whole tile tappable. */
private fun UiScope.appTile(app: SduiApp, messages: Messages, modifier: SduiModifier) {
    val style = appStyles[app.route] ?: AppStyle("✨", C_PRIMARY, app.titleKey)
    Column(modifier.color(C_CARD).corner(20).padding(16).spacing(8), action = { navigate(app.route) }) {
        Box(Modifier.width(52).height(52).color(style.color).corner(17).center()) {
            Text(style.icon, Modifier.color(C_WHITE).fontSize(25))
        }
        Text(messages[app.titleKey], Modifier.color(C_INK).fontSize(16).bold())
        Text(messages[style.descKey], Modifier.color(C_MUTED).fontSize(12))
    }
}

/** Homescreen groups (message key -> app routes), in display order. */
internal val appGroups: List<Pair<String, List<String>>> = listOf(
    "index.group.sales" to listOf("pos", "revenue", "customers", "contract"),
    "index.group.operations" to listOf("inventory", "warehouse", "production", "purchasing", "delivery", "service"),
    "index.group.system" to listOf("inhouse", "notifications", "images", "capabilities", "gallery", "b", "info"),
)

/** Home page linking to the apps the signed-in user may open. */
fun indexPage(
    messages: Messages,
    apps: List<SduiApp>,
    username: String?,
    info: ServerInfo,
) = LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
    hero(
        title = messages["index.title"],
        subtitle = messages["index.subtitle"],
        badge = username?.let { messages.format("index.signedIn", it) },
    )
    card {
        // Icons at 20sp+ resolve to crisp Material vectors on the client
        // (smaller inline emoji render as thin monochrome glyphs).
        Row(Modifier.spacing(8)) {
            Text("🖥", Modifier.color(C_MUTED).fontSize(20))
            Text(
                messages.format("index.server", info.serverVersion, info.apiVersion),
                Modifier.color(C_INK).fontSize(14).bold(),
            )
        }
        Text(messages.format("index.runningSince", info.startedAt, info.uptime),
            Modifier.color(C_MUTED).fontSize(13))
        Text(messages.format("index.deployed", info.builtAt),
            Modifier.color(C_MUTED).fontSize(13))
        if (info.demoData) {
            Row(Modifier.spacing(8)) {
                Text("🧪", Modifier.color(C_AMBER).fontSize(20))
                Text(
                    messages["index.demoData"],
                    Modifier.color(C_AMBER).fontSize(13).bold(),
                )
            }
        }
    }
    appGroups.forEach { (groupKey, routes) ->
        val groupApps = apps.filter { it.route in routes }
        if (groupApps.isNotEmpty()) {
            sectionTitle(messages[groupKey])
            // Responsive: 2 tiles on phones, 3 on tablets, 4 on desktop/wide web.
            Grid(
                phoneColumns = 2,
                tabletColumns = 3,
                expandedColumns = 4,
                modifier = Modifier.fillMaxWidth().spacing(12),
            ) {
                groupApps.forEach { app -> appTile(app, messages, Modifier.fillMaxWidth()) }
            }
        }
    }
}

/** Shows images in different sizes to exercise loading and caching. */
fun imagesPage(messages: Messages) = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(14),
) {
    hero(messages["index.images"], messages["images.subtitle"], color = C_SLATE)
    sectionTitle(messages["images.strip"])
    LazyRow(Modifier.fillMaxWidth().spacing(12)) {
        items(1..8) { index ->
            Column(Modifier.spacing(4)) {
                Image(
                    "https://picsum.photos/seed/sdui-$index/300/200",
                    Modifier.width(180).height(110).corner(16),
                )
                Text("seed $index", Modifier.color(C_MUTED).fontSize(12))
            }
        }
    }
    card {
        Text(messages["images.small"], Modifier.color(C_INK).fontSize(15).bold())
        Image("https://picsum.photos/seed/icon/48/48", Modifier.width(48).height(48).corner(12))
    }
    card {
        Text(messages["images.large"], Modifier.color(C_INK).fontSize(15).bold())
        Image(
            "https://picsum.photos/seed/large/800/400",
            Modifier.fillMaxWidth().height(200).corner(16),
        )
    }
}

private fun capabilityStyle(capability: Capability): Pair<String, Long> = when (capability) {
    Capability.NFC -> "📶" to C_TEAL
    Capability.BLUETOOTH -> "🔵" to C_BLUE
    Capability.LOCATION -> "📍" to C_ROSE
    Capability.CAMERA -> "📷" to C_SLATE
    Capability.BARCODE_SCANNER -> "🔲" to C_PRIMARY
    Capability.PAYMENT -> "💳" to C_GREEN
}

fun capabilitiesPage(messages: Messages) = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(12),
) {
    hero(messages["capabilities.title"], messages["capabilities.subtitle"], color = C_PRIMARY_DARK)
    Capability.entries.forEach { capability ->
        val (icon, color) = capabilityStyle(capability)
        Row(
            Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(16),
            action = { requestCapability(capability) },
        ) {
            Box(Modifier.width(52).height(52).color(color).corner(16).center()) {
                Text(icon, Modifier.color(C_WHITE).fontSize(24))
            }
            Column(Modifier.padding(start = 16).weight(1f).spacing(2)) {
                Text(capability.name, Modifier.color(C_INK).fontSize(17).bold())
                Text(
                    messages["capabilities.desc." + capability.name.lowercase()],
                    Modifier.color(C_MUTED).fontSize(13),
                )
            }
            Text("›", Modifier.padding(start = 10, top = 6).color(C_MUTED).fontSize(28).bold())
        }
    }
}

// --- POS ---

/** Deliberate emoji tile per furniture article - the mock image URLs are random stock photos. */
private fun UiScope.productTile(productId: String, size: Int) {
    val (emoji, tint) = when {
        "sofa" in productId -> "🛋️" to 0xFFEADDFF
        "table" in productId -> "🍴" to 0xFFFFF1DC
        "wardrobe" in productId -> "🚪" to 0xFFFCE7F3
        "chair" in productId -> "🪑" to 0xFFFFEFC2
        "shelf" in productId -> "📚" to 0xFFE3F2FD
        "bed" in productId -> "🛏️" to 0xFFE4F3E3
        "desk" in productId -> "💻" to 0xFFEFDECD
        "lamp" in productId -> "💡" to 0xFFFFE3D3
        "svc-" in productId -> "🧰" to C_GHOST
        else -> "🪑" to C_CARD
    }
    Box(Modifier.width(size).height(size).color(tint).corner(16).center()) {
        Text(emoji, Modifier.color(C_INK).fontSize(size / 2))
    }
}

/** POS overview View: renders [PosUiState] only - fetching and filtering live in PosViewModel. */
fun posView(messages: Messages, state: PosUiState): AppComponent {
    val departments = state.departments
    val products = state.products
    val services = state.services
    val room = state.room
    val query = state.query
    val cartSize = state.cartSize
    val cartTotal = state.cartTotalCents
    val stockById = state.stockById
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["shop.title"],
            subtitle = messages["shop.subtitle"],
            badge = if (cartSize > 0) {
                messages.format("shop.cartBadge", cartSize.toQuantityLabel(), cartTotal.toEuro())
            } else {
                null
            },
        )
        Row(
            Modifier.fillMaxWidth().color(C_PRIMARY_DARK).corner(20).padding(16),
            action = { navigate("pos/cart") },
        ) {
            Text("🛒", Modifier.color(C_WHITE).fontSize(24))
            Column(Modifier.padding(start = 14).weight(1f).spacing(2)) {
                Text(messages["shop.cart"], Modifier.color(C_WHITE).fontSize(17).bold())
                Text(
                    if (cartSize == 0.0) messages["shop.cartEmptyHint"] else messages["shop.tapToCart"],
                    Modifier.color(C_LAVENDER).fontSize(13),
                )
            }
            Text("›", Modifier.padding(start = 10, top = 4).color(C_WHITE).fontSize(28).bold())
        }
        // Article search: the server filters, the client sends the text back.
        card {
            TextField(
                "pos-query",
                value = query ?: "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["shop.search"],
            )
            Row(Modifier.spacing(8)) {
                Button(
                    messages["shop.searchButton"],
                    Modifier.color(C_PRIMARY).corner(14).fontSize(14).bold().weight(1f),
                ) {
                    carry("pos-query")
                    navigate("pos", "room" to (room ?: "All"))
                }
                if (query != null) {
                    Button(
                        messages["shop.clearSearch"],
                        Modifier.color(C_GHOST).corner(14).fontSize(14).bold().weight(1f),
                    ) {
                        navigate("pos", "room" to (room ?: "All"), "pos-query" to "")
                    }
                }
            }
        }
        // Room / collection filter chips.
        LazyRow(Modifier.fillMaxWidth().spacing(8)) {
            items(listOf("All") + departments) { dept ->
                Button(
                    if (dept == "All") messages["shop.all"] else dept,
                    Modifier.color(if (dept == room || (dept == "All" && room.isNullOrBlank())) C_PRIMARY else C_CARD)
                        .corner(14).fontSize(14).bold(),
                ) { navigate("pos", "room" to dept) }
            }
        }
        sectionTitle(messages["shop.menu"])
        if (products.isEmpty()) {
            card { Text(messages["shop.noArticles"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        // Responsive: one wide card per row on phones, 2-3 per row on larger screens.
        Grid(
            phoneColumns = 1,
            tabletColumns = 2,
            expandedColumns = 3,
            modifier = Modifier.fillMaxWidth().spacing(14),
        ) {
        products.forEach { product ->
            val stock = stockById[product.id]
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(14).spacing(12),
                action = { navigate("pos/product", "id" to product.id) },
            ) {
                Row(Modifier.spacing(14)) {
                    productTile(product.id, 88)
                    Column(Modifier.spacing(4)) {
                        Text(product.name, Modifier.color(C_INK).fontSize(19).bold())
                        if (product.articleLabel.isNotBlank()) {
                            Text(
                                "${messages["shop.articleNo"]}: ${product.articleLabel}",
                                Modifier.color(C_MUTED).fontSize(12),
                            )
                        }
                        if (product.detail.isNotBlank()) {
                            Text(product.detail, Modifier.color(C_MUTED).fontSize(12))
                        }
                        Text(product.priceLabel(messages), Modifier.color(C_PRIMARY).fontSize(18).bold())
                        stock?.let { item ->
                            val available = "${item.available}${unitSuffix(messages, product.unit)}"
                            Text(
                                if (item.low) messages.format("shop.lowStock", available)
                                else messages.format("shop.inStock", available),
                                Modifier.color(if (item.low) C_AMBER else C_SUCCESS).fontSize(12).bold(),
                            )
                        }
                    }
                }
                Button(
                    messages["shop.add"],
                    Modifier.fillMaxWidth().color(C_PRIMARY).corner(14).fontSize(15).bold(),
                ) {
                    navigate("pos/cart", "add" to product.id)
                }
            }
        }
        }
        sectionTitle(messages["shop.services"])
        Text(messages["shop.servicesHint"], Modifier.color(C_MUTED).fontSize(13))
        services.forEach { service ->
            Row(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14),
                action = { navigate("pos/cart", "add" to service.id) },
            ) {
                productTile(service.id, 52)
                Column(Modifier.padding(start = 12).weight(1f).spacing(2)) {
                    Text(service.name, Modifier.color(C_INK).fontSize(16).bold())
                    Text(service.detail, Modifier.color(C_MUTED).fontSize(12))
                    Text(
                        "${service.articleLabel} · ${service.price}",
                        Modifier.color(C_PRIMARY).fontSize(14).bold(),
                    )
                }
                Text("+", Modifier.padding(start = 8, top = 2).color(C_PRIMARY).fontSize(26).bold())
            }
        }
    }
}

/** Article detail: photo swiper, versions, finish (variant), quantity, stock, add-to-cart. */
fun productDetailView(messages: Messages, state: ProductDetailUiState): AppComponent {
    val product = state.product
    val stockItem = state.stockItem
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (product == null) {
            hero(messages["shop.articleMissing"], color = C_SLATE)
            ghostButton(messages["common.back"]) { navigate("pos") }
            return@LazyColumn
        }
        hero(product.name, product.detail.ifBlank { null }, color = C_PRIMARY)
        sectionTitle(messages["shop.gallery"])
        ImageSwiper(
            images = state.images,
            key = "article-image",
            label = product.name,
            modifier = Modifier.fillMaxWidth(),
        )
        sectionTitle(messages["shop.versions"])
        ChipGroup(
            key = "article-version",
            options = state.versions,
            selected = product.articleLabel,
            label = messages["shop.version"],
            modifier = Modifier.fillMaxWidth(),
        )
        Text(messages["shop.versionHint"], Modifier.color(C_MUTED).fontSize(12))
        card {
            productTile(product.id, 96)
            if (product.articleLabel.isNotBlank()) {
                Text(
                    "${messages["shop.articleNo"]}: ${product.articleLabel}",
                    Modifier.color(C_INK).fontSize(14).bold(),
                )
            }
            Text("${messages["shop.department"]}: ${product.department}", Modifier.color(C_MUTED).fontSize(13))
            Text(product.priceLabel(messages), Modifier.color(C_PRIMARY).fontSize(22).bold())
            stockItem?.let { item ->
                Text(
                    if (item.low) messages.format("shop.lowStock", "${item.available}${unitSuffix(messages, product.unit)}")
                    else messages.format("shop.inStock", "${item.available}${unitSuffix(messages, product.unit)}"),
                    Modifier.color(if (item.low) C_AMBER else C_SUCCESS).fontSize(13).bold(),
                )
                Text(
                    "${messages["warehouse.location"]}: ${item.location} · ${item.warehouse}",
                    Modifier.color(C_MUTED).fontSize(12),
                )
            }
        }
        sectionTitle(messages["shop.finish"])
        Dropdown(
            key = "finish",
            options = listOf("Oak oiled", "Walnut", "White lacquer", "Stone grey fabric", "Bouclé cream"),
            selected = "Oak oiled",
            label = messages["shop.finish"],
            modifier = Modifier.fillMaxWidth(),
        )
        sectionTitle(messages["shop.quantity"])
        // Pieces snap to whole units; meters are cut to length (10 cm steps).
        if (product.unit == ProductUnit.METER) {
            Slider(key = "qty", min = 0.5f, max = 10f, value = 1f, step = 0.1f, label = messages["shop.quantity"])
        } else {
            Slider(key = "qty", min = 1f, max = 10f, value = 1f, step = 1f, label = messages["shop.quantity"])
        }
        Text(
            messages["shop.reservedHint"],
            Modifier.color(C_MUTED).fontSize(12),
        )
        primaryButton(messages["shop.add"]) {
            carry("finish", "qty")
            navigate("pos/cart", "add" to product.id)
        }
        ghostButton(messages["common.back"]) { navigate("pos") }
    }
}

fun cartView(messages: Messages, state: CartUiState): AppComponent {
    val appliedPercent = state.appliedPercent
    val lines = state.lines
    val subtotal = state.subtotalCents
    val discount = state.discountCents
    val total = state.totalCents
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(
            title = messages["shop.cart"],
            subtitle = if (lines.isEmpty()) messages["shop.empty"] else messages["shop.cartSubtitle"],
        )
        if (lines.isEmpty()) {
            card {
                Text("🛒", Modifier.padding(start = 4).fontSize(36))
                Text(messages["shop.empty"], Modifier.color(C_INK).fontSize(16))
                primaryButton(messages["shop.continue"]) { navigate("pos") }
            }
        } else {
            lines.forEach { line ->
                Column(
                    Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(14).spacing(10),
                ) {
                    Row(Modifier.spacing(12)) {
                        productTile(line.product.id, 60)
                        Column(Modifier.spacing(2)) {
                            Text(
                                "${line.product.name} x${line.quantityLabel(messages)}",
                                Modifier.color(C_INK).fontSize(17).bold(),
                            )
                            if (line.product.articleLabel.isNotBlank()) {
                                Text(
                                    "${messages["shop.articleNo"]}: ${line.product.articleLabel}",
                                    Modifier.color(C_MUTED).fontSize(11),
                                )
                            }
                            line.variant?.let { variantLabel ->
                                Text(variantLabel, Modifier.color(C_MUTED).fontSize(12))
                            }
                            Text(
                                "${line.product.priceLabel(messages)} " + messages["shop.each"],
                                Modifier.color(C_MUTED).fontSize(13),
                            )
                        }
                    }
                    Row(Modifier.spacing(8)) {
                        Text(messages["shop.quantity"] + ": " + line.quantityLabel(messages),
                            Modifier.color(C_MUTED).fontSize(14))
                        Text(line.subtotalCents.toEuro(), Modifier.color(C_PRIMARY).fontSize(17).bold())
                    }
                    Button(
                        messages["shop.remove"],
                        Modifier.color(0xFFF6DDDA).corner(12).fontSize(14).bold(),
                    ) {
                        navigate("pos/cart", "remove" to line.product.id)
                    }
                }
            }
            sectionTitle(messages["shop.discount"])
            card {
                if (appliedPercent > 0) {
                    Text(
                        messages.format("shop.discountApplied", appliedPercent, discount.toEuro()),
                        Modifier.color(C_SUCCESS).fontSize(15).bold(),
                    )
                }
                TextField(
                    "discount-code",
                    value = "",
                    modifier = Modifier.fillMaxWidth(),
                    label = messages["shop.discountCode"],
                )
                Text(messages["shop.discountHint"], Modifier.color(C_MUTED).fontSize(12))
                ghostButton(messages["shop.applyDiscount"]) {
                    carry("discount-code")
                    navigate("pos/cart")
                }
            }
            Column(
                Modifier.fillMaxWidth().color(C_PRIMARY).corner(20).padding(18).spacing(2),
            ) {
                Row(Modifier.spacing(8)) {
                    Text("${messages["shop.subtotal"]}:", Modifier.color(C_LAVENDER).fontSize(14).bold())
                    Text(subtotal.toEuro(), Modifier.color(C_WHITE).fontSize(16).bold())
                }
                if (discount > 0) {
                    Row(Modifier.spacing(8)) {
                        Text("${messages["shop.discount"]}:", Modifier.color(C_LAVENDER).fontSize(14).bold())
                        Text("-${discount.toEuro()}", Modifier.color(C_WHITE).fontSize(16).bold())
                    }
                }
                Row(Modifier.spacing(8)) {
                    Text("${messages["shop.total"]}:", Modifier.color(C_LAVENDER).fontSize(14).bold())
                    Text(total.toEuro(), Modifier.color(C_WHITE).fontSize(24).bold())
                }
            }
            primaryButton(messages["shop.checkout"]) { navigate("pos/checkout") }
        }
        ghostButton(messages["common.back"]) { navigate("pos") }
    }
}

fun checkoutView(messages: Messages, state: CheckoutUiState): AppComponent {
    val payment = state.payment
    val customerId = state.customerId
    val subtotal = state.subtotalCents
    val discountPercent = state.discountPercent
    val total = state.totalCents
    val customer = state.customer
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(messages["checkout.title"], messages["checkout.subtitle"], color = C_PRIMARY_DARK)
        totalCard(messages["shop.total"], total)
        if (discountPercent > 0) {
            Text(
                messages.format("shop.discountApplied", discountPercent, (subtotal * discountPercent / 100).toEuro()),
                Modifier.color(C_SUCCESS).fontSize(13).bold(),
            )
        }

        sectionTitle(messages["checkout.customer"])
        card {
            if (customer != null) {
                Text(customer.name, Modifier.color(C_INK).fontSize(17).bold())
                Text(
                    listOf(customer.address, customer.city).filter { it.isNotBlank() }.joinToString(" "),
                    Modifier.color(C_MUTED).fontSize(13),
                )
                Text(customer.phone, Modifier.color(C_MUTED).fontSize(13))
            } else {
                Text(messages["checkout.noCustomer"], Modifier.color(C_MUTED).fontSize(14))
            }
            ghostButton(messages["checkout.selectCustomer"]) {
                navigate("customers", "select" to "1", "returnTo" to "pos/checkout")
            }
        }

        sectionTitle(messages["checkout.address"])
        Text(messages["checkout.addressHint"], Modifier.color(C_MUTED).fontSize(13))
        TextField(
            "address",
            value = customer?.let { listOf(it.address, it.city).filter { s -> s.isNotBlank() }.joinToString(" ") } ?: "",
            modifier = Modifier.fillMaxWidth(),
            label = messages["checkout.address"],
        )

        sectionTitle(messages["checkout.payment"])
        val methods = listOf(
            Triple("on-delivery", "💵", messages["checkout.payOnDelivery"] to messages["checkout.payOnDelivery.desc"]),
            Triple("invoice", "🧾", messages["checkout.payInvoice"] to messages["checkout.payInvoice.desc"]),
            Triple("prepaid", "🏦", messages["checkout.payPrepaid"] to messages["checkout.payPrepaid.desc"]),
            Triple("card", "💳", messages["checkout.payNow"] to messages["checkout.payNow.desc"]),
        )
        methods.forEach { (key, icon, labels) ->
            val selected = payment == key
            Row(
                Modifier.fillMaxWidth().color(if (selected) C_LAVENDER else C_CARD).corner(20).padding(16),
                action = {
                    navigate(
                        "pos/checkout",
                        "payment" to key,
                        "customer" to (customerId ?: ""),
                    )
                },
            ) {
                Text(icon, Modifier.color(C_INK).fontSize(26))
                Column(Modifier.padding(start = 14).weight(1f).spacing(2)) {
                    Text(labels.first, Modifier.color(C_INK).fontSize(17).bold())
                    Text(labels.second, Modifier.color(C_MUTED).fontSize(13))
                }
                if (selected) {
                    Text("✓", Modifier.padding(start = 10, top = 4).color(C_PRIMARY).fontSize(24).bold())
                }
            }
        }

        // Payment details for the selected method.
        sectionTitle(messages["checkout.paymentDetails"])
        card {
            when (payment) {
                "invoice" -> {
                    Text(messages["checkout.invoiceDetails"], Modifier.color(C_INK).fontSize(14))
                    Text(messages.format("checkout.invoiceDue", total.toEuro()), Modifier.color(C_MUTED).fontSize(13))
                }
                "prepaid" -> {
                    Text(messages["checkout.prepaidDetails"], Modifier.color(C_INK).fontSize(14))
                    Text("IBAN DE89 3704 0044 0532 0130 00", Modifier.color(C_PRIMARY).fontSize(14).bold())
                    Text(
                        messages.format("checkout.prepaidRef", total.toEuro()),
                        Modifier.color(C_MUTED).fontSize(13),
                    )
                }
                "card" -> {
                    Text(messages["checkout.cardDetails"], Modifier.color(C_INK).fontSize(14))
                    ghostButton(messages["checkout.payNow"]) {
                        requestCapability(Capability.PAYMENT, parameters = mapOf("amount" to total.toEuro()))
                    }
                }
                else -> {
                    Text(messages["checkout.cashDetails"], Modifier.color(C_INK).fontSize(14))
                    TextField(
                        "given",
                        value = "",
                        modifier = Modifier.fillMaxWidth(),
                        label = messages["checkout.givenAmount"],
                    )
                    Text(
                        messages["checkout.changeHint"],
                        Modifier.color(C_MUTED).fontSize(12),
                    )
                }
            }
        }

        primaryButton(messages["checkout.confirm"]) {
            carry("address", "given")
            navigate("pos/order", "payment" to payment, "customer" to (customerId ?: ""))
        }
        ghostButton(messages["common.back"]) { navigate("pos/cart") }
    }
}

fun orderView(messages: Messages, state: OrderUiState): AppComponent {
    val order = state.order
    val payment = state.payment
    val totalCents = order.totalCents
    val customer = state.customer
    val givenCents = state.givenCents
    val changeCents = state.changeCents
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        Column(
            Modifier.fillMaxWidth().color(C_SUCCESS).corner(24).padding(24).spacing(4),
        ) {
            Text("🎉", Modifier.color(C_WHITE).fontSize(34))
            Text(messages["order.title"], Modifier.color(C_WHITE).fontSize(26).bold())
            Text(messages["order.thanks"], Modifier.color(C_WHITE).fontSize(14))
        }
        card {
            Text(
                "${messages["order.number"]}: ${order.id}",
                Modifier.color(C_INK).fontSize(17).bold(),
            )
            order.lines.forEach { line ->
                Text("${line.product.name} x${line.quantityLabel(messages)}", Modifier.color(C_INK).fontSize(14))
            }
            Divider()
            Row(Modifier.spacing(8)) {
                Text("${messages["shop.total"]}:", Modifier.color(C_INK).fontSize(15).bold())
                Text(totalCents.toEuro(), Modifier.color(C_PRIMARY).fontSize(17).bold())
            }
            Text(
                "${messages["order.payment"]}: " + when (payment) {
                    "on-delivery" -> messages["order.onDelivery"]
                    "invoice" -> messages["order.onInvoice"]
                    "prepaid" -> messages["order.prepaid"]
                    "card" -> messages["order.byCard"]
                    else -> payment
                },
                Modifier.color(C_MUTED).fontSize(14),
            )
            customer?.let { Text("${messages["checkout.customer"]}: ${it.name}", Modifier.color(C_MUTED).fontSize(14)) }
            if (payment == "invoice") {
                Text(messages.format("order.invoiceDue", totalCents.toEuro()), Modifier.color(C_MUTED).fontSize(14))
            }
            if (payment == "prepaid") {
                Text(messages.format("order.prepaidRef", totalCents.toEuro()), Modifier.color(C_MUTED).fontSize(14))
            }
            if (changeCents != null && changeCents >= 0) {
                Text(
                    messages.format("order.change", givenCents!!.toEuro(), changeCents.toEuro()),
                    Modifier.color(C_SUCCESS).fontSize(14).bold(),
                )
            }
        }
        sectionTitle(messages["order.nextSteps"])
        card {
            Text(messages["order.nextDelivery"], Modifier.color(C_INK).fontSize(14))
            Text(messages["order.nextInvoice"], Modifier.color(C_MUTED).fontSize(13))
        }
        primaryButton(messages["index.pos"]) { navigate("pos") }
        ghostButton(messages["index.revenue"]) { navigate("revenue") }
    }
}

// --- Contract ---

fun contractPage(messages: Messages) = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(14),
) {
    hero(messages["contract.title"], messages["contract.subtitle"], color = C_GREEN)
    card {
        Text(messages["contract.text"], Modifier.color(C_INK).fontSize(14))
    }
    TextField(
        "name",
        value = "",
        modifier = Modifier.fillMaxWidth(),
        label = messages["contract.name"],
        validation = Validation(required = true, minLength = 2, message = messages["contract.nameHint"]),
    )
    sectionTitle(messages["contract.signature"])
    Signature("signature", modifier = Modifier.fillMaxWidth())
    primaryButton(messages["contract.finish"]) {
        carry("name", "signature")
        download("content/contract/pdf")
    }
    ghostButton(messages["contract.agreements"]) { navigate("contract/list") }
    ghostButton(messages["common.back"]) { navigate("index") }
}

// --- Delivery ---

private fun deliveryStatusColor(status: DeliveryStatus): Long = when (status) {
    DeliveryStatus.OPEN -> C_AMBER
    DeliveryStatus.ON_THE_WAY -> C_BLUE
    DeliveryStatus.DELIVERED -> C_SUCCESS
}

fun deliveryView(messages: Messages, state: DeliveryUiState): AppComponent {
    val deliveries = state.deliveries
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        hero(messages["delivery.title"], messages["delivery.subtitle"], color = C_TEAL)
        deliveries.forEach { delivery ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(16).spacing(6),
            ) {
                Text(
                    "${delivery.id} - ${delivery.customer}",
                    Modifier.color(C_INK).fontSize(17).bold(),
                )
                Text(delivery.address, Modifier.color(C_MUTED).fontSize(13))
                Text(
                    messages["delivery.status." + delivery.status.name.lowercase()],
                    Modifier.color(deliveryStatusColor(delivery.status)).fontSize(14).bold(),
                )
                if (delivery.windowLabel.isNotBlank()) {
                    Text("🕐 ${delivery.windowLabel}", Modifier.color(C_MUTED).fontSize(13))
                }
                if (delivery.assembly) {
                    Text("🔧 " + messages["delivery.assembly"], Modifier.color(C_TEAL).fontSize(13).bold())
                }
                Button(
                    messages["delivery.details"],
                    Modifier.fillMaxWidth().color(C_GHOST).corner(14).fontSize(15).bold().padding(top = 6),
                ) {
                    navigate("delivery/detail", "id" to delivery.id)
                }
                if (delivery.status != DeliveryStatus.DELIVERED) {
                    Button(
                        messages["delivery.advance"],
                        Modifier.fillMaxWidth().color(C_TEAL).corner(14).fontSize(15).bold().padding(top = 6),
                    ) {
                        navigate("delivery", "advance" to delivery.id)
                    }
                }
            }
        }
    }
}

// --- Inhouse ---

internal fun initials(name: String): String =
    name.split(" ").mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase()

fun inhouseView(messages: Messages, state: InhouseUiState): AppComponent {
    val employees = state.employees
    val tasks = state.tasks
    val palette = listOf(C_PRIMARY, C_TEAL, C_ROSE, C_AMBER, C_SLATE, C_GREEN)
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(12)) {
        hero(messages["inhouse.title"], messages["inhouse.subtitle"], color = C_ROSE)
        navRow("⏱", messages["time.title"], messages["time.nav"], route = "inhouse/time")
        sectionTitle(messages["inhouse.team"])
        employees.forEachIndexed { index, employee ->
            Row(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(12),
            ) {
                Box(Modifier.width(46).height(46).color(palette[index % palette.size]).corner(23).center()) {
                    Text(
                        initials(employee.name),
                        Modifier.color(C_WHITE).fontSize(15).bold(),
                    )
                }
                Column(Modifier.spacing(2)) {
                    Text(employee.name, Modifier.color(C_INK).fontSize(16).bold())
                    Text(employee.role, Modifier.color(C_MUTED).fontSize(13))
                }
            }
        }
        sectionTitle(messages["inhouse.tasks"])
        tasks.forEach { task ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(8),
            ) {
                Text(
                    (if (task.done) "[x] " else "[ ] ") + task.title +
                        (task.assignee?.let { " - $it" } ?: ""),
                    Modifier.color(C_INK).fontSize(15).bold(),
                )
                if (task.dueLabel.isNotBlank()) {
                    Text("🗓 ${task.dueLabel}", Modifier.color(C_MUTED).fontSize(12))
                }
                if (!task.done) {
                    Button(
                        messages["inhouse.done"],
                        Modifier.fillMaxWidth().color(C_ROSE).corner(14).fontSize(15).bold(),
                    ) {
                        navigate("inhouse", "done" to task.id)
                    }
                }
            }
        }
        sectionTitle(messages["inhouse.addTask"])
        card {
            TextField(
                "task-title",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["inhouse.taskTitle"],
                validation = Validation(required = true, minLength = 3, message = messages["inhouse.taskTitleHint"]),
            )
            Dropdown(
                key = "task-assignee",
                options = employees.map { it.id },
                selected = employees.firstOrNull()?.id,
                label = messages["inhouse.assignee"],
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                "task-due",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["inhouse.due"],
            )
            primaryButton(messages["inhouse.addTask"]) {
                carry("task-title", "task-assignee", "task-due")
                navigate("inhouse", "add" to "1")
            }
        }
    }
}

// --- Warehouse ---

private fun pickingStatusColor(status: PickingStatus): Long = when (status) {
    PickingStatus.OPEN -> C_AMBER
    PickingStatus.CLAIMED -> C_BLUE
    PickingStatus.DONE -> C_SUCCESS
}

private fun pickingStatusIcon(status: PickingStatus): String = when (status) {
    PickingStatus.OPEN -> "📋"
    PickingStatus.CLAIMED -> "🙋"
    PickingStatus.DONE -> "✅"
}

fun warehouseView(messages: Messages, state: WarehouseUiState): AppComponent {
    val warehouse = state.warehouse
    val username = state.username
    val notice = state.notice
    val stock = state.stock
    val pallets = state.pallets
    val locations = state.locations
    val orders = state.orders
    val warehouses = state.warehouses
    val openOrders = state.openOrders
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(12)) {
        hero(
            title = "${messages["warehouse.title"]} — $warehouse",
            subtitle = messages["warehouse.subtitle"],
            badge = if (openOrders > 0) messages.format("warehouse.openOrders", openOrders) else null,
            color = C_AMBER,
        )
        Row(Modifier.spacing(8)) {
            warehouses.forEach { name ->
                Button(
                    name,
                    Modifier
                        .color(if (name == warehouse) C_AMBER else C_CARD)
                        .corner(14)
                        .fontSize(15)
                        .bold(),
                ) {
                    navigate("warehouse", "warehouse" to name)
                }
            }
        }

        notice?.let { message ->
            Column(
                Modifier.fillMaxWidth().color(C_SUCCESS_BG).corner(16).padding(14),
            ) {
                Text(message, Modifier.color(C_INK).fontSize(14).bold())
            }
        }

        navRow("📮", messages["ship.title"], messages["ship.nav"], route = "warehouse/ship")

        sectionTitle(messages["warehouse.picking"])
        primaryButton(messages["warehouse.create"]) { navigate("warehouse", "create" to "1") }
        if (orders.isEmpty()) {
            card { Text(messages["warehouse.status.done"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        orders.forEach { order ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(16).spacing(8),
            ) {
                Row(Modifier.spacing(12)) {
                    Text(pickingStatusIcon(order.status), Modifier.fontSize(24))
                    Column(Modifier.spacing(2)) {
                        Text(
                            "${order.id}: ${order.sku} x${order.quantity} @ ${order.location}",
                            Modifier.color(C_INK).fontSize(17).bold(),
                        )
                        Text(
                            messages["warehouse.status." + order.status.name.lowercase()] +
                                (order.assignee?.let { " · $it" } ?: ""),
                            Modifier.color(pickingStatusColor(order.status)).fontSize(13).bold(),
                        )
                    }
                }
                when {
                    order.status == PickingStatus.OPEN -> Button(
                        messages["warehouse.claim"],
                        Modifier.fillMaxWidth().color(C_AMBER).corner(14).fontSize(15).bold(),
                    ) {
                        navigate("warehouse", "claim" to order.id)
                    }
                    order.status == PickingStatus.CLAIMED && order.assignee == username -> {
                        // The scanner writes straight into the field: the code can
                        // be scanned or typed, and both end up under "scan".
                        TextField(
                            "scan",
                            value = "",
                            modifier = Modifier.fillMaxWidth(),
                            label = messages["warehouse.scan"],
                            scan = Capability.BARCODE_SCANNER,
                        )
                        primaryButton(messages["warehouse.confirmScan"]) {
                            carry("scan")
                            navigate("warehouse", "complete" to order.id)
                        }
                    }
                    else -> Unit
                }
            }
        }

        sectionTitle(messages["warehouse.stock"])
        card {
            if (stock.isEmpty()) {
                Text("-", Modifier.color(C_MUTED).fontSize(14))
            } else {
                stock.forEach { (sku, quantity) ->
                    Text("$sku: $quantity", Modifier.color(C_INK).fontSize(15))
                }
            }
        }

        sectionTitle(messages["warehouse.pallets"])
        card {
            pallets.forEach { pallet ->
                Text(
                    "${pallet.id} — ${pallet.sku} x${pallet.quantity} → ${pallet.location ?: "-"}",
                    Modifier.color(C_INK).fontSize(14),
                )
            }
        }

        sectionTitle(messages["warehouse.locations"])
        locations.forEach { location ->
            val trackWidth = 240
            val filled = if (location.capacity > 0) {
                (trackWidth * location.pallets.size / location.capacity).coerceIn(12, trackWidth)
            } else {
                0
            }
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(8),
            ) {
                Text(
                    "${location.code}: ${location.pallets.size}/${location.capacity}",
                    Modifier.color(C_INK).fontSize(15).bold(),
                )
                Box(Modifier.width(trackWidth).height(10).color(0xFFE3DDF0).corner(5)) {
                    if (filled > 0) {
                        Box(Modifier.width(filled).height(10).color(C_AMBER).corner(5)) {}
                    }
                }
            }
        }

        primaryButton(messages["warehouse.receive"]) { navigate("warehouse/receive") }
    }.live("/events/warehouse?warehouse=$warehouse")
}

fun receivePage(messages: Messages) = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(14),
) {
    hero(messages["warehouse.receive"], messages["warehouse.subtitle"], color = C_AMBER)
    TextField(
        "sku",
        value = "",
        modifier = Modifier.fillMaxWidth(),
        label = messages["warehouse.article.sku"],
    )
    TextField(
        "quantity",
        value = "1",
        modifier = Modifier.fillMaxWidth(),
        label = messages["warehouse.quantity"],
    )
    primaryButton(messages["warehouse.receive"]) {
        carry("sku", "quantity")
        navigate("warehouse/pallet")
    }
    ghostButton(messages["common.back"]) { navigate("warehouse") }
}

fun palletView(messages: Messages, state: PalletUiState): AppComponent {
    val locations = state.locations
    val pallet = state.pallet
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(14)) {
        if (pallet == null) {
            Column(
                Modifier.fillMaxWidth().color(0xFFF6DDDA).corner(20).padding(16),
            ) {
                Text(
                    messages["warehouse.invalid"],
                    Modifier.color(C_INK).fontSize(15).bold(),
                )
            }
        } else {
            card {
                Text(
                    "${messages["warehouse.pallet"]} ${pallet.id}: ${pallet.sku} x${pallet.quantity}",
                    Modifier.color(C_INK).fontSize(17).bold(),
                )
            }
            sectionTitle(messages["warehouse.locations"])
            locations.forEach { location ->
                card {
                    Text(
                        "${location.code}: ${messages["warehouse.free"]} ${location.free}",
                        Modifier.color(C_INK).fontSize(15),
                    )
                }
            }
            TextField(
                "stellplatz",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["warehouse.location"],
            )
            primaryButton(messages["warehouse.putAway"]) {
                carry("stellplatz")
                navigate("warehouse/storage", "pallet" to pallet.id)
            }
        }
        ghostButton(messages["common.back"]) { navigate("warehouse") }
    }
}

fun storageView(messages: Messages, state: StorageUiState): AppComponent {
    val palletId = state.palletId
    val result = state.result
    val locations = state.locations
    return LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(12)) {
        Column(
            Modifier.fillMaxWidth()
                .color(if (result?.isSuccess == true) C_SUCCESS_BG else 0xFFF6DDDA)
                .corner(20)
                .padding(16),
        ) {
            Text(
                when {
                    palletId == null -> messages["warehouse.unknownPallet"]
                    result == null -> messages["warehouse.unknownPallet"]
                    result.isSuccess ->
                        "${messages["warehouse.pallet"]} $palletId -> ${messages["warehouse.location"]} ${result.getOrThrow().code}"
                    else -> result.exceptionOrNull()?.message ?: messages["warehouse.locationFull"]
                },
                Modifier.color(C_INK).fontSize(16).bold(),
            )
        }
        locations.forEach { location ->
            Text(
                "${location.code}: ${location.pallets.size}/${location.capacity}",
                Modifier.color(C_INK).fontSize(15).bold().padding(top = 4),
            )
        }
        ghostButton(messages["common.back"]) { navigate("warehouse") }
    }
}

/** Content of the island demo in the gallery: loaded separately from the page. */
fun islandDemoView(messages: Messages) = Column(
    Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(6),
) {
    Text(messages["gallery.islandTitle"], Modifier.color(C_INK).fontSize(16).bold())
    Text(messages["gallery.islandBody"], Modifier.color(C_MUTED).fontSize(13))
    Progress(0.4f, Modifier.fillMaxWidth())
}

/** One selectable row of the bulk-editor demo: article name plus its editable value. */
private fun UiScope.bulkRow(key: String, title: String, fallback: String) {
    SelectableRow(key, "bulk-selected", Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().spacing(8)) {
            Text(title, Modifier.color(C_INK).fontSize(14).weight(1f))
            Text(bind = key, text = fallback, modifier = Modifier.color(C_PRIMARY).fontSize(14).bold())
        }
    }
}

/** The component gallery: every widget the protocol offers, in one page. */
fun galleryPage(messages: Messages) = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(14),
) {
    hero(messages["gallery.title"], messages["gallery.subtitle"], color = C_TEAL)
    Text(messages["gallery.refresh"], Modifier.color(C_MUTED).fontSize(13))

    sectionTitle(messages["gallery.inputs"])
    card {
        TextField(
            key = "gallery-name",
            label = messages["gallery.name"],
            validation = Validation(required = true, minLength = 2, message = messages["gallery.nameHint"]),
            modifier = Modifier.fillMaxWidth(),
        )
        Badge("✨ SDUI", Modifier)
        Text(messages["gallery.liveHint"], Modifier.color(C_MUTED).fontSize(12))
        Text(bind = "gallery-name", modifier = Modifier.color(C_PRIMARY).fontSize(15).bold())
        TextField(
            key = "gallery-scan",
            label = messages["gallery.scan"],
            modifier = Modifier.fillMaxWidth(),
            scan = Capability.BARCODE_SCANNER,
        )
        Text(bind = "gallery-scan", modifier = Modifier.color(C_PRIMARY).fontSize(15).bold())
    }

    sectionTitle(messages["gallery.toggles"])
    card {
        Checkbox("gallery-agree", messages["gallery.agree"])
        Switch("gallery-newsletter", messages["gallery.newsletter"], on = true)
        Text(messages["gallery.conditionalHint"], Modifier.color(C_MUTED).fontSize(12))
        Conditional(key = "gallery-agree", equals = "true") {
            Text("✅ " + messages["gallery.conditional"], Modifier.color(C_SUCCESS).fontSize(14).bold())
        }
    }

    sectionTitle(messages["gallery.choice"])
    card {
        Dropdown(
            key = "gallery-city",
            options = listOf("Berlin", "München", "Hamburg", "Köln"),
            label = messages["gallery.city"],
            modifier = Modifier.fillMaxWidth(),
        )
        ChipGroup(
            key = "gallery-version",
            options = listOf("A", "B", "C"),
            selected = "A",
            label = messages["gallery.version"],
            modifier = Modifier.fillMaxWidth(),
        )
        Slider(key = "gallery-quantity", min = 0f, max = 10f, value = 3f, label = messages["warehouse.quantity"])
        DatePicker(key = "gallery-deadline", label = messages["gallery.deadline"], modifier = Modifier.fillMaxWidth())
    }
    card {
        RadioGroup(
            key = "gallery-radio",
            options = listOf(messages["gallery.radioA"], messages["gallery.radioB"], messages["gallery.radioC"]),
            selected = messages["gallery.radioA"],
            label = messages["gallery.radioLabel"],
            modifier = Modifier.fillMaxWidth(),
        )
        Text(bind = "gallery-radio", modifier = Modifier.color(C_PRIMARY).fontSize(15).bold())
    }

    sectionTitle(messages["gallery.bulk"])
    Text(messages["gallery.bulkHint"], Modifier.color(C_MUTED).fontSize(13))
    card {
        primaryButton(messages["gallery.bulkOpen"]) {
            dialog(
                title = messages["gallery.bulkTitle"],
                content = {
                    Text(messages["gallery.bulkIntro"], Modifier.color(C_MUTED).fontSize(12))
                    SelectableList(Modifier.fillMaxWidth()) {
                        bulkRow("bulk-color-1", messages["gallery.bulkRow1"], messages["gallery.bulkOak"])
                        bulkRow("bulk-color-2", messages["gallery.bulkRow2"], messages["gallery.bulkOak"])
                        bulkRow("bulk-color-3", messages["gallery.bulkRow3"], messages["gallery.bulkOak"])
                    }
                    Dropdown(
                        key = "bulk-value",
                        options = listOf(
                            messages["gallery.bulkOak"],
                            messages["gallery.bulkWalnut"],
                            messages["gallery.bulkWhite"],
                        ),
                        label = messages["gallery.bulkValue"],
                        modifier = Modifier.fillMaxWidth(),
                        applyToSelection = "bulk-selected",
                    )
                    Text(messages["gallery.bulkSelected"], Modifier.color(C_MUTED).fontSize(11))
                    Text(bind = "bulk-selected", modifier = Modifier.color(C_INK).fontSize(12))
                },
            ) { toast(messages["gallery.bulkSaved"]) }
        }
        // The values persist in page data, so the effect is visible after closing too.
        Row(Modifier.fillMaxWidth().spacing(10)) {
            Text(bind = "bulk-color-1", text = messages["gallery.bulkOak"], modifier = Modifier.color(C_PRIMARY).fontSize(13))
            Text(bind = "bulk-color-2", text = messages["gallery.bulkOak"], modifier = Modifier.color(C_PRIMARY).fontSize(13))
            Text(bind = "bulk-color-3", text = messages["gallery.bulkOak"], modifier = Modifier.color(C_PRIMARY).fontSize(13))
        }
    }

    sectionTitle(messages["gallery.media"])
    card {
        Text(messages["gallery.swiperHint"], Modifier.color(C_MUTED).fontSize(13))
        ImageSwiper(
            images = listOf(
                "https://picsum.photos/seed/gallery-1/900/600",
                "https://picsum.photos/seed/gallery-2/900/600",
                "https://picsum.photos/seed/gallery-3/900/600",
            ),
            key = "gallery-photo",
            label = messages["gallery.media"],
            modifier = Modifier.fillMaxWidth(),
        )
    }
    card {
        Text(messages["gallery.zoomHint"], Modifier.color(C_MUTED).fontSize(13))
        ImageZoom(
            "https://picsum.photos/seed/gallery-zoom/1200/800",
            Modifier.fillMaxWidth().height(260),
        )
    }

    sectionTitle(messages["gallery.signature"])
    card {
        Text(messages["gallery.signatureHint"], Modifier.color(C_MUTED).fontSize(13))
        Signature("gallery-signature", modifier = Modifier.fillMaxWidth())
    }

    sectionTitle(messages["gallery.scrollRow"])
    card {
        Text(messages["gallery.scrollRowHint"], Modifier.color(C_MUTED).fontSize(13))
        LazyRow(Modifier.fillMaxWidth().spacing(8)) {
            items(1..12) { index ->
                Box(
                    Modifier.width(52).height(52)
                        .color(if (index % 2 == 0) C_PRIMARY else C_TEAL)
                        .corner(14)
                        .center(),
                ) {
                    Text("$index", Modifier.color(C_WHITE).fontSize(15).bold())
                }
            }
        }
    }

    sectionTitle(messages["gallery.data"])
    card {
        Progress(0.65f, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12))
        val weekly = listOf("Mon" to 4f, "Tue" to 7f, "Wed" to 3f, "Thu" to 9f, "Fri" to 6f)
        Text(messages["gallery.chart"] + " · " + messages["gallery.chartBar"], Modifier.color(C_INK).fontSize(15).bold())
        Chart(weekly, ChartType.BAR, Modifier.fillMaxWidth())
        Text(messages["gallery.chart"] + " · " + messages["gallery.chartLine"], Modifier.color(C_INK).fontSize(15).bold())
        Chart(weekly, ChartType.LINE, Modifier.fillMaxWidth())
        Text(messages["gallery.chart"] + " · " + messages["gallery.chartArea"], Modifier.color(C_INK).fontSize(15).bold())
        Chart(weekly, ChartType.AREA, Modifier.fillMaxWidth())
        Text(messages["gallery.chart"] + " · " + messages["gallery.chartPie"], Modifier.color(C_INK).fontSize(15).bold())
        Chart(weekly, ChartType.PIE, Modifier.fillMaxWidth())
    }
    card {
        Text(messages["gallery.qr"], Modifier.color(C_INK).fontSize(15).bold())
        QrCode("https://sdui.example/gallery", Modifier.width(200).height(200))
    }
    card {
        Text(messages["gallery.map"], Modifier.color(C_INK).fontSize(15).bold())
        MapTrail(
            listOf(52.5200 to 13.4050, 52.5100 to 13.4200, 52.4950 to 13.4300),
            Modifier.fillMaxWidth(),
        )
    }

    sectionTitle(messages["gallery.islands"])
    Text(messages["gallery.islandHint"], Modifier.color(C_MUTED).fontSize(13))
    Island(
        "island/demo",
        label = messages["gallery.islandLoading"],
        retryLabel = messages["gallery.islandRetry"],
        modifier = Modifier.fillMaxWidth(),
    )

    sectionTitle(messages["gallery.drag"])
    Text(messages["gallery.dragHint"], Modifier.color(C_MUTED).fontSize(13))
    DraggableBoard(Modifier.fillMaxWidth().height(220).color(C_GHOST).corner(18)) {
        listOf(
            Triple("Sofa", C_PRIMARY, 120),
            Triple("Chair", C_TEAL, 110),
            Triple("Lamp", C_AMBER, 100),
        ).forEach { (name, color, width) ->
            Box(Modifier.width(width).height(52).color(color).corner(14).center()) {
                Text(name, Modifier.color(C_WHITE).fontSize(14).bold())
            }
        }
    }

    sectionTitle(messages["gallery.table"])
    Text(messages["gallery.tableHint"], Modifier.color(C_MUTED).fontSize(13))
    Table(
        columns = listOf(
            TableColumn("article", messages["gallery.tableArticle"]),
            TableColumn("room", messages["gallery.tableRoom"]),
            TableColumn("price", messages["gallery.tablePrice"]),
            TableColumn("stock", messages["gallery.tableStock"]),
            TableColumn("active", messages["gallery.tableActive"], kind = "switch"),
            TableColumn("online", messages["gallery.tableOnline"], kind = "check"),
        ),
        rows = listOf(
            TableRow("A-1", mapOf("article" to "Aura dining table", "room" to "Dining", "price" to "849,00 €", "stock" to "4", "active" to "true", "online" to "true")),
            TableRow("A-2", mapOf("article" to "Lennart 3-seater sofa", "room" to "Living", "price" to "1.299,00 €", "stock" to "6", "active" to "true", "online" to "false")),
            TableRow("A-3", mapOf("article" to "Nord wardrobe", "room" to "Sleeping", "price" to "1.499,00 €", "stock" to "3", "active" to "false", "online" to "true")),
            TableRow("A-4", mapOf("article" to "Form dining chair", "room" to "Dining", "price" to "129,00 €", "stock" to "48", "active" to "true", "online" to "true")),
            TableRow("A-5", mapOf("article" to "Halo floor lamp", "room" to "Living", "price" to "199,00 €", "stock" to "2", "active" to "false", "online" to "false")),
        ),
        selectionKey = "gallery-table-selected",
        modifier = Modifier.fillMaxWidth(),
    )
    Text(modifier = Modifier.color(C_MUTED).fontSize(12), bind = "gallery-table-selected")

    sectionTitle(messages["gallery.responsive"])
    Text(messages["gallery.responsiveHint"], Modifier.color(C_MUTED).fontSize(13))
    Grid(
        phoneColumns = 2,
        tabletColumns = 3,
        expandedColumns = 4,
        modifier = Modifier.fillMaxWidth().spacing(10),
    ) {
        val tiles = listOf(
            "📷" to messages["gallery.photo"],
            "🖼" to messages["gallery.media"],
            "✍" to messages["gallery.signature"],
            "🗺" to messages["gallery.map"],
            "📊" to messages["gallery.chart"],
            "🔳" to messages["gallery.qr"],
            "⌨" to messages["gallery.inputs"],
            "🎚" to messages["gallery.toggles"],
        )
        tiles.forEach { (icon, label) ->
            Column(
                Modifier.fillMaxWidth().color(C_CARD).corner(16).padding(14).spacing(6),
            ) {
                Text(icon, Modifier.color(C_INK).fontSize(24))
                Text(label, Modifier.color(C_INK).fontSize(14).bold())
            }
        }
    }

    sectionTitle(messages["gallery.photo"])
    card {
        ImageCapture("gallery-photo", messages["gallery.photo"], Modifier.fillMaxWidth())
    }

    sectionTitle(messages["gallery.dialogs"])
    card {
        primaryButton(messages["gallery.showDialog"]) {
            dialog(
                title = messages["gallery.dialogTitle"],
                message = messages["gallery.dialogText"],
            ) { toast(messages["gallery.dialogText"]) }
        }
        ghostButton(messages["gallery.showToast"]) { toast(messages["gallery.sheetText"]) }
        ghostButton(messages["gallery.showSheet"]) {
            bottomSheet(
                title = messages["gallery.sheetTitle"],
                message = messages["gallery.sheetText"],
                confirmText = "OK",
            ) { toast(messages["gallery.sheetText"]) }
        }
    }
}.pageMeta(
    title = messages["gallery.title"],
    refreshSeconds = 60,
    cacheSeconds = 300,
)

/** The notifications inbox: server events land here live (SSE) and stay until cleared. */
fun notificationsView(messages: Messages, state: NotificationsUiState): AppComponent {
    val notifications = state.notifications
    return LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(12),
) {
    hero(messages["notifications.title"], messages["notifications.subtitle"], color = C_ROSE)
    if (notifications.isEmpty()) {
        card {
            Text("🔔", Modifier.fontSize(28))
            Text(messages["notifications.empty"], Modifier.color(C_INK).fontSize(15))
        }
    }
    notifications.forEach { notification ->
        card {
            Row(Modifier.fillMaxWidth()) {
                Text("🔔", Modifier.fontSize(18))
                Column(Modifier.padding(start = 10).weight(1f).spacing(2)) {
                    Text(notification.title, Modifier.color(C_INK).fontSize(16).bold())
                    Text(notification.body, Modifier.color(C_MUTED).fontSize(13))
                }
                Text(notification.createdAt, Modifier.color(C_MUTED).fontSize(11))
            }
        }
    }
    if (notifications.isNotEmpty()) {
        ghostButton(messages["notifications.clear"]) { navigate("notifications/clear") }
    }
}.live("/events/notifications").pageMeta(title = messages["notifications.title"])
}


// --- Compatibility adapters (pre-MVVM page signatures) ---
// These keep the old suspend page functions working for tests and previews:
// they build the typed [PageInput], run the ViewModel and render the View -
// exactly what Routing does per request. New code uses ViewModel + View directly.

/** Homescreen View over its UiState (the rendering itself stays in [indexPage]). */
fun indexView(messages: Messages, state: IndexUiState): AppComponent =
    indexPage(messages, state.apps, state.username, state.info)

suspend fun posPage(messages: Messages, api: BackendApi, room: String? = null): AppComponent =
    posView(messages, PosViewModel(api).uiState(PageInput.of("room" to room), PageContext(messages)))

suspend fun productDetailPage(messages: Messages, api: BackendApi, productId: String?): AppComponent =
    productDetailView(messages, ProductDetailViewModel(api).uiState(PageInput.of("id" to productId), PageContext(messages)))

suspend fun cartPage(
    messages: Messages,
    api: BackendApi,
    add: String?,
    remove: String?,
    qty: Int = 1,
    variant: String? = null,
    discountCode: String? = null,
): AppComponent = cartView(
    messages,
    CartViewModel(api).uiState(
        PageInput.of("add" to add, "remove" to remove, "qty" to qty, "finish" to variant, "discount-code" to discountCode),
        PageContext(messages),
    ),
)

suspend fun checkoutPage(
    messages: Messages,
    api: BackendApi,
    payment: String = "on-delivery",
    customerId: String? = null,
): AppComponent = checkoutView(
    messages,
    CheckoutViewModel(api).uiState(PageInput.of("payment" to payment, "customer" to customerId), PageContext(messages)),
)

suspend fun orderPage(messages: Messages, api: BackendApi, payment: String, customerId: String? = null, given: String? = null): AppComponent =
    orderView(
        messages,
        OrderViewModel(api).uiState(
            PageInput.of("payment" to payment, "customer" to customerId, "given" to given),
            PageContext(messages),
        ),
    )

suspend fun deliveryPage(messages: Messages, api: BackendApi): AppComponent =
    deliveryView(messages, DeliveryViewModel(api).uiState(PageInput.Empty, PageContext(messages)))

suspend fun inhousePage(messages: Messages, api: BackendApi): AppComponent =
    inhouseView(messages, InhouseViewModel(api).uiState(PageInput.Empty, PageContext(messages)))

suspend fun warehousePage(
    messages: Messages,
    api: BackendApi,
    warehouse: String,
    username: String,
    notice: String? = null,
): AppComponent {
    val state = WarehouseViewModel(api).uiState(
        PageInput.of("warehouse" to warehouse),
        PageContext(messages, username = username),
    )
    return warehouseView(messages, state.copy(notice = notice ?: state.notice))
}

suspend fun palletPage(
    messages: Messages,
    api: BackendApi,
    sku: String?,
    quantity: Int?,
): AppComponent = palletView(
    messages,
    PalletViewModel(api).uiState(PageInput.of("sku" to sku, "quantity" to quantity), PageContext(messages)),
)

suspend fun storagePage(
    messages: Messages,
    api: BackendApi,
    palletId: String?,
    stellplatz: String?,
): AppComponent = storageView(
    messages,
    StorageViewModel(api).uiState(PageInput.of("pallet" to palletId, "stellplatz" to stellplatz), PageContext(messages)),
)

fun notificationsPage(messages: Messages, notifications: List<sdui_frontend.domain.Notification>): AppComponent =
    notificationsView(messages, NotificationsUiState(notifications))
