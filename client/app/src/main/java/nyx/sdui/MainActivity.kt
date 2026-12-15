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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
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

    /** One permission dialog at a time; callers queue on the mutex. */
    private val permissionMutex = Mutex()
    private var permissionRequest: CompletableDeferred<Boolean>? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        permissionRequest?.complete(results.values.all { it })
        permissionRequest = null
    }

    private val takePicture: ActivityResultLauncher<Void?> =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
            val pending = photoResult
            photoResult = null
            val path = runCatching { bitmap?.let(::saveCapture) }
                .onFailure { reportProblem("The photo was taken but could not be saved.", it) }
                .getOrNull()
            pending?.complete(path)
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
                // Location and Bluetooth ask for their runtime permission the
                // moment the action needs it, not only at app start.
                BluetoothEngine(this, ensurePermissions = ::ensurePermissionList),
                LocationEngine(this, ensurePermissions = ::ensurePermissionList),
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

            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                if (!ensurePermissions(*runtimePermissions())) {
                    viewModel.showNotice(
                        "Some permissions were denied. Location and Bluetooth need them; you can enable them in the system settings.",
                    )
                }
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

    /**
     * Asks for the given runtime permissions right now - only the ones still
     * missing - and suspends until the user answered. Used for the start-up ask
     * and whenever a capability needs a permission mid-action (camera, location,
     * Bluetooth). Returns false when they were denied or the dialog could not
     * be shown; callers turn that into a readable error instead of crashing.
     */
    private suspend fun ensurePermissions(vararg permissions: String): Boolean {
        fun missing() = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing().isEmpty()) return true
        return permissionMutex.withLock {
            // Another action may have asked while this one waited for the lock.
            val stillMissing = missing()
            if (stillMissing.isEmpty()) return@withLock true
            val request = CompletableDeferred<Boolean>()
            permissionRequest = request
            val launched = runCatching {
                permissionLauncher.launch(stillMissing.toTypedArray())
            }.isSuccess
            if (!launched) {
                permissionRequest = null
                return@withLock false
            }
            // Bounded: a recreation while the dialog is open would otherwise
            // leave this waiting forever.
            val granted = withTimeoutOrNull(PERMISSION_TIMEOUT_MS) { request.await() }
            if (granted == null) permissionRequest = null
            granted ?: false
        }
    }

    /** Adapter for engines that ask for a list of permissions. */
    private suspend fun ensurePermissionList(permissions: List<String>): Boolean =
        ensurePermissions(*permissions.toTypedArray())

    /** Shows a problem in a small dialog instead of crashing or a toast that disappears. */
    private fun reportProblem(message: String, cause: Throwable? = null) {
        cause?.let { nyx.sdui.logging.AppLog.log("$message (${it::class.simpleName}: ${it.message})") }
        viewModel.showNotice(message)
    }

    private suspend fun scanCode(): String? {
        if (scanResult != null) {
            reportProblem("A scan is already running. Please finish it first.")
            return null
        }
        if (!ensurePermissions(Manifest.permission.CAMERA)) {
            reportProblem("The camera permission is required to scan. You can enable it in the system settings.")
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
        if (photoResult != null) {
            reportProblem("A photo is already being taken. Please finish it first.")
            return null
        }
        if (!ensurePermissions(Manifest.permission.CAMERA)) {
            reportProblem("The camera permission is required to take photos. You can enable it in the system settings.")
            return null
        }
        val result = CompletableDeferred<String?>()
        photoResult = result
        val launched = runCatching { takePicture.launch(null) }
        if (launched.isFailure) {
            photoResult = null
            reportProblem("No camera app is available to take a photo.", launched.exceptionOrNull())
            return null
        }
        return result.await()
    }

    private suspend fun launchPayment(request: PaymentRequest): PaymentOutcome {
        if (paymentResult != null) {
            reportProblem("A payment is already running. Please finish it first.")
            return PaymentOutcome.Cancelled
        }
        val result = CompletableDeferred<PaymentOutcome>()
        paymentResult = result
        val launched = runCatching { runPayment.launch(VrPaymeContract.paymentIntent(request)) }
        if (launched.isFailure) {
            paymentResult = null
            reportProblem("No payment app is available on this device.", launched.exceptionOrNull())
            return PaymentOutcome.Cancelled
        }
        return result.await()
    }

    private fun runtimePermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        // CAMERA is not asked up front: scanning and photo capture request it
        // the moment they need it (see ensurePermissions).
    }.toTypedArray()

    private companion object {
        const val PERMISSION_TIMEOUT_MS = 120_000L
    }
}
