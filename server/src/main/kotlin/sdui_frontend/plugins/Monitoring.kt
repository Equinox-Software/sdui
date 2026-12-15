package sdui_frontend.plugins

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey
import org.slf4j.event.Level
import sdui_frontend.model.BackendError
import java.util.UUID

private val requestStart = AttributeKey<Long>("RequestStart")
private val requestId = AttributeKey<String>("RequestId")

fun Application.configureMonitoring() {
    intercept(ApplicationCallPipeline.Setup) {
        val id = call.request.headers[HttpHeaders.XRequestId]
            ?.takeIf { it.length in 1..64 }
            ?: UUID.randomUUID().toString()
        call.attributes.put(requestId, id)
        call.response.header(HttpHeaders.XRequestId, id)
        // Which of the load-balanced instances answered - handy when debugging.
        call.response.header("X-SDUI-Instance", sdui_frontend.config.Instance.id)
        call.attributes.put(requestStart, System.nanoTime())
    }

    install(CallLogging) {
        level = Level.INFO
        mdc("requestId") { call -> call.attributes.getOrNull(requestId) }
        format { call ->
            val status = call.response.status()?.value ?: "-"
            val tookMs = call.attributes.getOrNull(requestStart)?.let { (System.nanoTime() - it) / 1_000_000 } ?: 0
            "$status ${call.request.httpMethod.value} ${call.request.path()} ${tookMs}ms"
        }
    }

    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("X-Frame-Options", "DENY")
        header("Referrer-Policy", "no-referrer")
    }

    install(StatusPages) {
        exception<Throwable> { call, cause ->
            // Friendly message for HTML-ish clients, no internals leaked beyond that.
            val friendly = "Sorry, something went wrong on our side. Please try again in a moment."
            call.application.log.error(
                "Unhandled exception for ${call.request.path()} [requestId=${call.requestId()}]",
                cause,
            )
            call.respond(
                HttpStatusCode.InternalServerError,
                BackendError(
                    HttpStatusCode.InternalServerError,
                    friendly,
                    requestId = call.requestId(),
                ),
            )
        }
    }
}

/** The id assigned to this call in the Setup intercept (also sent as X-Request-Id). */
private fun io.ktor.server.application.ApplicationCall.requestId(): String? =
    attributes.getOrNull(requestId)
