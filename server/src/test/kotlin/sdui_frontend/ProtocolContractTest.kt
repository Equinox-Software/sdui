package sdui_frontend

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.pages.agreementsPage
import sdui_frontend.pages.appsFor
import sdui_frontend.pages.capabilitiesPage
import sdui_frontend.pages.cartPage
import sdui_frontend.pages.checkoutPage
import sdui_frontend.pages.contractPage
import sdui_frontend.pages.customerDetailPage
import sdui_frontend.pages.customersPage
import sdui_frontend.pages.deliveryDetailPage
import sdui_frontend.pages.deliveryPage
import sdui_frontend.pages.galleryPage
import sdui_frontend.pages.imagesPage
import sdui_frontend.pages.indexPage
import sdui_frontend.pages.inhousePage
import sdui_frontend.pages.inventoryItemPage
import sdui_frontend.pages.inventoryPage
import sdui_frontend.pages.invoiceDetailPage
import sdui_frontend.pages.notificationsPage
import sdui_frontend.pages.orderPage
import sdui_frontend.pages.palletPage
import sdui_frontend.pages.posPage
import sdui_frontend.pages.productionPage
import sdui_frontend.pages.purchaseOrderDetailPage
import sdui_frontend.pages.purchasingPage
import sdui_frontend.pages.receivePage
import sdui_frontend.pages.revenuePage
import sdui_frontend.pages.serviceDetailPage
import sdui_frontend.pages.servicePage
import sdui_frontend.pages.storagePage
import sdui_frontend.pages.workOrderDetailPage
import sdui_frontend.plugins.ServerInfo
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.assertTrue

/**
 * Platform-agnostic wire-contract checks over every real app page, in both
 * languages. Android, desktop, web and iOS clients all render the same JSON,
 * so every invariant here (resolvable navigation, parseable widget encodings,
 * unique input keys, no unresolved message keys) must hold for every page -
 * otherwise some platform renders a broken screen. The legacy a-e playground
 * pages are excluded: they are intentionally scruffy protocol demos.
 */
class ProtocolContractTest {

    /** Every content route registered in Routing.kt. */
    private val contentRoutes = setOf(
        "index", "b", "images", "capabilities", "gallery", "contract", "contract/list", "notifications",
        "notifications/clear", "pos", "pos/product", "pos/cart", "pos/checkout", "pos/order",
        "delivery", "delivery/detail", "inhouse", "inhouse/time", "info", "warehouse", "warehouse/receive", "warehouse/ship",
        "warehouse/pallet", "warehouse/storage", "revenue", "revenue/invoice", "revenue/export",
        "inventory", "inventory/item", "customers", "customers/detail", "production",
        "production/detail", "purchasing", "purchasing/detail", "service", "service/detail", "island/demo",
    )

    /** Routes fetched as file downloads (POST contract PDF, GET CSV export). */
    private val downloadRoutes = setOf("content/contract/pdf", "content/revenue/export")

    private val inputTypes = setOf(
        ComponentType.EDIT_TEXT, ComponentType.SIGNATURE, ComponentType.CHECKBOX,
        ComponentType.SWITCH, ComponentType.SLIDER, ComponentType.DROPDOWN,
        ComponentType.DATE, ComponentType.IMAGE_CAPTURE, ComponentType.CHIP_GROUP,
        ComponentType.RADIO_GROUP,
    )

    private val missingKey = Regex("""^[a-z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+$""")

