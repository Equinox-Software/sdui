package sdui_frontend.plugins

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.security.SecureRandom
import kotlin.time.Duration.Companion.nanoseconds

/**
 * Zipkin tracing, enabled by setting `ZIPKIN_URL` (e.g. http://zipkin:9411).
 * Without it the server behaves exactly as before - no spans, no overhead.
 *
 * Incoming B3 headers (X-B3-TraceId / X-B3-SpanId / X-B3-Sampled) are honoured:
 * a sampled-out upstream request stays sampled out, and our span joins the
 * caller's trace as a child. Spans are exported asynchronously to the Zipkin
 * v2 API; export failures are swallowed (tracing must never break requests).
 */
class TracingConfig(
    var zipkinUrl: String? = null,
    var serviceName: String = "sdui-server",
    /** Injectable engine for tests; production uses CIO. */
    var engine: io.ktor.client.engine.HttpClientEngine? = null,
)

private val traceContextKey = AttributeKey<TraceContext>("SduiTraceContext")

private data class TraceContext(
    val traceId: String,
    val spanId: String,
    val parentId: String?,
    val sampled: Boolean,
    val startNanos: Long,
)

@Serializable
private data class ZipkinEndpoint(val serviceName: String)

@Serializable
private data class ZipkinSpan(
    val traceId: String,
    val id: String,
    val parentId: String? = null,
    val name: String,
    val timestamp: Long,
    val duration: Long,
    val localEndpoint: ZipkinEndpoint,
    val tags: Map<String, String> = emptyMap(),
)

private val random = SecureRandom()

private fun randomHex(bytes: Int): String {
    val buffer = ByteArray(bytes)
    random.nextBytes(buffer)
    return buffer.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}

fun Application.configureTracing(config: TracingConfig = TracingConfig(zipkinUrl = System.getenv("ZIPKIN_URL"))) {
    val zipkinUrl = config.zipkinUrl?.trimEnd('/').takeUnless { it.isNullOrBlank() } ?: return
    val serviceName = System.getenv("SDUI_SERVICE_NAME") ?: config.serviceName
    val client = config.engine?.let { HttpClient(it) } ?: HttpClient(CIO)
    val exporter = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val json = kotlinx.serialization.json.Json { encodeDefaults = true }

    intercept(ApplicationCallPipeline.Setup) {
        val sampledHeader = call.request.headers["X-B3-Sampled"]
        val sampled = sampledHeader != "0" && sampledHeader != "false"
        val traceId = call.request.headers["X-B3-TraceId"]?.takeIf { it.length in 16..32 } ?: randomHex(16)
        val parentId = call.request.headers["X-B3-SpanId"]?.takeIf { it.length == 16 }
        call.attributes.put(
            traceContextKey,
            TraceContext(traceId, randomHex(8), parentId, sampled, System.nanoTime()),
        )
    }
    intercept(ApplicationCallPipeline.Call) {
        try {
            proceed()
        } finally {
            val context = call.attributes.getOrNull(traceContextKey)
            if (context != null && context.sampled) {
                val status = call.response.status()
                val duration = (System.nanoTime() - context.startNanos).nanoseconds.inWholeMicroseconds
                val span = ZipkinSpan(
                    traceId = context.traceId,
                    id = context.spanId,
                    parentId = context.parentId,
                    name = "${call.request.httpMethod.value} ${call.request.path()}",
                    timestamp = System.currentTimeMillis() * 1_000,
                    duration = duration.coerceAtLeast(1),
                    localEndpoint = ZipkinEndpoint(serviceName),
                    tags = buildMap {
                        put("http.method", call.request.httpMethod.value)
                        put("http.path", call.request.path())
                        status?.let { put("http.status_code", it.value.toString()) }
                        if (status != null && status.value >= 500) put("error", "true")
                    },
                )
                exporter.launch {
                    // Best effort: a failed export must never break the request.
                    runCatching {
                        kotlinx.coroutines.withTimeoutOrNull(3_000) {
                            client.post("$zipkinUrl/api/v2/spans") {
                                contentType(ContentType.Application.Json)
                                setBody(
                                    json.encodeToString(
                                        kotlinx.serialization.builtins.ListSerializer(ZipkinSpan.serializer()),
                                        listOf(span),
                                    )
                                )
                            }
                        }
                    }.getOrNull()
                }
            }
        }
    }
}
