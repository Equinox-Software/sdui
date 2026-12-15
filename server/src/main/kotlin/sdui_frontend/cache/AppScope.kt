package sdui_frontend.cache

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * Marks the app ("posapp", "deliveryapp", ...) a request belongs to, so caches
 * can be scoped per app without threading it through every ViewModel.
 * Set once per content request in the routing layer.
 */
class AppScope(val app: String) : AbstractCoroutineContextElement(AppScope) {
    companion object Key : CoroutineContext.Key<AppScope>
}

/** The app of the current request, or null outside a content request. */
suspend fun currentApp(): String? = coroutineContext[AppScope]?.app
