package nyx.sdui.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonPrimitive
import nyx.sdui.components.base.CAction
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import nyx.sdui.components.base.CStyle
import nyx.sdui.ui.theme.SduiTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Golden screenshot tests: render real SDUI pages offscreen (ImageComposeScene)
 * and compare pixels against the checked-in PNGs - no emulator needed.
 * Text is rendered with Noto Sans bundled in the test resources, so the
 * result does not depend on which fonts the machine (or CI runner) has.
 * Regenerate after intentional visual changes with:
 *   SDUI_UPDATE_GOLDEN=true ./gradlew :shared:desktopTest --tests "*GoldenScreenshot*"
 */
class GoldenScreenshotTest {

    private class NoopActions : ComponentActions {
        override fun onPageDataChanged(id: String, value: String) = Unit
        override fun onAction(action: CAction) = Unit
    }

    private fun widget(type: ComponentType, id: String, data: String, label: String? = null) = Component(
        id = id,
        type = type,
        data = JsonPrimitive(data),
        label = label,
        style = CStyle(corner = 12),
    )

    private fun galleryTree() = Component(
        id = "root",
        type = ComponentType.VERTICAL,
        style = CStyle(spacing = 12),
        children = listOf(
            widget(ComponentType.TEXT, "title", "Component gallery"),
            widget(ComponentType.CHECKBOX, "agree", "true", "I agree"),
            widget(ComponentType.SWITCH, "news", "false", "News"),
            widget(ComponentType.SLIDER, "qty", "0:10:3", "Quantity"),
            widget(ComponentType.PROGRESS, "prog", "0.65"),
            widget(ComponentType.BADGE, "badge", "New"),
            widget(ComponentType.BUTTON, "go", "Continue"),
            widget(ComponentType.CHART, "chart", "Mon=4;Tue=7;Wed=3;Thu=9"),
        ),
    )

    private val pinnedFont = FontFamily(
        Font(File("src/desktopTest/resources/fonts/NotoSans-Regular.ttf"), FontWeight.Normal),
        Font(File("src/desktopTest/resources/fonts/NotoSans-Bold.ttf"), FontWeight.Bold),
    )

    private fun Typography.withFont(family: FontFamily): Typography {
        fun TextStyle.pin() = copy(fontFamily = family)
        return Typography(
            displayLarge = displayLarge.pin(), displayMedium = displayMedium.pin(), displaySmall = displaySmall.pin(),
            headlineLarge = headlineLarge.pin(), headlineMedium = headlineMedium.pin(), headlineSmall = headlineSmall.pin(),
            titleLarge = titleLarge.pin(), titleMedium = titleMedium.pin(), titleSmall = titleSmall.pin(),
            bodyLarge = bodyLarge.pin(), bodyMedium = bodyMedium.pin(), bodySmall = bodySmall.pin(),
            labelLarge = labelLarge.pin(), labelMedium = labelMedium.pin(), labelSmall = labelSmall.pin(),
        )
    }

    private fun renderToImage(): BufferedImage {
        val scene = ImageComposeScene(width = 400, height = 720) {
            SduiTheme(darkTheme = false) {
                MaterialTheme(
                    colorScheme = MaterialTheme.colorScheme,
                    shapes = MaterialTheme.shapes,
                    typography = MaterialTheme.typography.withFont(pinnedFont),
                ) {
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Column(Modifier.fillMaxSize().padding(16.dp)) {
                            ComponentRenderer(galleryTree(), NoopActions())
                        }
                    }
                }
            }
        }
        try {
            // ImageComposeScene renders to a Skia image; encode it as PNG and decode for comparison.
            val encoded = scene.render().encodeToData() ?: error("Skia did not encode the rendered scene")
            return ImageIO.read(java.io.ByteArrayInputStream(encoded.bytes))
        } finally {
            scene.close()
        }
    }

    @Test
    fun galleryGoldenScreenshot() {
        val actual = renderToImage()
        val goldenFile = File("src/desktopTest/resources/golden/gallery.png")
        if (System.getenv("SDUI_UPDATE_GOLDEN") == "true") {
            goldenFile.parentFile.mkdirs()
            ImageIO.write(actual, "png", goldenFile)
            return
        }
        assertTrue(goldenFile.isFile, "Missing golden image ${goldenFile.path} - regenerate with SDUI_UPDATE_GOLDEN=true")
        val expected = ImageIO.read(goldenFile)
        assertTrue(
            expected.width == actual.width && expected.height == actual.height,
            "Golden size ${expected.width}x${expected.height} != rendered ${actual.width}x${actual.height}",
        )
        var differing = 0
        val total = actual.width * actual.height
        for (y in 0 until actual.height) {
            for (x in 0 until actual.width) {
                val a = actual.getRGB(x, y)
                val e = expected.getRGB(x, y)
                val dr = abs(((a shr 16) and 0xFF) - ((e shr 16) and 0xFF))
                val dg = abs(((a shr 8) and 0xFF) - ((e shr 8) and 0xFF))
                val db = abs((a and 0xFF) - (e and 0xFF))
                if (maxOf(dr, dg, db) > 12) differing++
            }
        }
        val ratio = differing.toDouble() / total
        assertTrue(
            ratio < 0.005,
            "Golden screenshot drifted: ${(ratio * 100).format2()}% of pixels differ (>${0.5}%). " +
                "If this is intentional, regenerate with SDUI_UPDATE_GOLDEN=true and commit the new PNG.",
        )
    }

    private fun Double.format2(): String = "%.2f".format(this)
}
