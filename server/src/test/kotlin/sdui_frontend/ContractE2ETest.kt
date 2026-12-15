package sdui_frontend

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContractE2ETest {

    private val deps = testDependencies()

    private fun AppComponent.flatten(): List<AppComponent> =
        listOf(this) + children.orEmpty().flatMap { it.flatten() }

    @Test
    fun `contract page offers a signature pad and a pdf download`() = testApplication {
        application { module(deps) }
        val page = Json.decodeFromString<AppComponent>(client.get("/content/contract").bodyAsText())

        assertTrue(page.flatten().any { it.type == ComponentType.SIGNATURE && it.id == "signature" })
        assertTrue(page.flatten().any { it.action?.download == "content/contract/pdf" })
        assertTrue(page.flatten().any { it.id == "name" && it.type == ComponentType.EDIT_TEXT })
    }

    @Test
    fun `signed contract returns a downloadable pdf`() = testApplication {
        application { module(deps) }
        val signature = """{"width":300,"height":150,"strokes":[[{"x":0.1,"y":0.2},{"x":0.2,"y":0.3},{"x":0.4,"y":0.5}]]}"""
        val body = """{"name":"Max Mustermann","signature":${Json.encodeToString(signature)}}"""

        val response = client.post("/content/contract/pdf") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(ContentType.Application.Pdf, response.contentType()?.withoutParameters())
        assertEquals("attachment; filename=\"contract.pdf\"", response.headers[HttpHeaders.ContentDisposition])
        val bytes: ByteArray = response.body()
        assertTrue(bytes.size > 1000, "pdf should have content, was ${bytes.size} bytes")
        assertEquals("%PDF", bytes.copyOfRange(0, 4).decodeToString())
    }

    @Test
    fun `missing name or signature is rejected instead of issuing an unsigned pdf`() = testApplication {
        application { module(deps) }
        val signature = """{"width":300,"height":150,"strokes":[[{"x":0.1,"y":0.2},{"x":0.2,"y":0.3}]]}"""

        val noName = client.post("/content/contract/pdf") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"","signature":${Json.encodeToString(signature)}}""")
        }
        assertEquals(HttpStatusCode.BadRequest, noName.status)
        val noNameBody = noName.bodyAsText()
        assertTrue(noNameBody.contains("Please enter your name"), noNameBody)

        val noSignature = client.post("/content/contract/pdf") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Max Mustermann","signature":"not-a-signature"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, noSignature.status)
        val noSignatureBody = noSignature.bodyAsText()
        assertTrue(noSignatureBody.contains("draw your signature"), noSignatureBody)

        val emptySignature = client.post("/content/contract/pdf") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Max Mustermann","signature":${Json.encodeToString("""{"width":300,"height":150,"strokes":[]}""")}}""")
        }
        assertEquals(HttpStatusCode.BadRequest, emptySignature.status)
    }
}
