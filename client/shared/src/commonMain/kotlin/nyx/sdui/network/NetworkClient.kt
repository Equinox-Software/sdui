package nyx.sdui.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.logging.Logger
import io.ktor.http.contentType
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import nyx.sdui.logging.AppLog
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement

val sduiJson = Json {
    prettyPrint = true
    isLenient = true
    ignoreUnknownKeys = true
}

/** Serializes the values the SDUI pages put into [nyx.sdui.MainViewModel.pageData]. */
fun serializeAny(value: Any): JsonElement? = when (value) {
    is String -> sduiJson.encodeToJsonElement(value)
    is Int -> sduiJson.encodeToJsonElement(value)
    is Boolean -> sduiJson.encodeToJsonElement(value)
    is Long -> sduiJson.encodeToJsonElement(value)
    is JsonElement -> value
    else -> null
}

/**
 * Creates the HTTP client for the SDUI backend. Each platform passes its engine
 * (CIO on Android/desktop, Darwin on iOS, JS on web); tests pass a MockEngine.
 */
fun createHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    configureSduiClient()
}

internal fun HttpClientConfig<*>.configureSduiClient() {
    defaultRequest {
        contentType(ContentType.Application.Json)
    }
    install(ContentNegotiation) {
        json(sduiJson)
    }
    install(Logging) {
        logger = object : Logger {
            override fun log(message: String) {
                AppLog.log("HTTP $message")
            }
        }
        level = LogLevel.INFO
    }
    install(io.ktor.client.plugins.sse.SSE)
    install(HttpTimeout) {
        requestTimeoutMillis = 15_000
        connectTimeoutMillis = 15_000
    }
}