    /** Builds every page against a fresh mock backend (deterministic seeds). */
    private fun buildPages(messages: Messages): Map<String, AppComponent> = runBlocking {
        val info = ServerInfo("2026.12.2", 3, "2026-12-13 00:00 UTC", "1h", "2026-12-13 00:00 UTC", true)
        val pages = linkedMapOf<String, AppComponent>()
        pages["index-admin"] = indexPage(messages, appsFor(setOf("admin")), "admin", info)
        pages["index-pos"] = indexPage(messages, appsFor(setOf("pos")), "pos", info)
        pages["index-anon"] = indexPage(messages, appsFor(emptySet()), null, info)
        pages["images"] = imagesPage(messages)
        pages["capabilities"] = capabilitiesPage(messages)
        pages["gallery"] = galleryPage(messages)
        pages["contract"] = contractPage(messages)

        pages["pos"] = posPage(messages, MockBackendApi())
        pages["pos/living"] = posPage(messages, MockBackendApi(), room = "Living")
        pages["product"] = sdui_frontend.pages.productDetailPage(messages, MockBackendApi(), "sofa-lennart")
        pages["product-service"] = sdui_frontend.pages.productDetailPage(messages, MockBackendApi(), "svc-warranty")
        pages["product-missing"] = sdui_frontend.pages.productDetailPage(messages, MockBackendApi(), "nope")
        pages["cart-empty"] = cartPage(messages, MockBackendApi(), null, null)
        pages["cart-full"] = cartPage(messages, MockBackendApi(), "sofa-lennart", null, qty = 2, variant = "Walnut", discountCode = "BERGER10")
        pages["checkout-cash"] = checkoutPage(messages, MockBackendApi().apply { addToCart("chair-form") }, "on-delivery", "C-1")
        pages["checkout-invoice"] = checkoutPage(messages, MockBackendApi().apply { addToCart("chair-form") }, "invoice")
        pages["checkout-prepaid"] = checkoutPage(messages, MockBackendApi().apply { addToCart("chair-form") }, "prepaid")
        pages["checkout-card"] = checkoutPage(messages, MockBackendApi().apply { addToCart("chair-form") }, "card")
        pages["order"] = orderPage(messages, MockBackendApi().apply { addToCart("chair-form") }, "invoice", customerId = "C-1")

        pages["delivery"] = deliveryPage(messages, MockBackendApi())
        pages["delivery-open"] = deliveryDetailPage(messages, MockBackendApi(), "D-1001")
        pages["delivery-on-the-way"] = deliveryDetailPage(messages, MockBackendApi(), "D-1003")
        pages["delivery-delivered"] = deliveryDetailPage(messages, MockBackendApi(), "D-1004")
        pages["delivery-missing"] = deliveryDetailPage(messages, MockBackendApi(), null)
        pages["inhouse"] = inhousePage(messages, MockBackendApi())
        pages["time-clock"] = sdui_frontend.pages.timeClockPage(messages, MockBackendApi())
        pages["time-clock-active"] = sdui_frontend.pages.timeClockPage(messages, MockBackendApi(), "employee" to "E-2", "clock" to "in")
        pages["time-clock-paused"] = MockBackendApi().let { api ->
            api.clockIn("E-3")
            sdui_frontend.pages.timeClockPage(messages, api, "employee" to "E-3", "clock" to "pause")
        }
        pages["time-clock-leave"] = sdui_frontend.pages.timeClockPage(
            messages, MockBackendApi(),
            "employee" to "E-1", "leave" to "1", "leave-type" to "SICK", "leave-from" to "2027-02-01", "leave-days" to "2",
        )
        pages["shipping"] = sdui_frontend.pages.shippingPage(messages, MockBackendApi())
        pages["shipping-created"] = sdui_frontend.pages.shippingPage(
            messages, MockBackendApi(),
            "ship" to "1", "ship-customer" to "C-1", "ship-items" to "chair-form, lamp-halo", "ship-box" to "BXS-M", "ship-provider" to "SRV-POST",
        )
        pages["shipping-error"] = sdui_frontend.pages.shippingPage(messages, MockBackendApi(), "ship" to "1", "ship-customer" to "C-1")
        pages["info"] = sdui_frontend.pages.infoCenterPage(messages, MockBackendApi())
        pages["info-search"] = sdui_frontend.pages.infoCenterPage(messages, MockBackendApi(), query = "zzz-no-match")
        pages["warehouse-wh1"] = sdui_frontend.pages.warehousePage(messages, MockBackendApi(), "WH-1", "demo")
        pages["warehouse-wh2"] = sdui_frontend.pages.warehousePage(messages, MockBackendApi(), "WH-2", "demo")
        pages["warehouse-receive"] = receivePage(messages)
        pages["warehouse-pallet"] = palletPage(messages, MockBackendApi(), "chair-form", 3)
        pages["warehouse-pallet-invalid"] = palletPage(messages, MockBackendApi(), null, null)
        pages["warehouse-storage"] = storagePage(messages, MockBackendApi(), "P-999", "A-01-1")
        pages["notifications"] = notificationsPage(messages, MockBackendApi().notifications(""))

        val revenueApi = MockBackendApi()
        pages["revenue"] = revenuePage(messages, revenueApi)
        pages["revenue-open"] = revenuePage(messages, revenueApi, statusFilter = "OPEN")
        pages["revenue-overdue"] = revenuePage(messages, revenueApi, statusFilter = "OVERDUE")
        pages["invoice"] = invoiceDetailPage(messages, revenueApi, "INV-2402")
        pages["invoice-paid"] = invoiceDetailPage(messages, revenueApi, "INV-2401")
        pages["invoice-missing"] = invoiceDetailPage(messages, revenueApi, null)
        pages["agreements"] = agreementsPage(messages, MockBackendApi())

        val inventoryApi = MockBackendApi()
        pages["inventory"] = inventoryPage(messages, inventoryApi)
        pages["inventory-low"] = inventoryPage(messages, inventoryApi, lowOnly = true)
        pages["inventory-search"] = inventoryPage(messages, inventoryApi, query = "lamp")
        pages["inventory-item"] = inventoryItemPage(messages, inventoryApi, "lamp-halo")
        pages["inventory-missing"] = inventoryItemPage(messages, inventoryApi, null)

        val customersApi = MockBackendApi()
        pages["customers"] = customersPage(messages, customersApi)
        pages["customers-select"] = customersPage(messages, customersApi, select = true, returnTo = "pos/checkout")
        pages["customer"] = customerDetailPage(messages, customersApi, "C-1")
        pages["customer-missing"] = customerDetailPage(messages, customersApi, null)

        val productionApi = MockBackendApi()
        pages["production"] = productionPage(messages, productionApi)
        pages["work-order"] = workOrderDetailPage(messages, productionApi, "WO-501")
        pages["work-order-packed"] = workOrderDetailPage(messages, productionApi, "WO-503")
        pages["work-order-missing"] = workOrderDetailPage(messages, productionApi, null)

        val purchasingApi = MockBackendApi()
        pages["purchasing"] = purchasingPage(messages, purchasingApi)
        pages["purchase-order"] = purchaseOrderDetailPage(messages, purchasingApi, "PO-102")
        pages["purchase-order-done"] = purchaseOrderDetailPage(messages, purchasingApi, "PO-101")
        pages["purchase-order-missing"] = purchaseOrderDetailPage(messages, purchasingApi, null)

        val serviceApi = MockBackendApi()
        pages["service"] = servicePage(messages, serviceApi)
        pages["service-open"] = serviceDetailPage(messages, serviceApi, "ST-501")
        pages["service-done"] = serviceDetailPage(messages, serviceApi, "ST-504")
        pages["service-missing"] = serviceDetailPage(messages, serviceApi, null)

        pages
    }

