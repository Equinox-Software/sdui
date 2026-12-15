package sdui_backend.plugins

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
import sdui_backend.model.BackendError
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
            call.application.log.error("Unhandled exception for ${call.request.path()}", cause)
            // No internals to the caller - the cause only goes to the server log.
            call.respond(
                HttpStatusCode.InternalServerError,
                BackendError(
                    HttpStatusCode.InternalServerError,
                    "Sorry, something went wrong on our side. Please try again in a moment.",
                ),
            )
        }
    }
}
