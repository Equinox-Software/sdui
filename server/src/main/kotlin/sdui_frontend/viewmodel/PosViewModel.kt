package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.CartLine
import sdui_frontend.domain.Customer
import sdui_frontend.domain.InventoryItem
import sdui_frontend.domain.Order
import sdui_frontend.domain.Product
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

// --- POS catalog ---

/** Immutable state for the POS overview (see PosView in pages). */
data class PosUiState(
    val departments: List<String>,
    val products: List<Product>,
    val services: List<Product>,
    val room: String?,
    /** Search text the product list was filtered by, if any. */
    val query: String?,
    /** Sum of the cart quantities (pieces whole, meters fractional). */
    val cartSize: Double,
    val cartTotalCents: Int,
    val stockById: Map<String, InventoryItem?>,
)

class PosViewModel(private val api: BackendApi) : PageViewModel<PosUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): PosUiState {
        val room = input.stringOrNull("room")
        val query = input.stringOrNull("pos-query")?.trim()?.takeIf { it.isNotEmpty() }
        val all = api.products()
        val departments = all.filter { it.kind == "product" }.map { it.department }.distinct()
        val products = all.filter { product ->
            product.kind == "product" &&
                (room.isNullOrBlank() || room == "All" || product.department == room) &&
                (query == null || product.matches(query))
        }
        val services = all.filter { it.kind == "service" && (query == null || it.matches(query)) }
        val cart = api.cart()
        val stockBySku = buildMap<String, InventoryItem> {
            for (item in api.inventoryItems()) {
                // Match inventoryItem(sku): the first entry for a SKU wins.
                if (item.sku !in this) put(item.sku, item)
            }
        }
        val stockById = products.associate { it.id to stockBySku[it.id] }
        return PosUiState(
            departments = departments,
            products = products,
            services = services,
            room = room,
            query = query,
            cartSize = cart.sumOf { it.quantity },
            cartTotalCents = cart.sumOf { it.subtotalCents },
            stockById = stockById,
        )
    }
}

/** True when the search text appears in the article's name, number, detail or room. */
private fun Product.matches(query: String): Boolean {
    val q = query.lowercase()
    return listOf(name, articleNo, detail, department).any { it.lowercase().contains(q) }
}

// --- Article detail ---

/** Immutable state for the article detail page (photo swiper + versions). */
data class ProductDetailUiState(
    val product: Product?,
    val stockItem: InventoryItem?,
    val images: List<String>,
    val versions: List<String>,
)

/** Deterministic demo photos for an article (the client caches these URLs). */
private fun articleImages(product: Product): List<String> = (1..3).map { index ->
    "https://picsum.photos/seed/${product.id}-$index/900/600"
}

/** Article versions of the same furniture piece; the first one is the current revision. */
private fun articleVersions(product: Product): List<String> {
    val base = product.articleNo.substringBefore('/').ifBlank { product.id.uppercase() }
    fun previous(revision: Char): Char = if (revision in 'B'..'Z') revision - 1 else 'A'
    val current = product.version.firstOrNull()?.uppercaseChar() ?: 'A'
    return listOf(
        product.articleLabel.ifBlank { "$base · Rev. $current" },
        "$base/10 · Rev. ${previous(current)}",
        "$base/20 · Rev. ${previous(previous(current))}",
    )
}

class ProductDetailViewModel(private val api: BackendApi) : PageViewModel<ProductDetailUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): ProductDetailUiState {
        val productId = input.stringOrNull("id")
        val product = productId?.let { api.product(it) }
        return ProductDetailUiState(
            product = product,
            stockItem = productId?.let { api.inventoryItem(it) },
            images = product?.let { articleImages(it) }.orEmpty(),
            versions = product?.let { articleVersions(it) }.orEmpty(),
        )
    }
}

// --- Cart ---

/** Immutable state for the cart page, incl. the already-applied intents. */
data class CartUiState(
    val lines: List<CartLine>,
    val appliedPercent: Int,
    val subtotalCents: Int,
    val discountCents: Int,
    val totalCents: Int,
)

class CartViewModel(private val api: BackendApi) : PageViewModel<CartUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): CartUiState {
        // The article page carries a finish key; older clients leave it empty
        // when untouched, so fall back to the displayed default ("Oak oiled").
        // Plain list adds carry no finish key at all and stay variant-free.
        val finish = input.stringOrBlank("finish") ?: if (input.has("finish")) "Oak oiled" else null
        // Quantity is decimal: meters can be cut to length, pieces are rounded
        // to whole units by the backend.
        input.stringOrNull("add")?.let { api.addToCart(it, input.double("qty", 1.0), finish) }
        input.stringOrNull("remove")?.let { api.removeFromCart(it) }
        val appliedPercent = input.stringOrNull("discount-code")
            ?.let { api.applyDiscount(it) }
            ?: api.cartDiscountPercent()
        val lines = api.cart()
        val subtotal = lines.sumOf { it.subtotalCents }
        val discount = subtotal * appliedPercent / 100
        return CartUiState(
            lines = lines,
            appliedPercent = appliedPercent,
            subtotalCents = subtotal,
            discountCents = discount,
            totalCents = subtotal - discount,
        )
    }
}

// --- Checkout ---

/** Immutable state for the checkout page. */
data class CheckoutUiState(
    val payment: String,
    val customerId: String?,
    val customer: Customer?,
    val subtotalCents: Int,
    val discountPercent: Int,
    val discountCents: Int,
    val totalCents: Int,
)

class CheckoutViewModel(private val api: BackendApi) : PageViewModel<CheckoutUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): CheckoutUiState {
        val payment = input.string("payment", "on-delivery")
        val customerId = input.stringOrBlank("customer")
        val lines = api.cart()
        val subtotal = lines.sumOf { it.subtotalCents }
        val discountPercent = api.cartDiscountPercent()
        val discount = subtotal * discountPercent / 100
        return CheckoutUiState(
            payment = payment,
            customerId = customerId,
            customer = customerId?.let { api.customer(it) },
            subtotalCents = subtotal,
            discountPercent = discountPercent,
            discountCents = discount,
            totalCents = subtotal - discount,
        )
    }
}

// --- Order confirmation ---

/** Immutable state for the order-confirmation page (the checkout intent already ran). */
data class OrderUiState(
    val order: Order,
    val payment: String,
    val customer: Customer?,
    val givenCents: Int?,
    val changeCents: Int?,
)

class OrderViewModel(private val api: BackendApi) : PageViewModel<OrderUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): OrderUiState {
        val payment = input.string("payment", "on-delivery")
        val customerId = input.stringOrBlank("customer")
        val order = api.checkout(payment, customerId)
        val givenCents = input.stringOrNull("given")
            ?.replace(",", ".")
            ?.toDoubleOrNull()
            ?.let { (it * 100).toInt() }
        return OrderUiState(
            order = order,
            payment = payment,
            customer = customerId?.let { api.customer(it) },
            givenCents = givenCents,
            changeCents = givenCents?.let { it - order.totalCents },
        )
    }
}
