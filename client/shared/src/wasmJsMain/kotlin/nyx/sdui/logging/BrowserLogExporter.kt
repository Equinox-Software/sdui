package nyx.sdui.logging

import kotlinx.browser.document
import org.w3c.dom.HTMLElement

/** Triggers a text-file download in the browser. */
class BrowserLogExporter : LogExporter {
    override suspend fun export(content: String): String {
        val anchor = document.createElement("a") as HTMLElement
        anchor.setAttribute("href", "data:text/plain;charset=utf-8," + percentEncode(content))
        anchor.setAttribute("download", "sdui-logs.txt")
        anchor.click()
        return "Log download started"
    }
}
