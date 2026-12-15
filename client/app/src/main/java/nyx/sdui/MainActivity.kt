package nyx.sdui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.CompletableDeferred
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.hardware.QrScanner
import nyx.sdui.model.DisplayMode
import nyx.sdui.hardware.engines.BluetoothEngine
import nyx.sdui.hardware.engines.CameraEngine
import nyx.sdui.hardware.engines.CameraScannerEngine
import nyx.sdui.hardware.engines.CompositeCapabilityEngine
import nyx.sdui.hardware.engines.LocationEngine
import nyx.sdui.hardware.engines.NfcEngine
import nyx.sdui.hardware.engines.PaymentEngine
import nyx.sdui.hardware.engines.PaymentLauncher
import nyx.sdui.hardware.engines.PaymentOutcome
import nyx.sdui.hardware.engines.PaymentRequest
import nyx.sdui.hardware.engines.VrPaymeContract
import nyx.sdui.hardware.engines.VrPaymeGateway
import nyx.sdui.hardware.engines.WedgeScannerEngine
import nyx.sdui.hardware.engines.ZebraScannerEngine
import nyx.sdui.scanner.CodeScanner
import java.io.File

class MainActivity : ComponentActivity() {

    private var photoResult: CompletableDeferred<String?>? = null
    private var paymentResult: CompletableDeferred<PaymentOutcome>? = null
    private var scanResult: CompletableDeferred<String?>? = null
    private var showScanner by mutableStateOf(false)
    private var cameraPermissionRequest: CompletableDeferred<Boolean>? = null

    private val cameraPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraPermissionRequest?.complete(granted)
        cameraPermissionRequest = null
    }

    private val takePicture: ActivityResultLauncher<Void?> =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
            val pending = photoResult
            photoResult = null
            pending?.complete(bitmap?.let(::saveCapture))
        }

    private val runPayment = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = paymentResult
        paymentResult = null
        val outcome = when (result.resultCode) {
            Activity.RESULT_OK ->
                PaymentOutcome.Approved(result.data?.getStringExtra(VrPaymeContract.EXTRA_RESULT_REFERENCE))
            Activity.RESULT_CANCELED -> PaymentOutcome.Cancelled
            else -> PaymentOutcome.Declined(
                result.data?.getStringExtra(VrPaymeContract.EXTRA_RESULT_REASON) ?: "unknown reason",
            )
        }
        pending?.complete(outcome)
    }

    /** Keyboard-wedge scanners (Honeywell guns, generic HID/BT scanners) type the code + Enter. */
    private val wedgeScanner = WedgeScannerEngine(
        hasHardwareScanner = { resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS },
    )

    private val capabilityManager: CapabilityManager by lazy {
        CapabilityManager(
            listOf(
                NfcEngine(this),
                BluetoothEngine(this),
                LocationEngine(this),
                CameraEngine(
                    hasCamera = { packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) },
                    capturePhoto = ::capturePhoto,
                ),
                CompositeCapabilityEngine(
                    listOf(
                        ZebraScannerEngine(this),
                        wedgeScanner,
                        CameraScannerEngine { scanCode() },
                    ),
                ),
                PaymentEngine(
                    gateway = VrPaymeGateway(
                        context = this,
                        launcher = PaymentLauncher { request -> launchPayment(request) },
                    ),
                ),
            ),
        )
    }

    private val services: AppServices by lazy {
        androidAppServices(applicationContext, capabilityManager)
    }

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(
            services.repository,
            services.capabilities,
            services.serverSettings,
            services.logExporter,
            services.fileSaver,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            // The server theme decides the presentation: "fullscreen" hides the
            // system bars (swipe to reveal), everything else keeps them.
            val serverTheme by viewModel.theme.collectAsStateWithLifecycle()
            LaunchedEffect(serverTheme?.displayMode) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                if (DisplayMode.from(serverTheme?.displayMode).hidesSystemBars) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            val focusRequester = remember { FocusRequester() }
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { results ->
                val denied = results.keys.filter { key -> results[key] == false }
                if (denied.isNotEmpty()) {
                    Toast.makeText(
                        context,
                        "Some permissions were denied. The app needs them for location and Bluetooth. Please enable them in the system settings.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }

            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                permissionLauncher.launch(runtimePermissions())
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event -> wedgeScanner.onKeyEvent(event.nativeKeyEvent) },
            ) {
                SduiApp(
                    viewModel = viewModel,
                    notify = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
                    qrScanner = QrScanner { scanCode() },
                )

                if (showScanner) {
                    CodeScanner(
                        onResult = { value -> scanResult?.complete(value) },
                        onCancel = { scanResult?.complete(null) },
                    )
                }
            }
        }
    }

    private suspend fun awaitCameraPermission(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            return true
        }
        val result = CompletableDeferred<Boolean>()
        cameraPermissionRequest = result
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        return result.await()
    }

    private suspend fun scanCode(): String? {
        check(scanResult == null) { "A scan is already running" }
        val cameraGranted = awaitCameraPermission()
        if (!cameraGranted) {
            Toast.makeText(this, "The camera permission is required to scan. Please enable it in the system settings.", Toast.LENGTH_LONG).show()
            return null
        }
        val result = CompletableDeferred<String?>()
        scanResult = result
        showScanner = true
        return try {
            result.await()
        } finally {
            showScanner = false
            scanResult = null
        }
    }

    private fun saveCapture(bitmap: Bitmap): String {
        val file = File(cacheDir, "capture-${System.currentTimeMillis()}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.absolutePath
    }

    private suspend fun capturePhoto(): String? {
        check(photoResult == null) { "A camera capture is already running" }
        if (!awaitCameraPermission()) {
            Toast.makeText(this, "The camera permission is required to take photos. Please enable it in the system settings.", Toast.LENGTH_LONG).show()
            return null
        }
        val result = CompletableDeferred<String?>()
        photoResult = result
        takePicture.launch(null)
        return result.await()
    }

    private suspend fun launchPayment(request: PaymentRequest): PaymentOutcome {
        check(paymentResult == null) { "A payment is already running" }
        val result = CompletableDeferred<PaymentOutcome>()
        paymentResult = result
        runPayment.launch(VrPaymeContract.paymentIntent(request))
        return result.await()
    }

    private fun runtimePermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        // CAMERA is not asked up front: scanning and photo capture request it
        // the moment they need it (see awaitCameraPermission).
    }.toTypedArray()
}
