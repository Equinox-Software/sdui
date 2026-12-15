package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.model.BackendError
import sdui_frontend.pages.ALL_MODULES
import sdui_frontend.pages.moduleForContentPath
import sdui_frontend.ui.component.AppComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A customer must not be able to "doctor" entitlements: hiding a tile in the
 * UI is cosmetic, the backend enforces the signed `licenses` claim on every
 * content request. These tests craft direct requests exactly as a malicious
 * client would, and prove the server decides from its own signed claim only.
 */
class ModuleLicenseE2ETest {

    /** A paying customer who only bought the POS module. */
    private fun buyerDeps(allowAnonymous: Boolean = false) = testDependencies(
        backendHost = null,
        auth = testAuthConfig(
            users = mapOf(
                "buyer" to "buyer",
                "admin" to "admin",
            ),
            roles = mapOf(
                "buyer" to setOf("pos"),
                "admin" to setOf("admin"),
            ),
            licenses = mapOf(
                "buyer" to setOf("pos"),
                "admin" to ALL_MODULES,
            ),
            allowAnonymousModules = allowAnonymous,
        ),
    )

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.login(username: String): String {
        val response = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"$username","password":"$username"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject
            .getValue("token").jsonPrimitive.content
    }

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content) + children.orEmpty().flatMap { it.texts() })
            .filter { it.isNotBlank() }

    @Test
    fun `a buyer can open the licensed module and is blocked from an unlicensed one`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("buyer")

        val pos = client.get("/content/pos") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, pos.status)

        val warehouse = client.get("/content/warehouse") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.Forbidden, warehouse.status)
        val error = Json.decodeFromString<BackendError>(warehouse.bodyAsText())
        assertEquals(403, error.errorCode)
        assertTrue(error.message.contains("plan"), error.message)
    }

    @Test
    fun `percent-encoded paths cannot bypass the module gate`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("buyer")

        // The router decodes %77arehouse to "warehouse", so the gate must too.
        val response = client.post {
            url { encodedPath = "/content/%77arehouse" }
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.Forbidden, response.status)

        val unit = sdui_frontend.pages.moduleForContentPath("/content/%70os/cart")
        assertEquals("pos", unit)
    }

    @Test
    fun `the contract pdf download is gated by its module too`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("buyer")

        val response = client.post("/content/contract/pdf") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("{}")
        }

        // The buyer only licensed POS - contract is a separate module.
        assertEquals(HttpStatusCode.Forbidden, response.status)
    }

    @Test
    fun `sub-routes are gated by their parent module too`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("buyer")

        assertEquals(
            HttpStatusCode.OK,
            client.post("/content/pos/cart") { header(HttpHeaders.Authorization, "Bearer $token") }.status,
        )
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/content/warehouse/receive") { header(HttpHeaders.Authorization, "Bearer $token") }.status,
        )
        assertEquals(
            HttpStatusCode.OK,
            client.post("/content/pos/order") { header(HttpHeaders.Authorization, "Bearer $token") }.status,
        )
    }

    @Test
    fun `a client cannot grant itself a license by sending it in the request body`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("buyer")

        val response = client.post("/content/warehouse") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"licenses":["warehouse","inventory"],"module":"warehouse"}""")
        }

        assertEquals(HttpStatusCode.Forbidden, response.status)
    }

    @Test
    fun `dropping the token does not bypass a license check`() = testApplication {
        application { module(buyerDeps(allowAnonymous = false)) }

        assertEquals(HttpStatusCode.Forbidden, client.get("/content/pos").status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/content/warehouse").status)
    }

    @Test
    fun `doctored tokens signed with another key are rejected`() = testApplication {
        application { module(buyerDeps()) }

        val forged = com.auth0.jwt.JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "buyer")
            .withClaim("licenses", ALL_MODULES.toList())
            .withExpiresAt(java.util.Date(System.currentTimeMillis() + 60_000))
            .sign(
                com.auth0.jwt.algorithms.Algorithm.RSA256(
                    TestKeys.publicKey,
                    java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
                        .generateKeyPair().private as java.security.interfaces.RSAPrivateKey,
                ),
            )

        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get("/content/warehouse") { header(HttpHeaders.Authorization, "Bearer $forged") }.status,
        )
    }

    @Test
    fun `the homescreen and login routes only list licensed apps`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("buyer")

        val page = Json.decodeFromString<AppComponent>(
            client.get("/content/index") { header(HttpHeaders.Authorization, "Bearer $token") }.bodyAsText(),
        )
        val texts = page.texts()
        assertTrue(texts.contains("POS"))
        assertFalse(texts.contains("Warehouse inventory"), texts.toString())
        assertFalse(texts.contains("Image loading"))

        val routes = client.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"buyer","password":"buyer"}""")
        }.bodyAsText().let { Json.parseToJsonElement(it).jsonObject.getValue("routes").jsonArray }
            .map { it.jsonPrimitive.content }
        assertTrue(routes.contains("pos"))
        assertFalse(routes.contains("warehouse"), routes.toString())
    }

    @Test
    fun `a customer with all licenses can still open every module`() = testApplication {
        application { module(buyerDeps()) }
        val token = login("admin")

        listOf("pos", "warehouse", "inventory", "revenue", "production", "service").forEach { route ->
            assertEquals(
                HttpStatusCode.OK,
                client.get("/content/$route") { header(HttpHeaders.Authorization, "Bearer $token") }.status,
                "module $route",
            )
        }
    }

    @Test
    fun `old tokens without a licenses claim grant nothing`() = testApplication {
        application { module(buyerDeps()) }
        val oldToken = testToken(username = "buyer", roles = listOf("admin"), modules = emptyList())

        assertEquals(
            HttpStatusCode.Forbidden,
            client.get("/content/warehouse") { header(HttpHeaders.Authorization, "Bearer $oldToken") }.status,
        )
    }

    @Test
    fun `demo mode with anonymous access enabled keeps public pages usable`() = testApplication {
        application { module(buyerDeps(allowAnonymous = true)) }

        assertEquals(HttpStatusCode.OK, client.get("/content/pos").status)
        assertEquals(HttpStatusCode.OK, client.get("/content/gallery").status)
    }

    @Test
    fun `content paths map to the owning module`() {
        assertEquals("pos", moduleForContentPath("/content/pos"))
        assertEquals("pos", moduleForContentPath("/content/pos/product"))
        assertEquals("pos", moduleForContentPath("/content/pos/cart"))
        assertEquals("contract", moduleForContentPath("/content/contract/pdf"))
        assertEquals("revenue", moduleForContentPath("/content/revenue/export"))
        assertEquals("notifications", moduleForContentPath("/content/notifications/clear"))
        assertEquals(null, moduleForContentPath("/content/a"))
        assertEquals(null, moduleForContentPath("/content/unknown"))
    }

    @Test
    fun `fail closed when a user has no license entry`() {
        val config = testAuthConfig(
            users = mapOf("newcustomer" to "newcustomer"),
            licenses = mapOf("other" to setOf("pos")),
            allowAnonymousModules = false,
        )
        assertEquals(emptySet(), config.licensesOf("newcustomer"))
        assertEquals(setOf("pos"), config.licensesOf("other"))
    }
}
