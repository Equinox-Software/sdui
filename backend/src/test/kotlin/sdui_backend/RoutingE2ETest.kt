package sdui_backend

import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_backend.data.ProfileRepository
import sdui_backend.model.BackendError
import sdui_backend.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RoutingE2ETest {

    private val repository = InMemoryProfileRepository()
    private val deps = testDependencies(profiles = repository)

    @Test
    fun `root responds with greeting`() = testApplication {
        application { module(deps) }
        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("Hello World!", response.bodyAsText())
    }

    @Test
    fun `json demo route serializes a map`() = testApplication {
        application { module(deps) }
        val response = client.get("/json/kotlinx-serialization")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            """{"hello":"world"}""",
            Json.parseToJsonElement(response.bodyAsText()).jsonObject.toString(),
        )
    }

    @Test
    fun `location route uses default arguments`() = testApplication {
        application { module(deps) }
        assertEquals(
            "Location: name=foo, arg1=42, arg2=default",
            client.get("/location/foo").bodyAsText(),
        )
    }

    @Test
    fun `location route accepts query arguments`() = testApplication {
        application { module(deps) }
        assertEquals(
            "Location: name=foo, arg1=7, arg2=bar",
            client.get("/location/foo?arg1=7&arg2=bar").bodyAsText(),
        )
    }

    @Test
    fun `nested resource routes are resolved`() = testApplication {
        application { module(deps) }
        assertEquals("Inside Edit(type=Type(name=t))", client.get("/type/t/edit").bodyAsText())
        assertEquals("Inside List(type=Type(name=t), page=3)", client.get("/type/t/list/3").bodyAsText())
    }

    @Test
    fun `profile lifecycle create then read`() = testApplication {
        application { module(deps) }

        assertEquals(HttpStatusCode.NotFound, client.get("/profile/user-1").status)

        val created = client.get("/profile/user-1/createGET")
        assertEquals(HttpStatusCode.OK, created.status)
        assertEquals("user-1", Json.parseToJsonElement(created.bodyAsText()).jsonObject.getValue("id").jsonPrimitive.content)

        val fetched = client.get("/profile/user-1")
        assertEquals(HttpStatusCode.OK, fetched.status)
        assertEquals(
            Json.decodeFromString<UserProfile>(fetched.bodyAsText()),
            UserProfile("user-1"),
        )
    }

    @Test
    fun `profile can be created with put`() = testApplication {
        application { module(deps) }
        assertEquals(HttpStatusCode.OK, client.put("/profile/user-2/create").status)
        assertEquals(HttpStatusCode.OK, client.get("/profile/user-2").status)
    }

    @Test
    fun `missing profile answers with the requested id in the message`() = testApplication {
        application { module(deps) }
        val response = client.get("/profile/nobody")
        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals("UserProfile with ID nobody does not exist.", response.bodyAsText())
    }

    @Test
    fun `head request returns no body`() = testApplication {
        application { module(deps) }
        val response = client.head("/")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("", response.bodyAsText())
    }

    @Test
    fun `unknown routes are 404`() = testApplication {
        application { module(deps) }
        assertEquals(HttpStatusCode.NotFound, client.get("/no/such/route").status)
    }

    @Test
    fun `responses carry the default security headers`() = testApplication {
        application { module(deps) }
        val response = client.get("/")
        assertEquals("nosniff", response.headers["X-Content-Type-Options"])
        assertEquals("DENY", response.headers["X-Frame-Options"])
        assertEquals("no-referrer", response.headers["Referrer-Policy"])
    }

    @Test
    fun `a client supplied request id is echoed`() = testApplication {
        application { module(deps) }
        val response = client.get("/") { header("X-Request-Id", "my-request-1") }
        assertEquals("my-request-1", response.headers["X-Request-Id"])
    }

    @Test
    fun `a request id is generated when absent or too long`() = testApplication {
        application { module(deps) }

        val generated = client.get("/").headers["X-Request-Id"]
        assertEquals(36, generated?.length)

        val tooLong = "x".repeat(65)
        val replaced = client.get("/") { header("X-Request-Id", tooLong) }.headers["X-Request-Id"]
        assertEquals(36, replaced?.length)
        assertNotEquals(tooLong, replaced)
    }

    @Test
    fun `repository failures become a generic 500`() = testApplication {
        application { module(testDependencies(profiles = FailingProfileRepository())) }
        for (response in listOf(
            client.get("/profile/x/createGET"),
            client.put("/profile/x/create"),
            client.get("/profile/x"),
        )) {
            assertEquals(HttpStatusCode.InternalServerError, response.status)
            val error = Json.decodeFromString<BackendError>(response.bodyAsText())
            assertEquals(500, error.errorCode)
            // Internals stay in the server log, never in the response.
            assertTrue("db is down" !in error.message)
            assertTrue(error.message.startsWith("Sorry, something went wrong"))
        }
    }
}

private class FailingProfileRepository : ProfileRepository {
    override suspend fun create(id: String): UserProfile = throw IllegalStateException("db is down")
    override suspend fun findById(id: String): UserProfile? = throw IllegalStateException("db is down")
}
