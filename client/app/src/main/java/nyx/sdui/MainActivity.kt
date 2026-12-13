package nyx.sdui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CompletableDeferred
import nyx.sdui.components.base.CAction
import nyx.sdui.hardware.CapabilityManager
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
import nyx.sdui.network.EncryptedCredentialsStore
import nyx.sdui.network.EncryptedServerSettingsStore
import nyx.sdui.network.HttpSduiRepository
import nyx.sdui.network.createHttpClient
import nyx.sdui.screens.ErrorScreen
import nyx.sdui.screens.LoadingScreen
import nyx.sdui.screens.ServerSelectionScreen
import nyx.sdui.screens.SignInScreen
import nyx.sdui.ui.ComponentActions
import nyx.sdui.ui.ComponentRenderer
import nyx.sdui.ui.theme.SduiTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private var photoResult: CompletableDeferred<String?>? = null
    private var paymentResult: CompletableDeferred<PaymentOutcome>? = null

    private val runPayment = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = paymentResult
        paymentResult = null
        val outcome = when (result.resultCode) {
            android.app.Activity.RESULT_OK ->
                PaymentOutcome.Approved(result.data?.getStringExtra(VrPaymeContract.EXTRA_RESULT_REFERENCE))
            android.app.Activity.RESULT_CANCELED -> PaymentOutcome.Cancelled
            else -> PaymentOutcome.Declined(
                result.data?.getStringExtra(VrPaymeContract.EXTRA_RESULT_REASON) ?: "unknown reason",
            )
        }
        pending?.complete(outcome)
    }

    private val takePicture: ActivityResultLauncher<Void?> =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
            val pending = photoResult
            photoResult = null
            pending?.complete(bitmap?.let(::saveCapture))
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

    private val serverSettings: EncryptedServerSettingsStore by lazy {
        EncryptedServerSettingsStore(applicationContext)
    }

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(
            HttpSduiRepository(
                client = createHttpClient(),
                credentials = EncryptedCredentialsStore(applicationContext),
                serverSettings = serverSettings,
            ),
            capabilityManager,
            serverSettings,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SduiTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current

                LaunchedEffect(Unit) {
                    viewModel.events.collect { event ->
                        when (event) {
                            is UiEvent.CapabilityFinished -> Toast.makeText(
                                context,
                                "${event.request.capability}: ${event.result.toPageValue()}",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { }
                LaunchedEffect(Unit) {
                    permissionLauncher.launch(runtimePermissions())
                }

                SduiApp(state = state, viewModel = viewModel)
            }
        }
    }

    private fun saveCapture(bitmap: Bitmap): String {
        val file = File(cacheDir, "capture-${System.currentTimeMillis()}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.absolutePath
    }

    private suspend fun launchPayment(request: PaymentRequest): PaymentOutcome {
        check(paymentResult == null) { "A payment is already running" }
        val result = CompletableDeferred<PaymentOutcome>()
        paymentResult = result
        runPayment.launch(VrPaymeContract.paymentIntent(request))
        return result.await()
    }

    private suspend fun capturePhoto(): String? {
        check(photoResult == null) { "A camera capture is already running" }
        val result = CompletableDeferred<String?>()
        photoResult = result
        takePicture.launch(null)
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

@Composable
private fun SduiApp(state: UiState, viewModel: MainViewModel) {
    val context = LocalContext.current

    when (val current = state) {
        UiState.Loading -> LoadingScreen()

        is UiState.ServerSelection -> ServerSelectionScreen(
            state = current,
            onUrlChange = viewModel::selectServerUrl,
            onAutoConnectChange = viewModel::setAutoConnect,
            onConnect = viewModel::connect,
        )

        is UiState.SignIn -> SignInScreen(
            state = current,
            onSignIn = viewModel::signIn,
        )

        is UiState.Content -> {
            BackHandler(enabled = current.backStack.isNotEmpty()) {
                viewModel.navigateBack()
            }
            val actions = object : ComponentActions {
                override fun onPageDataChanged(id: String, value: String) = viewModel.onPageDataChanged(id, value)

                override fun pageValue(key: String): String? = viewModel.pageData[key]?.toString()

                override fun onAction(action: CAction) {
                    action.request?.let(viewModel::executeCapability)
                    action.click?.let { message ->
                        Toast.makeText(context, "Click --- $message", Toast.LENGTH_LONG).show()
                    }
                    action.navigate?.let { route ->
                        viewModel.navigate(route, action.keys)
                    }
                }
            }

            when {
                current.error != null -> ErrorScreen(
                    errorTitle = "Loading page ${current.currentRoute} failed.",
                    errorMessage = current.error,
                    onRetry = viewModel::retry,
                )

                current.page != null -> ComponentRenderer(
                    component = current.page,
                    actions = actions,
                )

                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        is UiState.Error -> ErrorScreen(
            errorTitle = current.title,
            errorMessage = current.message,
            onChangeServer = viewModel::changeServer,
        )
    }
}
