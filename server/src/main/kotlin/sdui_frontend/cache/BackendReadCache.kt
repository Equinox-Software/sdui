package sdui_frontend.cache

import java.util.concurrent.ConcurrentHashMap

/**
 * Read-through cache for backend reads, scoped to the app of the current
 * request: each app has its own entries and its own TTL ([AppCachePolicy.backendSeconds]).
 *
 * Only reference data is cached by the caller (see [sdui_frontend.backend.CachedBackendApi]):
 * anything a user can change must never be served from here, so no invalidation
 * is needed - entries simply expire.
 */
class BackendReadCache(
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private data class Entry(val value: Any, val expiresAtMillis: Long)

    private val entries = ConcurrentHashMap<String, Entry>()

    /**
     * Returns the cached value for (app, [method], [args]) or loads and stores it.
     * Without an app in context, or with caching disabled for it, [load] runs every time.
     */
    suspend fun <T> cached(method: String, args: List<Any?> = emptyList(), load: suspend () -> T): T {
        val app = currentApp() ?: return load()
        val policy = AppCaches.forApp(app)
        if (policy.backendSeconds <= 0) return load()

        val key = buildString {
            append(app).append('|').append(method)
            args.forEach { append('|').append(it) }
        }
        val now = clock()
        entries[key]?.takeIf { it.expiresAtMillis > now }?.let { hit ->
            @Suppress("UNCHECKED_CAST")
            return hit.value as T
        }
        val value = load()
        entries[key] = Entry(value as Any, now + policy.backendSeconds * 1000L)
        return value
    }

    fun clear() = entries.clear()

    internal fun size(): Int = entries.size
}
