package nyx.sdui.scanner

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage

data class ScannedBarcode(
    val value: String,
    val format: Int,
    val box: OverlayRect,
)

/** CameraX analyzer that detects barcodes with ML Kit and reports their bounding boxes. */
class BarcodeAnalyzer(
    private val onBarcodes: (barcodes: List<ScannedBarcode>, imageWidth: Int, imageHeight: Int) -> Unit,
) : ImageAnalysis.Analyzer {

    private val scanner: BarcodeScanner = BarcodeScanning.getClient()

    override fun analyze(image: ImageProxy) {
        // A frame that cannot be processed (closed camera, bad buffer, ML Kit
        // failure) is dropped - the analyzer must never throw, or the camera
        // pipeline stops delivering frames for good.
        val task = runCatching {
            val mediaImage = image.image ?: return@runCatching null
            val rotation = image.imageInfo.rotationDegrees
            // ML Kit reports boxes on the upright image, so swap dimensions for 90/270.
            val uprightWidth = if (rotation == 90 || rotation == 270) image.height else image.width
            val uprightHeight = if (rotation == 90 || rotation == 270) image.width else image.height
            scanner.process(InputImage.fromMediaImage(mediaImage, rotation))
                .also { pending ->
                    pending.addOnSuccessListener { barcodes ->
                        onBarcodes(
                            barcodes.map { barcode ->
                                val bounds = barcode.boundingBox
                                ScannedBarcode(
                                    value = barcode.rawValue.orEmpty(),
                                    format = barcode.format,
                                    box = if (bounds != null) {
                                        OverlayRect(
                                            bounds.left.toFloat(),
                                            bounds.top.toFloat(),
                                            bounds.right.toFloat(),
                                            bounds.bottom.toFloat(),
                                        )
                                    } else {
                                        OverlayRect(0f, 0f, 0f, 0f)
                                    },
                                )
                            },
                            uprightWidth,
                            uprightHeight,
                        )
                    }
                }
        }.getOrNull()

        if (task == null) {
            image.close()
        } else {
            task.addOnCompleteListener { image.close() }
        }
    }
}
