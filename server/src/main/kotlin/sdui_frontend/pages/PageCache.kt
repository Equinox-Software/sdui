package sdui_frontend.pages

import io.ktor.http.ContentType
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.path
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import kotlinx.serialization.json.JsonElement
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.plugins.pageJson
import sdui_frontend.ui.component.AppComponent

/**
 * A page that is built once and then served pre-serialized. The JSON is kept
 * as UTF-8 bytes: they are what goes on the wire, no re-encoding per request.
 */
class CachedPage(component: AppComponent) {
    val bytes: ByteArray = pageJson.encodeToString(AppComponent.serializer(), component).encodeToByteArray()
}

fun cached(build: () -> AppComponent) = CachedPage(build())

suspend fun ApplicationCall.respondCached(page: CachedPage) =
    respondBytes(page.bytes, ContentType.Application.Json)

/**
 * Responds with a content page, applying the client cache policy of its app
 * (see [sdui_frontend.cache.AppCaches]) when the page declares no cacheSeconds
 * of its own. Static pages served through [respondCached] keep their own meta.
 */
suspend fun ApplicationCall.respondPage(page: AppComponent) {
    val seconds = sdui_frontend.cache.AppCaches.forModule(moduleForContentPath(request.path())).clientSeconds
    if (page.cacheSeconds == null && seconds > 0) page.cacheSeconds = seconds
    respond(page)
}

/** A page that exists once per supported language, each pre-serialized. */
class LocalizedPage(build: (Messages) -> AppComponent) {
    private val pages = Language.entries.associateWith { language ->
        lazy { CachedPage(build(Messages.forLanguage(language))) }
    }

    fun forLanguage(language: Language): CachedPage = pages.getValue(language).value
}

/** Reads the page data the client sends along with a request (empty when there is none). */
suspend fun ApplicationCall.pageData(): Map<String, JsonElement> =
    try {
        receive<Map<String, JsonElement>>()
    } catch (_: Exception) {
        emptyMap()
    }