    private fun AppComponent.all(): List<AppComponent> =
        listOf(this) +
            children.orEmpty().flatMap { it.all() } +
            // Dialog bodies are part of the page too: their widgets share the page data.
            action?.dialog?.content?.all().orEmpty()

    private fun AppComponent.text(): String? = data?.jsonPrimitive?.content

    private fun fail(page: String, problems: List<String>) {
        assertTrue(problems.isEmpty(), "page '$page':\n" + problems.joinToString("\n"))
    }

    @Test
    fun `every page satisfies the wire contract in english and german`() {
        Language.entries.forEach { language ->
            val pages = buildPages(Messages.forLanguage(language))
            val targetedRoutes = mutableSetOf<String>()

            pages.forEach { (name, page) ->
                val problems = mutableListOf<String>()
                val nodes = page.all()
                val inputKeys = nodes.filter { it.type in inputTypes }.map { it.dataKey ?: it.id }

                // unique, connected inputs: duplicate keys would collide in the
                // client page-data map and silently lose user input
                inputKeys.groupingBy { it }.eachCount().filterValues { it > 1 }
                    .forEach { (key, count) -> problems += "input key '$key' used $count times" }
                nodes.filter { it.id.isBlank() }.forEach { problems += "blank component id (${it.type})" }

                nodes.forEach { node ->
                    checkNode(name, node, inputKeys, problems)
                    node.islandRoute?.let { targetedRoutes += it }
                    collectActions(node.action).forEach { action ->
                        checkAction(name, action, problems)
                        action.navigate?.let { targetedRoutes += it.substringBefore("?") }
                        action.download?.let { targetedRoutes += it.removePrefix("content/") }
                        action.dialog?.confirm?.let { targetedRoutes += it.navigate?.substringBefore("?").orEmpty() }
                    }
                }

                // collect dialog/sheet confirm navigations too
                nodes.forEach { node ->
                    listOfNotNull(node.action?.dialog?.confirm?.navigate, node.action?.bottomSheet?.confirm?.navigate)
                        .forEach { targetedRoutes += it.substringBefore("?") }
                }

                page.refreshSeconds?.let { require(it > 0) { "page '$name': refreshSeconds must be > 0" } }
                page.cacheSeconds?.let { require(it > 0) { "page '$name': cacheSeconds must be > 0" } }
                page.live?.let { if (!it.startsWith("/events/")) problems += "live path '$it' does not start with /events/" }

                fail("$name (${language.code})", problems)
            }

            // every registered route is reachable from some page action
            val unreachable = contentRoutes - targetedRoutes
            assertTrue(unreachable.isEmpty(), "[${language.code}] routes never targeted by any action: $unreachable")
        }
    }

