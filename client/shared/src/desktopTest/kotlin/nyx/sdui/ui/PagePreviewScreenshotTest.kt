package nyx.sdui.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonNull
import nyx.sdui.components.base.CAction
import nyx.sdui.components.base.Component
import nyx.sdui.network.sduiJson
import nyx.sdui.screens.PageTopBar
import nyx.sdui.ui.theme.SduiTheme
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Deterministic offscreen previews for real server page JSONs.
 *
 * Gated by SDUI_PREVIEW_INPUT (directory of <name>.json page responses) and
 * SDUI_PREVIEW_OUTPUT (PNG output directory); normal test runs skip it.
 * Optional SDUI_PREVIEW_SIZES comma-separated WIDTHxHEIGHT list.
 * Use scripts/preview-ui.py to fetch pages and run this test.
 */
class PagePreviewScreenshotTest {

    private class NoopActions : ComponentActions {
        override fun onPageDataChanged(id: String, value: String) = Unit
        override fun onAction(action: CAction) = Unit
        override fun pageValue(key: String): String? = null
    }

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

    private fun render(component: Component, width: Int, height: Int, canGoBack: Boolean): java.awt.image.BufferedImage {
        val scene = ImageComposeScene(width = width, height = height) {
            SduiTheme(darkTheme = false) {
                MaterialTheme(
                    colorScheme = MaterialTheme.colorScheme,
                    shapes = MaterialTheme.shapes,
                    typography = MaterialTheme.typography.withFont(pinnedFont),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Column(Modifier.fillMaxSize()) {
                            PageTopBar(
                                title = component.title,
                                canGoBack = canGoBack,
                                onBack = {},
                                onSettings = {},
                            )
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                Column(Modifier.widthIn(max = 1200.dp).fillMaxHeight()) {
                                    ComponentRenderer(component, NoopActions())
                                }
                            }
                        }
                    }
                }
            }
        }
        try {
            val encoded = scene.render().encodeToData() ?: error("Skia did not encode the rendered scene")
            return ImageIO.read(java.io.ByteArrayInputStream(encoded.bytes))
        } finally {
            scene.close()
        }
    }

    @Test
    fun renderServerPagePreviews() {
        val inputDir = System.getenv("SDUI_PREVIEW_INPUT")?.takeIf { it.isNotBlank() }?.let(::File) ?: return
        val outputDir = System.getenv("SDUI_PREVIEW_OUTPUT")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(inputDir.parentFile, "screens")
        val sizes = (System.getenv("SDUI_PREVIEW_SIZES") ?: "390x1600,1280x1000")
            .split(',')
            .mapNotNull { spec ->
                val parts = spec.trim().lowercase().split('x')
                val w = parts.getOrNull(0)?.toIntOrNull()
                val h = parts.getOrNull(1)?.toIntOrNull()
                if (w != null && h != null && w > 0 && h > 0) w to h else null
            }
        if (sizes.isEmpty()) return
        outputDir.mkdirs()
        val files = inputDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.sortedBy { it.name } ?: return
        for (file in files) {
            val name = file.nameWithoutExtension
            val component = runCatching {
                sduiJson.decodeFromString(Component.serializer(), file.readText())
            }.getOrElse { error ->
                System.err.println("skip $name: cannot decode page JSON: ${error.message}")
                continue
            }
            for ((width, height) in sizes) {
                val image = render(component, width, height, canGoBack = name != "index")
                val target = File(outputDir, "$name-${width}x$height.png")
                ImageIO.write(image, "png", target)
            }
        }
    }
}
