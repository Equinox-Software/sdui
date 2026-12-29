package sdui_frontend.pages

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.queryString
import io.ktor.server.request.receive
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.util.AttributeKey
import kotlinx.serialization.json.JsonElement
import sdui_frontend.backend.BackendApi
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.i18n.language
import sdui_frontend.mvvm.PageInput
import sdui_frontend.plugins.SduiVersion
import sdui_frontend.plugins.pageJson
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.viewport.ViewportBucket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * A page that is built once and then served pre-serialized. The JSON is kept
 * as UTF-8 bytes: they are what goes on the wire, no re-encoding per request.
 * Building the page validates it against `schema/sdui-page.schema.json`, so an
 * invalid page fails fast instead of reaching a client that cannot render it.
 */
class CachedPage(component: AppComponent) {
    val bytes: ByteArray = pageJson.encodeToString(AppComponent.serializer(), component).encodeToByteArray()

    init {
        val errors = SduiSchemaDocument.PAGE.validateCached(bytes.decodeToString())
        check(errors.isEmpty()) {
            "Page does not match schema/${SduiSchemaDocument.PAGE.file}: ${errors.joinToString("; ")}"
        }
    }
}

fun cached(build: () -> AppComponent) = CachedPage(build())

suspend fun ApplicationCall.respondCached(page: CachedPage) =
    respondBytes(page.bytes, ContentType.Application.Json)

/**
 * Responds with a content page, applying the client cache policy of its app
 * (see [sdui_frontend.cache.AppCaches]) when the page declares no cacheSeconds
 * of its own. Static pages served through [respondCached] keep their own meta.
 * Dynamic pages are validated against `schema/sdui-page.schema.json` before
 * they go on the wire.
 */
suspend fun ApplicationCall.respondPage(page: AppComponent) {
    preparePage(page)
    val json = pageJson.encodeToString(AppComponent.serializer(), page)
    SduiSchemaDocument.PAGE.requireValid(json)
    respondText(json, ContentType.Application.Json)
}

private fun ApplicationCall.preparePage(page: AppComponent) {
    val seconds = sdui_frontend.cache.AppCaches.forModule(moduleForContentPath(request.path())).clientSeconds
    if (page.cacheSeconds == null && seconds > 0) page.cacheSeconds = seconds
}

/**
 * Renders dynamic content pages through a bounded response cache of validated
 * UTF-8 JSON bytes. A key covers everything a page can depend on: route, page
 * input, language, viewport, caller identity, a one-second time bucket for
 * clock-derived content, and the backend's [BackendApi.stateRevision]. Any
 * backend mutation bumps the revision and makes all older entries unreachable;
 * requests that mutate the backend during rendering are never stored. Backends
 * without revisions (external HTTP backends) bypass the cache.
 */
class PageRenderer(
    private val backend: BackendApi,
    private val maxEntries: Int = 256,
    private val clockSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private data class RenderKey(
        val path: String,
        val query: String,
        val method: String,
        val input: String,
        val language: Language,
        val viewport: ViewportBucket,
        val authorization: String?,
        val variant: String?,
        val revision: Long,
        val second: Long,
    )

    private val cache = ConcurrentHashMap<RenderKey, ByteArray>()
    private val renders = AtomicLong()

    internal fun cacheSizeForTests(): Int = cache.size
    internal fun renderCountForTests(): Long = renders.get()

    suspend fun respond(call: ApplicationCall, variant: String? = null, build: suspend () -> AppComponent) {
        val revision = backend.stateRevision
        val input = PageInput(call.pageData())
        val inputString = input.values.toString()
        if (revision < 0 || inputString.length > MAX_CACHEABLE_INPUT_CHARS) {
            call.respondPage(build())
            return
        }
        val key = RenderKey(
            path = call.request.path(),
            query = call.request.queryString(),
            method = call.request.httpMethod.value,
            input = inputString,
            language = call.language(),
            viewport = ViewportBucket.fromHeaderValue(call.request.headers[SduiVersion.VIEWPORT_HEADER]),
            authorization = call.request.headers[HttpHeaders.Authorization],
            variant = variant,
            revision = revision,
            second = clockSeconds(),
        )
        cache[key]?.let { bytes ->
            call.respondBytes(bytes, ContentType.Application.Json)
            return
        }
        renders.incrementAndGet()
        val page = build()
        call.preparePage(page)
        val json = pageJson.encodeToString(AppComponent.serializer(), page)
        SduiSchemaDocument.PAGE.requireValid(json)
        val bytes = json.encodeToByteArray()
        if (backend.stateRevision == revision) {
            if (cache.size >= maxEntries) cache.clear()
            cache.putIfAbsent(key, bytes)
        }
        call.respondBytes(bytes, ContentType.Application.Json)
    }

    private companion object {
        /** Larger request bodies (e.g. signatures) are not worth caching. */
        const val MAX_CACHEABLE_INPUT_CHARS = 512
    }
}

/** Serves a dynamic page through [renderer]; [build] runs only on a cache miss. */
suspend fun ApplicationCall.respondPageCached(
    renderer: PageRenderer,
    variant: String? = null,
    build: suspend () -> AppComponent,
) = renderer.respond(this, variant, build)

/** A page that exists once per supported language, each pre-serialized. */
class LocalizedPage(build: (Messages) -> AppComponent) {
    private val pages = Language.entries.associateWith { language ->
        lazy { CachedPage(build(Messages.forLanguage(language))) }
    }

    fun forLanguage(language: Language): CachedPage = pages.getValue(language).value
}

private val pageDataAttribute = AttributeKey<Map<String, JsonElement>>("sdui.pageData")

/** Reads the page data the client sends along with a request (empty when there is none). */
suspend fun ApplicationCall.pageData(): Map<String, JsonElement> {
    attributes.getOrNull(pageDataAttribute)?.let { return it }
    val headers = request.headers
    val contentLength = headers[HttpHeaders.ContentLength]
    val hasTransferEncoding = headers[HttpHeaders.TransferEncoding] != null
    val data = if (contentLength == "0" || (contentLength == null && !hasTransferEncoding)) {
        emptyMap()
    } else {
        try {
            receive<Map<String, JsonElement>>()
        } catch (_: Exception) {
            emptyMap()
        }
    }
    attributes.put(pageDataAttribute, data)
    return data
}
