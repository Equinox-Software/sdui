package sdui_frontend.backend

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import sdui_frontend.cache.AppScope
import sdui_frontend.domain.BoxType
import sdui_frontend.domain.CartLine
import sdui_frontend.domain.Employee
import sdui_frontend.domain.Product
import sdui_frontend.domain.ShippingProvider
import sdui_frontend.domain.Supplier
import kotlin.test.Test
import kotlin.test.assertEquals

/** An API that counts how often each read reached it; everything else is the mock backend. */
private class CountingBackendApi(private val inner: BackendApi = MockBackendApi()) : BackendApi by inner {
    val calls = mutableMapOf<String, Int>()

    private fun count(name: String) {
        calls.merge(name, 1, Int::plus)
    }

    override suspend fun products(): List<Product> = inner.products().also { count("products") }
    override suspend fun suppliers(): List<Supplier> = inner.suppliers().also { count("suppliers") }
    override suspend fun employees(): List<Employee> = inner.employees().also { count("employees") }
    override suspend fun boxTypes(): List<BoxType> = inner.boxTypes().also { count("boxTypes") }
    override suspend fun shippingProviders(): List<ShippingProvider> =
        inner.shippingProviders().also { count("shippingProviders") }

    override suspend fun cart(): List<CartLine> = inner.cart().also { count("cart") }
}

class CachedBackendApiTest {

    @Test
    fun `reference reads reach the backend once per app scope`() = runBlocking {
        val inner = CountingBackendApi()
        val api = CachedBackendApi(inner)

        withContext(AppScope("posapp")) {
            repeat(3) {
                api.products()
                api.suppliers()
                api.employees()
                api.boxTypes()
                api.shippingProviders()
            }
        }

        assertEquals(
            mapOf(
                "products" to 1,
                "suppliers" to 1,
                "employees" to 1,
                "boxTypes" to 1,
                "shippingProviders" to 1,
            ),
            inner.calls,
        )
    }

    @Test
    fun `without an app scope nothing is cached`() = runBlocking {
        val inner = CountingBackendApi()
        val api = CachedBackendApi(inner)

        api.products()
        api.products()

        assertEquals(2, inner.calls["products"])
    }

    @Test
    fun `apps do not share cache entries`() = runBlocking {
        val inner = CountingBackendApi()
        val api = CachedBackendApi(inner)

        withContext(AppScope("posapp")) { api.products() }
        withContext(AppScope("warehouseapp")) { api.products() }

        assertEquals(2, inner.calls["products"])
    }

    @Test
    fun `mutable reads always reach the backend`() = runBlocking {
        val inner = CountingBackendApi()
        val api = CachedBackendApi(inner)

        withContext(AppScope("posapp")) {
            api.cart()
            api.cart()
        }

        assertEquals(2, inner.calls["cart"])
    }

    @Test
    fun `cached values equal the backend's`() = runBlocking {
        val inner = CountingBackendApi()
        val api = CachedBackendApi(inner)

        withContext(AppScope("posapp")) {
            assertEquals(inner.products(), api.products())
            assertEquals(inner.products(), api.products())
            assertEquals(inner.cart(), api.cart())
        }
    }
}
