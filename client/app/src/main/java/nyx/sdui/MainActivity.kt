package nyx.sdui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.CompletableDeferred
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.hardware.QrScanner
import nyx.sdui.hardware.engines.BluetoothEngine
import nyx.sdui.hardware.engines.CameraEngine
import nyx.sdui.hardware.engines.LocationEngine
import nyx.sdui.hardware.engines.NfcEngine
import nyx.sdui.hardware.engines.PaymentEngine
import nyx.sdui.hardware.engines.PaymentLauncher
import nyx.sdui.hardware.engines.PaymentOutcome
import nyx.sdui.hardware.engines.PaymentRequest
import nyx.sdui.hardware.engines.VrPaymeContract
import nyx.sdui.hardware.engines.VrPaymeGateway
import nyx.sdui.hardware.engines.ZebraScannerEngine
import nyx.sdui.ui.theme.SduiTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private var photoResult: CompletableDeferred<String?>? = null
    private var paymentResult: CompletableDeferred<PaymentOutcome>? = null
    private var qrResult: CompletableDeferred<String?>? = null

    private val scanQr = registerForActivityResult(ScanContract()) { result ->
        val pending = qrResult
        qrResult = null
        pending?.complete(result.contents)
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
                ZebraScannerEngine(this),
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
        MainViewModel.factory(services.repository, services.capabilities, services.serverSettings)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { }
            LaunchedEffect(Unit) {
                permissionLauncher.launch(runtimePermissions())
            }

            SduiTheme {
                SduiApp(
                    viewModel = viewModel,
                    notify = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
                    qrScanner = QrScanner { scanQrCode() },
                )
            }
        }
    }

    private fun saveCapture(bitmap: Bitmap): String {
        val file = File(cacheDir, "capture-${System.currentTimeMillis()}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.absolutePath
    }

    private suspend fun capturePhoto(): String? {
        check(photoResult == null) { "A camera capture is already running" }
        val result = CompletableDeferred<String?>()
        photoResult = result
        takePicture.launch(null)
        return result.await()
    }

    private suspend fun scanQrCode(): String? {
        check(qrResult == null) { "A QR scan is already running" }
        val result = CompletableDeferred<String?>()
        qrResult = result
        scanQr.launch(
            ScanOptions()
                .setPrompt("Scan the server URL QR code")
                .setBeepEnabled(false),
        )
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
        add(Manifest.permission.CAMERA)
    }.toTypedArray()
}
