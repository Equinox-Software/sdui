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
import java.util.concurrent.ThreadLocalRandom

private val requestStart = AttributeKey<Long>("RequestStart")
private val requestId = AttributeKey<String>("RequestId")

fun Application.configureMonitoring() {
    intercept(ApplicationCallPipeline.Setup) {
        val id = call.request.headers[HttpHeaders.XRequestId]
            ?.takeIf { it.length in 1..64 }
            ?: newRequestId()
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

private val REQUEST_ID_HEX = "0123456789abcdef".toCharArray()

/** RFC 4122 version 4 UUID without the synchronized SecureRandom of UUID.randomUUID(). */
internal fun newRequestId(): String {
    val random = ThreadLocalRandom.current()
    val msb = (random.nextLong() and 0xffffffffffff0fffuL.toLong()) or 0x0000000000004000L
    val lsb = (random.nextLong() and 0x3fffffffffffffffuL.toLong()) or 0x8000000000000000uL.toLong()
    val chars = CharArray(36)
    var pos = 0
    fun putDigits(value: Long, digits: Int) {
        for (shift in (digits - 1) * 4 downTo 0 step 4) {
            chars[pos++] = REQUEST_ID_HEX[((value ushr shift) and 0xF).toInt()]
        }
    }
    putDigits(msb ushr 32, 8)
    chars[pos++] = '-'
    putDigits((msb ushr 16) and 0xFFFF, 4)
    chars[pos++] = '-'
    putDigits(msb and 0xFFFF, 4)
    chars[pos++] = '-'
    putDigits((lsb ushr 48) and 0xFFFF, 4)
    chars[pos++] = '-'
    putDigits(lsb and 0xFFFFffffffffL, 12)
    return String(chars)
}

/** The id assigned to this call in the Setup intercept (also sent as X-Request-Id). */
private fun io.ktor.server.application.ApplicationCall.requestId(): String? =
    attributes.getOrNull(requestId)
