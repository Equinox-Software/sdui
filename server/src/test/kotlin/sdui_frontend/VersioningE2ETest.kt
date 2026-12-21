package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import sdui_frontend.config.Instance
import sdui_frontend.model.HealthResponse
import sdui_frontend.plugins.SduiVersion
import sdui_frontend.plugins.ServerVersion
import sdui_frontend.plugins.VersionMismatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VersioningE2ETest {

    private val deps = testDependencies()

    @Test
    fun `version endpoint announces the protocol versions`() = testApplication {
        application { module(deps) }
        val response = client.get("/version")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            ServerVersion(SduiVersion.SERVER, SduiVersion.API, SduiVersion.MIN_CLIENT_API),
            Json.decodeFromString<ServerVersion>(response.bodyAsText()),
        )
    }

    @Test
    fun `health endpoint reports the instance and versions`() = testApplication {
        application { module(deps) }
        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
        val health = Json.decodeFromString<HealthResponse>(response.bodyAsText())
        assertEquals("ok", health.status)
        assertEquals(Instance.id, health.instance)
        assertEquals(SduiVersion.SERVER, health.server)
        assertEquals(SduiVersion.API, health.api)
    }

    @Test
    fun `an old client api is rejected with both versions`() = testApplication {
        application { module(deps) }
        val response = client.get("/") {
            header(SduiVersion.CLIENT_VERSION_HEADER, "2")
        }

        assertEquals(HttpStatusCode.UpgradeRequired, response.status)
        val mismatch = Json.decodeFromString<VersionMismatch>(response.bodyAsText())
        assertEquals(2, mismatch.clientApi)
        assertEquals(SduiVersion.API, mismatch.serverApi)
        assertEquals(SduiVersion.SERVER, mismatch.serverVersion)
        assertTrue(mismatch.message.contains("update"), mismatch.message)
        assertEquals(response.headers["X-Request-Id"], mismatch.requestId)
    }

    @Test
    fun `an old client is rejected before routing`() = testApplication {
        application { module(deps) }
        // Even a path that does not exist answers 417 instead of 404.
        val response = client.get("/no/such/route") {
            header(SduiVersion.CLIENT_VERSION_HEADER, "1")
        }
        assertEquals(HttpStatusCode.UpgradeRequired, response.status)
    }

    @Test
    fun `current missing and malformed client versions pass`() = testApplication {
        application { module(deps) }

        assertEquals(
            HttpStatusCode.OK,
            client.get("/") { header(SduiVersion.CLIENT_VERSION_HEADER, SduiVersion.MIN_CLIENT_API.toString()) }.status,
        )
        assertEquals(HttpStatusCode.OK, client.get("/").status)
        // A non-numeric header is treated like no header at all.
        assertEquals(
            HttpStatusCode.OK,
            client.get("/") { header(SduiVersion.CLIENT_VERSION_HEADER, "not-a-number") }.status,
        )
    }
}
