package sdui_backend

import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sdui_backend.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