    @Test
    fun `english and german trees are structurally identical`() {
        val english = buildPages(Messages.forLanguage(Language.EN))
        val german = buildPages(Messages.forLanguage(Language.DE))

        assertEqualsKeys(english.keys, german.keys)
        english.forEach { (name, page) ->
            val enShape = page.all().map { it.type to (it.dataKey ?: it.id) }
            val deShape = german.getValue(name).all().map { it.type to (it.dataKey ?: it.id) }
            assertTrue(enShape == deShape, "page '$name' differs structurally between languages")
            val enActions = page.all().flatMap { collectActions(it.action) }.map { it.navigate to it.download }
            val deActions = german.getValue(name).all().flatMap { collectActions(it.action) }.map { it.navigate to it.download }
            assertTrue(enActions == deActions, "page '$name' navigation differs between languages")
        }
    }

    private fun assertEqualsKeys(a: Set<String>, b: Set<String>) =
        assertTrue(a == b, "page sets differ: en-only=${a - b} de-only=${b - a}")

    /** The node action plus any nested confirm actions (dialogs, sheets). */
    private fun collectActions(action: CAction?): List<CAction> {
        if (action == null) return emptyList()
        val nested = listOfNotNull(action.dialog?.confirm, action.bottomSheet?.confirm)
        return listOf(action) + nested.flatMap { collectActions(it) }
    }

    private fun checkAction(page: String, action: CAction, problems: MutableList<String>) {
        action.navigate?.let { dest ->
            if (dest.substringBefore("?") !in contentRoutes) problems += "navigate to unregistered route '$dest'"
        }
        action.download?.let { dest ->
            if (dest !in downloadRoutes) problems += "download of unregistered route '$dest'"
        }
        action.request?.let { request ->
            if (request.id != request.capability.name.lowercase()) {
                problems += "capability request id '${request.id}' != '${request.capability.name.lowercase()}'"
            }
            if (request.resultKey.isNullOrBlank()) problems += "capability request '${request.id}' has no resultKey"
        }
        action.dialog?.let { dialog ->
            if (dialog.title.isBlank()) problems += "dialog without title"
            dialog.message?.let { if (it.matches(missingKey)) problems += "dialog message is an unresolved key: '$it'" }
        }
        action.toast?.let { if (it.isBlank()) problems += "blank toast" }
        action.bottomSheet?.let { sheet ->
            if (sheet.title.isNullOrBlank() && sheet.message.isNullOrBlank()) problems += "bottom sheet without title or message"
        }
    }

