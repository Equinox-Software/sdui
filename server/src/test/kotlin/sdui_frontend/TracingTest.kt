package sdui_frontend

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.content.TextContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import org.junit.jupiter.api.Test
import sdui_frontend.plugins.TracingConfig
import sdui_frontend.plugins.configureTracing
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TracingTest {

    @Test
    fun `span is exported to zipkin with b3 parent`() = testApplication {
        val bodies = CopyOnWriteArrayList<String>()
        val engine = MockEngine { request ->
            bodies += (request.body as? TextContent)?.text ?: request.body.toString()
            respond(content = "{}", status = HttpStatusCode.Accepted)
        }
        application {
            configureTracing(TracingConfig(zipkinUrl = "http://zipkin.test:9411", engine = engine))
            routing { get("/hello") { call.respondText("hi") } }
        }
        val response = client.get("/hello") {
            header("X-B3-TraceId", "0123456789abcdef0123456789abcdef")
            header("X-B3-SpanId", "0123456789abcdef")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        // Export happens asynchronously; poll briefly.
        var exported = ""
        repeat(50) {
            delay(50)
            exported = bodies.joinToString(" ")
            if ("traceId" in exported) return@repeat
        }
        assertTrue("0123456789abcdef0123456789abcdef" in exported, "missing traceId in $exported")
        assertTrue("0123456789abcdef" in exported, "missing parent span id in $exported")
        assertTrue("GET /hello" in exported, "missing span name in $exported")
    }

    @Test
    fun `sampled-out upstream stays sampled out`() = testApplication {
        val bodies = CopyOnWriteArrayList<String>()
        val engine = MockEngine { request ->
            bodies += (request.body as? TextContent)?.text ?: request.body.toString()
            respond(content = "{}", status = HttpStatusCode.Accepted)
        }
        application {
            configureTracing(TracingConfig(zipkinUrl = "http://zipkin.test:9411", engine = engine))
            routing { get("/hello") { call.respondText("hi") } }
        }
        client.get("/hello") { header("X-B3-Sampled", "0") }
        delay(200)
        assertTrue(bodies.isEmpty(), "no span expected when sampled out, got $bodies")
    }

    @Test
    fun `no zipkin url means no tracing`() = testApplication {
        application {
            configureTracing(TracingConfig(zipkinUrl = null))
            routing { get("/hello") { call.respondText("hi") } }
        }
        val response = client.get("/hello")
        assertEquals(HttpStatusCode.OK, response.status)
    }
}
