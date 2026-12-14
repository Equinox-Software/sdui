package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.backend.MockBackendApi
import sdui_frontend.domain.LeaveStatus
import sdui_frontend.domain.LeaveType
import sdui_frontend.domain.ShiftStatus
import sdui_frontend.ui.component.AppComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Time clock, leave, shipping and info center: mock backend rules and the pages on top. */
class HrAndShippingTest {

    private fun AppComponent.texts(): List<String> =
        (listOfNotNull(data?.jsonPrimitive?.content) + children.orEmpty().flatMap { it.texts() })
            .filter { it.isNotBlank() }

    private suspend fun io.ktor.client.HttpClient.content(route: String, body: String? = null): AppComponent =
        kotlinx.serialization.json.Json.decodeFromString(
            get("/content/$route") {
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }.bodyAsText(),
        )

    // --- backend rules ---

    @Test
    fun `a shift goes active, paused, resumed and closed`() = runBlocking {
        val api = MockBackendApi()
        assertEquals(ShiftStatus.ACTIVE, api.clockIn("E-1").status)
        assertEquals(ShiftStatus.PAUSED, api.pauseShift("E-1")?.status)
        // clocking in during a break resumes the same shift
        val resumed = api.clockIn("E-1")
        assertEquals(ShiftStatus.ACTIVE, resumed.status)
        assertEquals(1, api.shifts("E-1").size)
        val closed = api.clockOut("E-1")
        assertEquals(ShiftStatus.CLOSED, closed?.status)
        assertEquals(resumed.id, closed?.id)
        assertNull(api.clockOut("E-1"), "no open shift left")
        assertNull(api.pauseShift("E-1"))
        assertEquals(ShiftStatus.CLOSED, api.shifts("E-1").single().status)
    }

    @Test
    fun `vacation waits for approval, sick leave is recorded directly`() = runBlocking {
        val api = MockBackendApi()
        val vacation = api.requestLeave("E-2", LeaveType.VACATION, "2027-03-01", "2027-03-05", 5)
        assertEquals(LeaveStatus.PENDING, vacation.status)
        assertEquals(LeaveStatus.APPROVED, api.requestLeave("E-2", LeaveType.SICK, "2027-01-04", "2027-01-04", 1).status)
        assertEquals(LeaveStatus.APPROVED, api.approveLeave(vacation.id)?.status)
        // a decided request cannot be flipped
        assertEquals(LeaveStatus.APPROVED, api.rejectLeave(vacation.id)?.status)
        assertFailsWith<IllegalArgumentException> { api.requestLeave("E-2", LeaveType.VACATION, "2027-03-01", "2027-03-01", 0) }
    }

    @Test
    fun `shipments get a tracking number and box plus carrier price`() = runBlocking {
        val api = MockBackendApi()
        val box = api.boxTypes().first { it.code == "BXS-L" }
        val provider = api.shippingProviders().first { it.id == "SRV-SPEDIT" }
        val shipment = api.createShipment("C-2", listOf("desk-oak"), box.code, provider.id)
        assertEquals("SHIP-1", shipment.id)
        assertEquals("SPEDIT-100001", shipment.tracking)
        assertEquals(box.priceCents + provider.priceCents, shipment.priceCents)
        assertEquals(listOf(shipment), api.shipments())
        assertFailsWith<IllegalArgumentException> { api.createShipment("C-2", emptyList(), box.code, provider.id) }
        assertFailsWith<IllegalArgumentException> { api.createShipment("C-404", listOf("x"), box.code, provider.id) }
    }

    // --- pages ---

    @Test
    fun `time clock page clocks in, pauses and clocks out`() = testApplication {
        application { module(testDependencies()) }

        val idle = client.content("inhouse/time", """{"employee":"E-4"}""")
        assertTrue(idle.texts().any { it == "Not clocked in" }, idle.texts().toString())
        assertTrue(idle.texts().any { it.contains("David Rossi") })

        val active = client.content("inhouse/time", """{"employee":"E-4","clock":"in"}""")
        assertTrue(active.texts().contains("Clocked in"), active.texts().toString())

        val paused = client.content("inhouse/time", """{"employee":"E-4","clock":"pause"}""")
        assertTrue(paused.texts().contains("On a break"), paused.texts().toString())

        val out = client.content("inhouse/time", """{"employee":"E-4","clock":"out"}""")
        assertTrue(out.texts().any { it.startsWith("Clocked out") }, out.texts().toString())
        assertTrue(out.texts().contains("Recent shifts"))
    }

    @Test
    fun `leave request shows up and can be approved by the team`() = testApplication {
        application { module(testDependencies()) }

        val requested = client.content(
            "inhouse/time",
            """{"employee":"E-5","leave":"1","leave-type":"VACATION","leave-from":"2027-04-06","leave-to":"2027-04-09","leave-days":"4"}""",
        )
        assertTrue(requested.texts().contains("Leave request submitted."), requested.texts().toString())
        assertTrue(requested.texts().any { it.contains("2027-04-06 - 2027-04-09 (4 days)") })
        assertTrue(requested.texts().contains("Team requests to approve"))

        val approved = client.content("inhouse/time", """{"employee":"E-5","approve":"LR-3"}""")
        assertTrue(approved.texts().contains("Leave request approved."), approved.texts().toString())
        assertTrue(approved.texts().contains("Approved"))

        val invalid = client.content("inhouse/time", """{"employee":"E-5","leave":"1","leave-from":""}""")
        assertTrue(invalid.texts().any { it.startsWith("Please enter a start date") }, invalid.texts().toString())
    }

    @Test
    fun `shipping page creates a shipment and lists it`() = testApplication {
        application { module(testDependencies()) }

        val created = client.content(
            "warehouse/ship",
            """{"ship":"1","ship-customer":"C-1","ship-items":"chair-form, lamp-halo","ship-box":"BXS-S","ship-provider":"SRV-EXP"}""",
        )
        assertTrue(created.texts().contains("Shipment SHIP-1 created"), created.texts().toString())
        assertTrue(created.texts().any { it.contains("EXP-100001") })
        assertTrue(created.texts().any { it.contains("41.00 €") }, created.texts().toString())

        val listed = client.content("warehouse/ship")
        assertTrue(listed.texts().any { it.startsWith("SHIP-1 · Familie Berger") }, listed.texts().toString())

        val failed = client.content("warehouse/ship", """{"ship":"1","ship-customer":"C-1","ship-box":"BXS-S","ship-provider":"SRV-EXP"}""")
        assertTrue(failed.texts().any { it.startsWith("Could not create the shipment") }, failed.texts().toString())
    }

    @Test
    fun `info center summarizes customers and searches`() = testApplication {
        application { module(testDependencies()) }

        val page = client.content("info")
        assertTrue(page.texts().contains("Familie Berger"), page.texts().toString())
        assertTrue(page.texts().any { it.contains("open invoice(s)") })

        val search = client.content("info", """{"info-query":"Klarheit"}""")
        assertTrue(search.texts().any { it.startsWith("Büro Klarheit") }, search.texts().toString())
        assertTrue(search.texts().none { it == "Familie Berger" })

        val de = client.get("/content/info") { header("Accept-Language", "de") }.bodyAsText()
        assertTrue(de.contains("Kundenübersicht"))
    }
}