    private fun checkNode(page: String, node: AppComponent, inputKeys: List<String>, problems: MutableList<String>) {
        val where = "${node.type}#${node.id}"
        // human-readable strings must be resolved messages, not keys or leftovers
        val humanTexts = mutableListOf<String>()
        when (node.type) {
            ComponentType.TEXT -> if (node.dataKey == null) node.text()?.let(humanTexts::add)
            ComponentType.BUTTON, ComponentType.BADGE -> node.text()?.let(humanTexts::add)
            else -> Unit
        }
        node.label?.let(humanTexts::add)
        node.action?.toast?.let(humanTexts::add)
        node.action?.dialog?.title?.let(humanTexts::add)
        node.action?.dialog?.message?.let(humanTexts::add)
        node.action?.bottomSheet?.title?.let(humanTexts::add)
        node.action?.bottomSheet?.message?.let(humanTexts::add)
        humanTexts.forEach { text ->
            if (text.matches(Regex(""".*\{\d+}.*"""))) problems += "$where has unsubstituted format placeholder: '$text'"
            if (text.matches(missingKey)) problems += "$where looks like an unresolved message key: '$text'"
        }

        when (node.type) {
            ComponentType.TEXT -> {
                if (node.dataKey == null && node.text().isNullOrBlank()) problems += "$where TEXT without text"
            }
            ComponentType.BUTTON -> {
                if (node.text().isNullOrBlank()) problems += "$where BUTTON without label"
                val action = node.action
                val effective = collectActions(action)
                val doesSomething = effective.any {
                    it.navigate != null || it.download != null || it.request != null || it.dialog != null ||
                        it.toast != null || it.bottomSheet != null || it.click != null || it.select != null
                }
                // a dialog-only button is fine: the dialog itself is the behavior
                if (!doesSomething) problems += "$where BUTTON action does nothing"
            }
            ComponentType.IMAGE -> {
                val url = node.text().orEmpty()
                if (!url.startsWith("http://") && !url.startsWith("https://")) problems += "$where IMAGE url is not http(s): '$url'"
            }
            ComponentType.SLIDER -> {
                // "min:max:value[:step]" - the optional step snaps the client slider.
                val parts = node.text().orEmpty().split(":").map { it.toFloatOrNull() }
                if (parts.size !in 3..4 || parts.any { it == null }) {
                    problems += "$where SLIDER data '${node.text()}' is not min:max:value[:step]"
                } else {
                    val (min, max, value) = parts.map { it!! }
                    if (min >= max) problems += "$where SLIDER min >= max ($min >= $max)"
                    if (value < min || value > max) problems += "$where SLIDER value $value outside [$min,$max]"
                    parts.getOrNull(3)?.let { step ->
                        if (step <= 0f) problems += "$where SLIDER step must be > 0 ($step)"
                    }
                }
            }
            ComponentType.DROPDOWN -> {
                val options = node.options.orEmpty()
                if (options.isEmpty()) problems += "$where DROPDOWN without options"
                if (options.distinct().size != options.size) problems += "$where DROPDOWN has duplicate options: $options"
                val selected = node.text().orEmpty()
                if (selected.isNotEmpty() && selected !in options) problems += "$where DROPDOWN selected '$selected' not in options"
            }
            ComponentType.DATE -> {
                val value = node.text().orEmpty()
                if (value.isNotEmpty() && runCatching { java.time.LocalDate.parse(value) }.isFailure) {
                    problems += "$where DATE value '$value' is not an ISO date"
                }
            }
            ComponentType.PROGRESS -> {
                val value = node.text()?.toFloatOrNull()
                if (value == null || value !in 0f..1f) problems += "$where PROGRESS value '${node.text()}' outside 0..1"
            }
            ComponentType.CHART -> {
                val data = node.text().orEmpty()
                if (data.isBlank()) problems += "$where CHART without data"
                data.split(";").filter { it.isNotBlank() }.forEach { entry ->
                    val parts = entry.split("=", limit = 2)
                    val value = parts.getOrNull(1)?.toFloatOrNull()
                    if (parts.size != 2 || parts[0].isBlank() || value == null || value < 0f || !value.isFinite()) {
                        problems += "$where CHART entry '$entry' is not label=nonNegativeNumber"
                    }
                }
                // The shape travels in the label; older clients ignore it and draw bars.
                node.label?.let { type ->
                    if (type !in setOf("bar", "line", "area", "pie")) problems += "$where CHART has unknown type label '$type'"
                }
            }
            ComponentType.IMAGE_VIEWER -> {
                val url = node.text().orEmpty()
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    problems += "$where IMAGE_VIEWER url is not http(s): '$url'"
                }
            }
            ComponentType.QR_CODE -> {
                val rows = node.text().orEmpty().split("/")
                val width = rows.firstOrNull()?.length ?: 0
                if (width == 0 || rows.any { it.length != width } || rows.any { row -> row.any { it != '0' && it != '1' } }) {
                    problems += "$where QR_CODE matrix is malformed"
                } else if (rows.size != width) {
                    problems += "$where QR_CODE matrix is not square (${rows.size}x$width)"
                }
            }
            ComponentType.MAP_TRAIL -> {
                val points = node.text().orEmpty().split(";").filter { it.isNotBlank() }
                if (points.isEmpty()) problems += "$where MAP_TRAIL without points"
                points.forEach { point ->
                    val parts = point.split(",").map { it.toDoubleOrNull() }
                    if (parts.size != 2 || parts.any { it == null }) {
                        problems += "$where MAP_TRAIL point '$point' is not lat,lng"
                    } else if (parts[0]!! !in -90.0..90.0 || parts[1]!! !in -180.0..180.0) {
                        problems += "$where MAP_TRAIL point '$point' out of range"
                    }
                }
            }
            ComponentType.CHECKBOX, ComponentType.SWITCH -> {
                if (node.text() !in setOf("true", "false")) problems += "$where ${node.type} data '${node.text()}' is not true/false"
            }
            ComponentType.IMAGE_CAPTURE -> {
                val request = node.action?.request
                if (request?.capability != Capability.CAMERA) problems += "$where IMAGE_CAPTURE does not request CAMERA"
                if (request?.resultKey != (node.dataKey ?: node.id)) problems += "$where IMAGE_CAPTURE resultKey != component key"
            }
            ComponentType.GRID -> {
                val columns = node.text().orEmpty().split(":").map { it.toIntOrNull() }
                if (columns.size != 3 || columns.any { it == null || it !in 1..6 }) {
                    problems += "$where GRID data '${node.text()}' is not 1..6:1..6:1..6"
                }
                if (node.children.orEmpty().isEmpty()) problems += "$where GRID without children"
            }
            ComponentType.IMAGE_SWIPER -> {
                val images = node.children.orEmpty()
                if (images.isEmpty()) problems += "$where IMAGE_SWIPER without images"
                images.filter { it.type != ComponentType.IMAGE }.forEach {
                    problems += "$where IMAGE_SWIPER child ${it.id} is not an IMAGE"
                }
                images.mapNotNull { it.text() }.filter { url ->
                    !url.startsWith("http://") && !url.startsWith("https://")
                }.forEach { problems += "$where IMAGE_SWIPER url '$it' is not http(s)" }
                if (node.dataKey.isNullOrBlank()) problems += "$where IMAGE_SWIPER has no dataKey"
            }
            ComponentType.CHIP_GROUP -> {
                val options = node.options.orEmpty()
                if (options.isEmpty()) problems += "$where CHIP_GROUP without options"
                if (options.distinct().size != options.size) problems += "$where CHIP_GROUP duplicate options: $options"
                val selected = node.text().orEmpty()
                if (selected.isNotEmpty() && selected !in options) {
                    problems += "$where CHIP_GROUP selected '$selected' not in options"
                }
                if (node.dataKey.isNullOrBlank()) problems += "$where CHIP_GROUP has no dataKey"
            }
            ComponentType.RADIO_GROUP -> {
                val options = node.options.orEmpty()
                if (options.isEmpty()) problems += "$where RADIO_GROUP without options"
                if (options.distinct().size != options.size) problems += "$where RADIO_GROUP duplicate options: $options"
                val selected = node.text().orEmpty()
                if (selected.isNotEmpty() && selected !in options) {
                    problems += "$where RADIO_GROUP selected '$selected' not in options"
                }
                if (node.dataKey.isNullOrBlank()) problems += "$where RADIO_GROUP has no dataKey"
            }
            ComponentType.ISLAND -> {
                if (node.islandRoute.isNullOrBlank()) problems += "$where ISLAND without islandRoute"
            }
            ComponentType.TABLE -> {
                val table = node.data?.let {
                    runCatching {
                        kotlinx.serialization.json.Json.decodeFromJsonElement(
                            sdui_frontend.ui.component.TableData.serializer(),
                            it,
                        )
                    }.getOrNull()
                }
                if (table == null) {
                    problems += "$where TABLE data is not a TableData payload"
                } else {
                    val keys = table.columns.map { it.key }
                    if (table.columns.isEmpty()) problems += "$where TABLE without columns"
                    if (keys.distinct().size != keys.size) problems += "$where TABLE duplicate column keys: $keys"
                    if (table.columns.any { it.title.isBlank() }) problems += "$where TABLE column without title"
                    table.columns.filter { it.kind !in setOf("text", "check", "switch") }
                        .forEach { problems += "$where TABLE column '${it.key}' has unknown kind '${it.kind}'" }
                    val rowIds = table.rows.map { it.id }
                    if (rowIds.distinct().size != rowIds.size) problems += "$where TABLE duplicate row ids"
                    table.rows.forEach { row ->
                        val unknown = row.cells.keys - keys.toSet()
                        if (unknown.isNotEmpty()) problems += "$where TABLE row '${row.id}' has unknown columns $unknown"
                    }
                }
            }
            else -> Unit
        }

