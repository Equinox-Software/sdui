package sdui_frontend.backend

import sdui_frontend.cache.BackendReadCache
import sdui_frontend.domain.BoxType
import sdui_frontend.domain.Employee
import sdui_frontend.domain.Product
import sdui_frontend.domain.ShippingProvider
import sdui_frontend.domain.Supplier

/**
 * Backend decorator that caches reference data per app (see [BackendReadCache]).
 *
 * Only reads that can never change at runtime are cached - the product
 * catalog, suppliers, employees, box types and shipping providers. Cart,
 * stock, orders and everything else a user can change always goes to the
 * backend, so pages never show stale state.
 */
class CachedBackendApi(
    private val inner: BackendApi,
    private val cache: BackendReadCache = BackendReadCache(),
) : BackendApi by inner {

    override suspend fun products(): List<Product> = cache.cached("products") { inner.products() }

    override suspend fun suppliers(): List<Supplier> = cache.cached("suppliers") { inner.suppliers() }

    override suspend fun employees(): List<Employee> = cache.cached("employees") { inner.employees() }

    override suspend fun boxTypes(): List<BoxType> = cache.cached("boxTypes") { inner.boxTypes() }

    override suspend fun shippingProviders(): List<ShippingProvider> =
        cache.cached("shippingProviders") { inner.shippingProviders() }
}
