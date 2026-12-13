package sdui_frontend.demo

data class Product(
    val id: String,
    val name: String,
    val priceCents: Int,
    val imageUrl: String,
) {
    val price: String get() = "%.2f €".format(priceCents / 100.0)
}

data class CartLine(val product: Product, val quantity: Int) {
    val subtotalCents: Int get() = product.priceCents * quantity
}

/**
 * In-memory demo shop. Single-user state on purpose - it demonstrates the SDUI
 * navigation and data streams, not a production checkout.
 */
class DemoShop {

    private val products = listOf(
        Product("espresso", "Espresso", 249, IMAGES[0]),
        Product("cappuccino", "Cappuccino", 329, IMAGES[1]),
        Product("gnocchi", "Gnocchi", 890, IMAGES[2]),
        Product("lasagna", "Lasagna", 990, IMAGES[3]),
    )

    private val cart = linkedMapOf<String, Int>()

    @Synchronized
    fun catalog(): List<Product> = products

    @Synchronized
    fun add(productId: String, quantity: Int = 1) {
        if (products.none { it.id == productId }) return
        cart[productId] = (cart[productId] ?: 0) + quantity
    }

    @Synchronized
    fun remove(productId: String) {
        cart.remove(productId)
    }

    @Synchronized
    fun lines(): List<CartLine> = cart.mapNotNull { (id, quantity) ->
        products.firstOrNull { it.id == id }?.let { CartLine(it, quantity) }
    }

    @Synchronized
    fun totalCents(): Int = lines().sumOf { it.subtotalCents }

    @Synchronized
    fun total(): String = "%.2f €".format(totalCents() / 100.0)

    @Synchronized
    fun checkout(): List<CartLine> = lines().also { cart.clear() }

    private companion object {
        val IMAGES = listOf(
            "https://picsum.photos/seed/espresso/200/200",
            "https://picsum.photos/seed/cappuccino/200/200",
            "https://picsum.photos/seed/gnocchi/200/200",
            "https://picsum.photos/seed/lasagna/200/200",
        )
    }
}
