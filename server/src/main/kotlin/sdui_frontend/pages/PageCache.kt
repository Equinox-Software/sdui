package sdui_frontend.pages

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.util.AttributeKey
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonElement
import sdui_frontend.backend.BackendApi
import sdui_frontend.cache.AppCaches
import sdui_frontend.cache.AppScope
import sdui_frontend.i18n.Language
import sdui_frontend.i18n.Messages
import sdui_frontend.i18n.language
import sdui_frontend.plugins.SduiVersion
import sdui_frontend.plugins.pageJson
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.security.RenderIdentity
import sdui_frontend.security.renderIdentity
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.viewport.ViewportBucket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * A page that is built once and then served pre-serialized. The JSON is kept
 * as UTF-8 bytes: they are what goes on the wire, no re-encoding per request.
 * Building the page validates it against `schema/sdui-page.schema.json`, so an
 * invalid page fails fast instead of reaching a client that cannot render it.
 */
class CachedPage(component: AppComponent) {
    val bytes: ByteArray

    init {
        val json = pageJson.encodeToString(AppComponent.serializer(), component)
        val errors = SduiSchemaDocument.PAGE.validateCached(json)
        check(errors.isEmpty()) {
            "Page does not match schema/${SduiSchemaDocument.PAGE.file}: ${errors.joinToString("; ")}"
        }
        bytes = json.encodeToByteArray()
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

private fun ApplicationCall.pageApp(): String =
    AppCaches.appForModule(moduleForContentPath(request.path())) ?: "default"

/** Runs a content-page build inside the per-app cache scope of the request path. */
suspend fun <T> ApplicationCall.withPageAppScope(block: suspend () -> T): T =
    withContext(AppScope(pageApp())) { block() }

private fun ApplicationCall.preparePage(page: AppComponent, app: String = pageApp()) {
    val seconds = AppCaches.forApp(app).clientSeconds
    if (page.cacheSeconds == null && seconds > 0) page.cacheSeconds = seconds
}

/**
 * Renders dynamic content pages through a bounded response cache of validated
 * UTF-8 JSON bytes. A key covers everything a page can depend on: route, page
 * input (raw body + whether its Content-Type is JSON), language, viewport,
 * caller identity, an explicit per-route variant for clock-derived content
 * (for example index uptime), and the backend's [BackendApi.stateRevision].
 * Any backend mutation bumps the revision and makes all older entries
 * unreachable; requests that mutate the backend during rendering are never
 * stored. Backends without revisions (external HTTP backends) bypass the cache.
 */
class PageRenderer(
    private val backend: BackendApi,
    private val maxEntries: Int = 256,
) {
    private data class RenderKey(
        val path: String,
        val body: String,
        val jsonBody: Boolean,
        val language: Language,
        val viewport: ViewportBucket,
        val identity: RenderIdentity?,
        val variant: String?,
        val revision: Long,
    )

    private class Generation(
        val active: ConcurrentHashMap<RenderKey, ByteArray>,
        val previous: ConcurrentHashMap<RenderKey, ByteArray>?,
    )

    private val generationCapacity = maxOf(1, maxEntries / 2)
    private val cacheState = AtomicReference(Generation(ConcurrentHashMap(generationCapacity), null))
    private val writeLock = Any()
    private val renders = AtomicLong()

    private fun lookup(key: RenderKey): ByteArray? {
        val generation = cacheState.get()
        return generation.active[key] ?: generation.previous?.get(key)
    }

    private fun store(key: RenderKey, bytes: ByteArray) {
        synchronized(writeLock) {
            val current = cacheState.get()
            if (current.active.containsKey(key) || current.previous?.containsKey(key) == true) return
            if (current.active.size >= generationCapacity) {
                val previous = if (maxEntries >= 2) current.active else null
                cacheState.set(Generation(ConcurrentHashMap(generationCapacity), previous))
            }
            cacheState.get().active.putIfAbsent(key, bytes)
        }
    }

    internal fun cacheSizeForTests(): Int {
        val generation = cacheState.get()
        return generation.active.size + (generation.previous?.size ?: 0)
    }
    internal fun renderCountForTests(): Long = renders.get()

    suspend fun respond(call: ApplicationCall, variant: String? = null, build: suspend () -> AppComponent) {
        val revision = backend.stateRevision
        val body = call.rawPageBody()
        if (revision < 0 || body.length > MAX_CACHEABLE_INPUT_CHARS) {
            call.respondPage(call.withPageAppScope { build() })
            return
        }
        val key = RenderKey(
            path = call.request.path(),
            body = if (body == "{}") "" else body,
            jsonBody = isJsonContentType(call.request.headers[HttpHeaders.ContentType]),
            language = call.language(),
            viewport = ViewportBucket.fromHeaderValue(call.request.headers[SduiVersion.VIEWPORT_HEADER]),
            identity = call.renderIdentity(),
            variant = variant,
            revision = revision,
        )
        lookup(key)?.let { bytes ->
            call.respondBytes(bytes, ContentType.Application.Json)
            return
        }
        renders.incrementAndGet()
        val app = call.pageApp()
        val page = call.withPageAppScope { build() }
        call.preparePage(page, app)
        val json = pageJson.encodeToString(AppComponent.serializer(), page)
        SduiSchemaDocument.PAGE.requireValid(json)
        val bytes = json.encodeToByteArray()
        if (backend.stateRevision == revision) {
            store(key, bytes)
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
private val pageBodyAttribute = AttributeKey<String>("sdui.pageBody")

/** Raw request body text, read once per call (empty when there is none). */
internal suspend fun ApplicationCall.rawPageBody(): String {
    attributes.getOrNull(pageBodyAttribute)?.let { return it }
    val headers = request.headers
    val contentLength = headers[HttpHeaders.ContentLength]
    val hasTransferEncoding = headers[HttpHeaders.TransferEncoding] != null
    val body = if (contentLength == "0" || (contentLength == null && !hasTransferEncoding)) {
        ""
    } else {
        try {
            receiveText()
        } catch (_: Exception) {
            ""
        }
    }
    attributes.put(pageBodyAttribute, body)
    return body
}

/** Reads the page data the client sends along with a request (empty when there is none). */
suspend fun ApplicationCall.pageData(): Map<String, JsonElement> {
    attributes.getOrNull(pageDataAttribute)?.let { return it }
    val body = rawPageBody()
    val data = if (body.isEmpty() || body == "{}") {
        emptyMap()
    } else {
        parsePageData(body)
    }
    attributes.put(pageDataAttribute, data)
    return data
}

internal fun isJsonContentType(header: String?): Boolean {
    val contentType = try {
        header?.let(ContentType::parse)
    } catch (_: Exception) {
        null
    }
    return contentType != null && contentType.match(ContentType.Application.Json)
}

private fun ApplicationCall.parsePageData(body: String): Map<String, JsonElement> {
    if (!isJsonContentType(request.headers[HttpHeaders.ContentType])) return emptyMap()
    return try {
        pageJson.decodeFromString<Map<String, JsonElement>>(body)
    } catch (_: Exception) {
        emptyMap()
    }
}
