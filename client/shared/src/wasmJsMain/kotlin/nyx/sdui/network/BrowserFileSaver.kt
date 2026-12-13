package nyx.sdui.network

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Triggers a browser download for the file. */
class BrowserFileSaver : FileSaver {

    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun save(fileName: String, mimeType: String, bytes: ByteArray): String {
        val anchor = document.createElement("a") as HTMLElement
        anchor.setAttribute("href", "data:$mimeType;base64," + Base64.Default.encode(bytes))
        anchor.setAttribute("download", fileName)
        anchor.click()
        return "Download of $fileName started"
    }
}
