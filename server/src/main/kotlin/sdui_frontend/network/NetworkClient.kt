package sdui_frontend.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.URLProtocol
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

const val BACKEND_HOST = "sdui-test-database.herokuapp.com"

private val jsonFormat = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
}

/**
 * Creates the HTTP client used to talk to the backend. Tests can pass a [MockEngine]
 * (or any other engine) and get mock data instead of real network calls.
 */
fun createBackendClient(engine: HttpClientEngine? = null): HttpClient {
    val configure: io.ktor.client.HttpClientConfig<*>.() -> Unit = {
        expectSuccess = true
        defaultRequest {
            host = System.getenv("BACKEND_HOST") ?: BACKEND_HOST
            url {
                protocol = URLProtocol.HTTPS
            }
            contentType(ContentType.Application.Json)
        }
        install(ContentNegotiation) {
            json(jsonFormat)
        }
        install(io.ktor.client.plugins.sse.SSE)
    }
    return if (engine != null) HttpClient(engine, configure) else HttpClient(CIO, configure)
}

suspend fun <T> HttpClient.requestAndCatch(
    block: suspend HttpClient.() -> T,
    errorHandler: suspend ResponseException.() -> T,
): T = runCatching { block() }
    .getOrElse {
        when (it) {
            is ResponseException -> it.errorHandler()
            else -> throw it
        }
    }