        node.validation?.let { validation ->
            if (validation.minLength != null && validation.maxLength != null && validation.minLength > validation.maxLength) {
                problems += "$where validation minLength > maxLength"
            }
            if (validation.min != null && validation.max != null && validation.min > validation.max) {
                problems += "$where validation min > max"
            }
            validation.pattern?.let { pattern ->
                if (runCatching { Regex(pattern) }.isFailure) problems += "$where validation pattern '$pattern' does not compile"
            }
        }
        node.visibleWhen?.let { key ->
            if (key !in inputKeys) problems += "$where visibleWhen refers to unknown input key '$key'"
        }
        node.style?.let { style ->
            style.width?.let { if (it != -1 && it <= 0) problems += "$where style width $it invalid" }
            style.height?.let { if (it != -1 && it <= 0) problems += "$where style height $it invalid" }
            style.fontSize?.let { if (it !in 8..48) problems += "$where style fontSize $it out of sane range" }
            style.padding?.let { if (it.size !in setOf(2, 4) || it.any { v -> v < 0 }) problems += "$where style padding $it malformed" }
            style.weight?.let { if (it <= 0f) problems += "$where style weight $it invalid" }
            style.corner?.let { if (it < 0) problems += "$where style corner $it invalid" }
            style.spacing?.let { if (it < 0) problems += "$where style spacing $it invalid" }
        }
    }
}
