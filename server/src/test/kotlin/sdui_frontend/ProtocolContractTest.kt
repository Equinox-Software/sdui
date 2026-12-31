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
import sdui_frontend.mvvm.PageInput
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
import sdui_frontend.plugins.pageJson
import sdui_frontend.schema.SduiSchemaDocument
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
        "swt", "swt/plant",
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
        pages["swt"] = sdui_frontend.swtbridge.SwtDemoPage().render(messages, PageInput.Empty)
        pages["swt/plant"] = kotlinx.serialization.json.Json.decodeFromString(
            AppComponent.serializer(),
            sdui_frontend.swtbridge.SwtPageStore.loadValidated("plant") ?: error("missing bundled swt/plant page"),
        )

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
                // The JSON Schema is the structural contract: component types,
                // required fields, data encodings, style ranges and action
                // shapes are validated against schema/sdui-page.schema.json.
                val json = pageJson.encodeToString(AppComponent.serializer(), page)
                SduiSchemaDocument.PAGE.validate(json).forEach { problems += "schema: $it" }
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
        // Shape rules (capability id/resultKey, dialog title, sheet title/message,
        // non-empty action) live in schema/sdui-page.schema.json; here we check
        // what a schema cannot express: route registries and message placeholders.
        action.navigate?.let { dest ->
            if (dest.substringBefore("?") !in contentRoutes) problems += "navigate to unregistered route '$dest'"
        }
        action.download?.let { dest ->
            if (dest !in downloadRoutes) problems += "download of unregistered route '$dest'"
        }
        action.dialog?.let { dialog ->
            dialog.message?.let { if (it.matches(missingKey)) problems += "dialog message is an unresolved key: '$it'" }
        }
        action.toast?.let { if (it.isBlank()) problems += "blank toast" }
    }

    private fun checkNode(page: String, node: AppComponent, inputKeys: List<String>, problems: MutableList<String>) {
        val where = "${node.type}#${node.id}"
        // human-readable strings must be resolved messages, not keys or leftovers
        val humanTexts = mutableListOf<String>()
        when (node.type) {
            // Layout, data encoding, required fields and style ranges are enforced
            // by schema/sdui-page.schema.json. The checks kept here are the ones
            // JSON Schema cannot express: cross-field number relations, calendar
            // dates, unique ids and options membership.
            ComponentType.SLIDER -> {
                // "min:max:value[:step]" - the optional step snaps the client slider.
                val parts = node.text().orEmpty().split(":").map { it.toFloatOrNull() }
                if (parts.size in 3..4 && parts.take(3).all { it != null }) {
                    val min = parts[0]!!
                    val max = parts[1]!!
                    val value = parts[2]!!
                    if (min >= max) problems += "$where SLIDER min >= max ($min >= $max)"
                    if (value < min || value > max) problems += "$where SLIDER value $value outside [$min,$max]"
                    parts.getOrNull(3)?.let { step ->
                        if (step <= 0f) problems += "$where SLIDER step must be > 0 ($step)"
                    }
                }
            }
            ComponentType.DROPDOWN -> {
                val selected = node.text().orEmpty()
                if (selected.isNotEmpty() && selected !in node.options.orEmpty()) {
                    problems += "$where DROPDOWN selected '$selected' not in options"
                }
            }
            ComponentType.DATE -> {
                val value = node.text().orEmpty()
                if (value.isNotEmpty() && runCatching { java.time.LocalDate.parse(value) }.isFailure) {
                    problems += "$where DATE value '$value' is not an ISO date"
                }
            }
            ComponentType.QR_CODE -> {
                val rows = node.text().orEmpty().split("/")
                val width = rows.firstOrNull()?.length ?: 0
                if (rows.size != width) {
                    problems += "$where QR_CODE matrix is not square (${rows.size}x$width)"
                }
            }
            ComponentType.MAP_TRAIL -> {
                node.text().orEmpty().split(";").filter { it.isNotBlank() }.forEach { point ->
                    val parts = point.split(",").map { it.toDoubleOrNull() }
                    if (parts.size != 2 || parts[0]!! !in -90.0..90.0 || parts[1]!! !in -180.0..180.0) {
                        problems += "$where MAP_TRAIL point '$point' out of range"
                    }
                }
            }
            ComponentType.IMAGE_CAPTURE -> {
                val request = node.action?.request
                if (request?.resultKey != (node.dataKey ?: node.id)) problems += "$where IMAGE_CAPTURE resultKey != component key"
            }
            ComponentType.CHIP_GROUP, ComponentType.RADIO_GROUP -> {
                val selected = node.text().orEmpty()
                if (selected.isNotEmpty() && selected !in node.options.orEmpty()) {
                    problems += "$where ${node.type} selected '$selected' not in options"
                }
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
                if (table != null) {
                    val keys = table.columns.map { it.key }
                    if (keys.distinct().size != keys.size) problems += "$where TABLE duplicate column keys: $keys"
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
    }
}
