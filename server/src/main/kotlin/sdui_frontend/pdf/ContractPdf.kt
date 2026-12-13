package sdui_frontend.pdf

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import sdui_frontend.domain.SignatureData
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Renders the signed contract as a one-page PDF. */
object ContractPdf {

    private val font = PDType1Font(Standard14Fonts.FontName.HELVETICA)
    private val bold = PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)

    fun create(
        title: String,
        paragraphs: List<String>,
        signer: String,
        signature: SignatureData?,
        date: LocalDate = LocalDate.now(),
    ): ByteArray {
        PDDocument().use { document ->
            val page = PDPage()
            document.addPage(page)

            PDPageContentStream(document, page).use { content ->
                var y = page.mediaBox.height - 72f

                content.beginText()
                content.setFont(bold, 18f)
                content.newLineAtOffset(72f, y)
                content.showText(title)
                content.endText()
                y -= 36f

                content.setFont(font, 11f)
                for (paragraph in paragraphs) {
                    for (line in paragraph.wrapAt(content, 11f, page.mediaBox.width - 144f)) {
                        content.beginText()
                        content.setFont(font, 11f)
                        content.newLineAtOffset(72f, y)
                        content.showText(line)
                        content.endText()
                        y -= 16f
                    }
                    y -= 8f
                }

                y -= 24f
                content.beginText()
                content.setFont(bold, 11f)
                content.newLineAtOffset(72f, y)
                content.showText("Signer: $signer")
                content.endText()
                y -= 16f
                content.beginText()
                content.setFont(font, 11f)
                content.newLineAtOffset(72f, y)
                content.showText("Date: ${date.format(DateTimeFormatter.ISO_DATE)}")
                content.endText()

                y -= 24f
                content.setLineWidth(0.75f)
                content.moveTo(72f, y)
                content.lineTo(page.mediaBox.width - 72f, y)
                content.stroke()

                signature?.let {
                    drawSignature(content, it, left = 72f, top = y - 8f, width = 240f, height = 90f)
                }
            }

            val output = ByteArrayOutputStream()
            document.save(output)
            return output.toByteArray()
        }
    }

    private fun drawSignature(
        content: PDPageContentStream,
        signature: SignatureData,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ) {
        content.setLineWidth(1.5f)
        content.setLineCapStyle(1)
        signature.strokes.forEach { stroke ->
            val first = stroke.firstOrNull() ?: return@forEach
            content.moveTo(left + first.x * width, top - first.y * height)
            stroke.drop(1).forEach { point ->
                content.lineTo(left + point.x * width, top - point.y * height)
            }
            content.stroke()
        }
    }

    private fun String.wrapAt(content: PDPageContentStream, size: Float, maxWidth: Float): List<String> {
        val words = split(' ')
        val lines = mutableListOf<String>()
        var line = StringBuilder()
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            val width = font.getStringWidth(candidate) / 1000f * size
            if (width > maxWidth && line.isNotEmpty()) {
                lines += line.toString()
                line = StringBuilder(word)
            } else {
                line = StringBuilder(candidate)
            }
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines
    }
}
