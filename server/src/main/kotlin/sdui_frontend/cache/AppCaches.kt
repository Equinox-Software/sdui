package sdui_frontend.cache

/**
 * Cache policy of one app (posapp, deliveryapp, ...) in the test backend.
 *
 * - [backendSeconds]: how long the server may reuse backend reference reads
 *   (product catalog, suppliers, employees, box types, shipping providers)
 *   for this app. 0 disables caching.
 * - [clientSeconds]: page-cache lifetime the client receives for this app's
 *   pages (used for the offline copy and instant navigation). Pages that
 *   declare their own cacheSeconds keep it.
 */
data class AppCachePolicy(
    val backendSeconds: Int = 0,
    val clientSeconds: Int = 0,
)

/**
 * Per-app cache configuration, overridable from the environment:
 *
 * ```
 * SDUI_CACHE_POSAPP_BACKEND_SECONDS=2
 * SDUI_CACHE_POSAPP_CLIENT_SECONDS=60
 * SDUI_CACHE_DEFAULT_CLIENT_SECONDS=0
 * ```
 *
 * The app of a request is its module ("pos" -> "posapp"), see [appForModule].
 */
object AppCaches {

    private val defaults: Map<String, AppCachePolicy> = mapOf(
        // Fast-moving sales flow: short-lived reads, a minute of page cache.
        "posapp" to AppCachePolicy(backendSeconds = 2, clientSeconds = 60),
        "deliveryapp" to AppCachePolicy(backendSeconds = 3, clientSeconds = 120),
        "inhouseapp" to AppCachePolicy(backendSeconds = 3, clientSeconds = 60),
        "warehouseapp" to AppCachePolicy(backendSeconds = 2, clientSeconds = 60),
        "revenueapp" to AppCachePolicy(backendSeconds = 5, clientSeconds = 120),
        "customersapp" to AppCachePolicy(backendSeconds = 5, clientSeconds = 120),
        "inventoryapp" to AppCachePolicy(backendSeconds = 5, clientSeconds = 120),
        "productionapp" to AppCachePolicy(backendSeconds = 5, clientSeconds = 120),
        "purchasingapp" to AppCachePolicy(backendSeconds = 5, clientSeconds = 120),
        "serviceapp" to AppCachePolicy(backendSeconds = 5, clientSeconds = 120),
        "contractapp" to AppCachePolicy(clientSeconds = 300),
        "infoapp" to AppCachePolicy(backendSeconds = 3, clientSeconds = 60),
        "notificationsapp" to AppCachePolicy(),
        "imagesapp" to AppCachePolicy(),
        "capabilitiesapp" to AppCachePolicy(),
        "galleryapp" to AppCachePolicy(),
        "bapp" to AppCachePolicy(),
        // Everything without an app (index, playground/demo pages).
        "default" to AppCachePolicy(),
    )

    @Volatile
    private var policies: Map<String, AppCachePolicy> = fromEnvironment()

    /** App id of a module name: "pos" -> "posapp"; null stays null. */
    fun appForModule(module: String?): String? = module?.takeIf { it.isNotBlank() }?.let { "${it}app" }

    fun forApp(app: String?): AppCachePolicy = policies[app] ?: policies.getValue("default")

    fun forModule(module: String?): AppCachePolicy = forApp(appForModule(module))

    /** Applies explicit policies (tests, alternate deployments); missing apps keep their defaults. */
    fun configure(overrides: Map<String, AppCachePolicy>) {
        policies = defaults + overrides
    }

    /** Re-reads the environment (the default on first use). */
    fun reset() {
        policies = fromEnvironment()
    }

    internal fun fromEnvironment(env: Map<String, String> = System.getenv()): Map<String, AppCachePolicy> =
        defaults.mapValues { (app, policy) ->
            val prefix = "SDUI_CACHE_" + app.uppercase()
            AppCachePolicy(
                backendSeconds = env["${prefix}_BACKEND_SECONDS"]?.toIntOrNull() ?: policy.backendSeconds,
                clientSeconds = env["${prefix}_CLIENT_SECONDS"]?.toIntOrNull() ?: policy.clientSeconds,
            )
        }
}
