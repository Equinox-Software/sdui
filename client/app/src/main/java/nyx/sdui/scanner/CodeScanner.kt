package nyx.sdui.scanner

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

private data class AnalyzedFrame(
    val barcodes: List<ScannedBarcode>,
    val imageWidth: Int,
    val imageHeight: Int,
)

/**
 * Full-screen code scanner: live camera preview, bounding boxes around detected codes,
 * a torch toggle when the device has a flash, and a cancel button.
 */
@Composable
fun CodeScanner(
    onResult: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hasFlash = remember { context.hasFlashUnit() }
    var torch by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<AnalyzedFrame?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    // No camera hardware or a broken camera service fails here already; that
    // becomes the error state below instead of a crash.
    val controller = remember {
        runCatching {
            LifecycleCameraController(context).apply {
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            }
        }.getOrNull()
    }

    // A camera that is busy, missing or revoked mid-session throws when bound;
    // show that as an in-scanner error instead of taking the whole app down.
    var cameraError by remember {
        mutableStateOf(if (controller == null) "The camera is not available on this device." else null)
    }

    DisposableEffect(controller, lifecycleOwner) {
        val camera = controller ?: return@DisposableEffect onDispose {}
        val bound = runCatching {
            previewView.controller = camera
            camera.bindToLifecycle(lifecycleOwner)
        }
        bound.exceptionOrNull()?.let { error ->
            cameraError = error.message ?: "The camera could not be opened."
        }
        onDispose { if (bound.isSuccess) camera.unbind() }
    }

    DisposableEffect(controller) {
        val camera = controller ?: return@DisposableEffect onDispose {}
        var delivered = false
        runCatching {
            camera.setImageAnalysisAnalyzer(
                ContextCompat.getMainExecutor(context),
                BarcodeAnalyzer { barcodes, imageWidth, imageHeight ->
                    frame = AnalyzedFrame(barcodes, imageWidth, imageHeight)
                    if (!delivered) {
                        barcodes.firstOrNull { it.value.isNotBlank() }?.let {
                            delivered = true
                            onResult(it.value)
                        }
                    }
                },
            )
        }.exceptionOrNull()?.let { error ->
            cameraError = error.message ?: "The camera could not be started."
        }
        onDispose {
            // Best effort: the analyser may already be gone with the camera.
            ignoringFailure { camera.clearImageAnalysisAnalyzer() }
            ignoringFailure { camera.enableTorch(false) }
        }
    }

    LaunchedEffect(torch) {
        controller?.let { camera -> ignoringFailure { camera.enableTorch(torch) } }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (cameraError != null) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("The camera couldn't be opened", color = Color.White, fontSize = 18.sp)
                Text(
                    cameraError ?: "",
                    color = Color.LightGray,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f),
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

                Canvas(Modifier.fillMaxSize()) {
                    frame?.let { analyzed ->
                        analyzed.barcodes.forEach { barcode ->
                            val rect = mapToPreview(
                                barcode.box,
                                analyzed.imageWidth,
                                analyzed.imageHeight,
                                size.width,
                                size.height,
                            )
                            if (rect.width > 0 && rect.height > 0) {
                                drawRoundRect(
                                    color = Color(0xFF7CFC00),
                                    topLeft = Offset(rect.left, rect.top),
                                    size = Size(rect.width, rect.height),
                                    cornerRadius = CornerRadius(16f),
                                    style = Stroke(width = 6f),
                                )
                            }
                        }
                    }
                }
            }

            Text(
                "Hold a QR or barcode in front of the camera",
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp),
            )
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasFlash && cameraError == null) {
                Button(
                    onClick = { torch = !torch },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (torch) Color(0xFFFFC107) else Color.DarkGray,
                    ),
                ) {
                    Text(if (torch) "Flash on" else "Flash off", color = Color.White)
                }
            }
            Button(onClick = onCancel, colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)) {
                Text("Cancel", color = Color.White)
            }
        }
    }
}

private fun Context.hasFlashUnit(): Boolean = runCatching {
    val cameraManager = getSystemService(CameraManager::class.java)
    cameraManager.cameraIdList.any { id ->
        cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }
}.getOrDefault(false)

/** Runs [block] and swallows failures - used for camera cleanup that must never crash the preview. */
private inline fun ignoringFailure(block: () -> Unit) {
    try {
        block()
    } catch (_: Exception) {
    }
}
