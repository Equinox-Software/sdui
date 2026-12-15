package nyx.sdui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.reflect.KClass
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import nyx.sdui.logging.AppLog
import nyx.sdui.logging.LogExporter
import nyx.sdui.model.ServerTheme
import nyx.sdui.model.UserLogin
import nyx.sdui.network.AuthResult
import nyx.sdui.network.DEFAULT_SERVER_URL
import nyx.sdui.network.FileSaver
import nyx.sdui.network.InMemoryServerSettingsStore
import nyx.sdui.network.SduiRequestException
import nyx.sdui.network.SduiRepository
import nyx.sdui.network.ServerSettingsStore
import nyx.sdui.network.normalizeServerUrl
import nyx.sdui.state.PageCache
import nyx.sdui.state.PageDataStore
import nyx.sdui.ui.ViewportBucket
import nyx.sdui.util.WRONG_MAIL
import nyx.sdui.util.WRONG_PASSWORD

sealed interface UiEvent {
    data class CapabilityFinished(val request: CapabilityRequest, val result: CapabilityResult) : UiEvent
    data class DownloadFinished(val message: String) : UiEvent
}

class MainViewModel(
    private val repository: SduiRepository,
    private val capabilities: CapabilityManager = CapabilityManager(),
    private val serverSettings: ServerSettingsStore = InMemoryServerSettingsStore(),
    private val logExporter: LogExporter = LogExporter { "Log export is not available on this platform." },
    private val fileSaver: FileSaver = FileSaver { fileName, _, _ -> "Saving $fileName is not supported on this platform." },
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _events.receiveAsFlow()

    private val _language = MutableStateFlow(serverSettings.current.language)
    val language: StateFlow<String?> = _language.asStateFlow()

    private val _exportStatus = MutableStateFlow<String?>(null)
    val exportStatus: StateFlow<String?> = _exportStatus.asStateFlow()

    /**
     * Short id of this app run, shown in error dialogs and log exports so a
     * problem that never reached the server can still be traced.
     */
    val sessionId: String = newSessionId()

    private val _notice = MutableStateFlow<AppNotice?>(null)

    /** The problem dialog currently shown, if any. */
    val notice: StateFlow<AppNotice?> = _notice.asStateFlow()

    /** Shows a problem in a small dialog. Safe to call from any main-thread callback. */
    fun showNotice(message: String, requestId: String? = null, sessionId: String? = null) {
        AppLog.log("Problem shown to the user: $message")
        _notice.value = AppNotice(message, requestId, sessionId ?: this.sessionId)
    }

    fun dismissNotice() {
        _notice.value = null
    }

    /** Theme of the connected server (read by the server at start), null until fetched. */
    private val _theme = MutableStateFlow<ServerTheme?>(null)
    val theme: StateFlow<ServerTheme?> = _theme.asStateFlow()

    /** Appearance preference: "dark", "light", or null = follow the system. */
    private val _darkMode = MutableStateFlow(serverSettings.current.darkMode)
    val darkMode: StateFlow<String?> = _darkMode.asStateFlow()

    val username: String? get() = repository.getUserLogin()?.username

    /** Values entered in edit-text components and capability results, keyed by component id. */
    val pageData = PageDataStore()

    private var keys: List<String>? = null

    /** Size class last reported by the UI; requests carry it so the server can adapt. */
    private var viewportBucket: ViewportBucket = ViewportBucket.COMPACT

    private var contentJob: Job? = null
    private var slowJob: Job? = null
    private var themeJob: Job? = null
    private var liveJob: Job? = null
    private var refreshJob: Job? = null

    /** Last successfully loaded page per route, for the offline cache (see cacheSeconds). */
    private val pageCache = PageCache()

    init {
        val settings = serverSettings.current
        if (settings.serverUrl != null) fetchTheme()
        if (settings.autoConnect && settings.serverUrl != null) {
            startLogin()
        } else {
            _uiState.value = UiState.ServerSelection(
                // Prefill with the demo server so a first start can connect in
                // one tap instead of staring at an empty field.
                url = settings.serverUrl ?: settings.history.firstOrNull() ?: DEFAULT_SERVER_URL,
                history = settings.history,
                autoConnect = settings.autoConnect,
            )
        }
    }

    // --- server selection ---

    fun selectServerUrl(url: String) {
        _uiState.update { current ->
            (current as? UiState.ServerSelection)?.copy(url = url, invalidUrl = false) ?: current
        }
    }

    fun setAutoConnect(enabled: Boolean) {
        _uiState.update { current ->
            (current as? UiState.ServerSelection)?.copy(autoConnect = enabled) ?: current
        }
    }

    fun connect() {
        val selection = _uiState.value as? UiState.ServerSelection ?: return
        val normalized = normalizeServerUrl(selection.url)
        if (normalized == null) {
            _uiState.value = selection.copy(invalidUrl = true)
            return
        }
        serverSettings.connect(normalized, selection.autoConnect)
        fetchTheme()
        startLogin()
    }

    /** Leaves the error/sign-in flow and shows the server selection again. */
    fun changeServer() {
        val settings = serverSettings.current
        _uiState.value = UiState.ServerSelection(
            url = settings.serverUrl ?: settings.history.firstOrNull() ?: DEFAULT_SERVER_URL,
            history = settings.history,
            autoConnect = settings.autoConnect,
        )
    }

    // --- settings ---

    fun setLanguage(languageTag: String?) {
        serverSettings.setLanguage(languageTag)
        _language.value = languageTag
    }

    /** Applies immediately and persists for the next start. Unknown values mean "system". */
    fun setDarkMode(darkMode: String?) {
        val normalized = darkMode?.takeIf { it == "dark" || it == "light" }
        serverSettings.setDarkMode(normalized)
        _darkMode.value = normalized
    }

    /** Fetches the connected server's theme; failures simply keep the built-in colors. */
    private fun fetchTheme() {
        themeJob?.cancel()
        themeJob = viewModelScope.launch {
            repository.getTheme()?.let { theme -> _theme.value = theme }
        }
    }

    fun logout() {
        repository.logout()
        pageCache.clear()
        refreshJob?.cancel()
        _uiState.value = UiState.SignIn()
    }

    fun exportLogs() {
        viewModelScope.launch {
            _exportStatus.value = logExporter.export(AppLog.asText())
        }
    }

    private val _errorReportStatus = MutableStateFlow<String?>(null)

    /** Outcome of the last error report export, shown on the error screen. */
    val errorReportStatus: StateFlow<String?> = _errorReportStatus.asStateFlow()

    /**
     * Saves an error report (what failed, the request id, server and the app
     * log) as a text file to Downloads, so it can be sent to support.
     */
    fun exportErrorReport(title: String, message: String, requestId: String?) {
        viewModelScope.launch {
            val now = nowMillis()
            val report = buildString {
                appendLine("SDUI error report")
                appendLine("Time (UTC): ${kotlin.time.Instant.fromEpochMilliseconds(now)}")
                appendLine("Server: ${serverSettings.current.serverUrl ?: "-"}")
                appendLine("Client API: ${SduiVersion.CLIENT_API}")
                appendLine("Session ID: $sessionId")
                appendLine("Request ID: ${requestId ?: "-"}")
                appendLine("Error: $title")
                appendLine("Message: $message")
                appendLine()
                appendLine("--- App log ---")
                append(AppLog.asText())
            }
            _errorReportStatus.value = runCatching {
                fileSaver.save("sdui-error-$now.txt", "text/plain", report.encodeToByteArray())
            }.getOrElse { "Could not save the error report: ${it.message}" }
        }
    }

    // --- login ---

    private fun startLogin() {
        val savedLogin = repository.getUserLogin()
        if (savedLogin != null && isStoredTokenExpired()) {
            // The server said this session is over: drop it locally and ask for sign-in again
            // (username prefilled, credentials themselves stay saved for convenience).
            repository.clearToken()
            _uiState.value = UiState.SignIn(username = savedLogin.username)
        } else if (savedLogin != null) {
            authenticate { repository.logIn(savedLogin) }
        } else {
            _uiState.value = UiState.SignIn()
        }
    }

    private fun isStoredTokenExpired(): Boolean {
        val expiry = repository.tokenExpiry() ?: return false
        return expiry > 0L && nowMillis() >= expiry
    }

    /** Ends the session after a 401: token gone, back to sign-in with the username kept. */
    private fun expireSession() {
        repository.clearToken()
        pageCache.clear()
        refreshJob?.cancel()
        stopLive()
        _uiState.value = UiState.SignIn(username = repository.getUserLogin()?.username.orEmpty())
    }

    fun signIn(username: String, password: String) {
        _uiState.update { current ->
            (current as? UiState.SignIn)?.copy(
                username = username,
                password = password,
                usernameError = false,
                passwordError = false,
                submitting = true,
            ) ?: current
        }
        authenticate { repository.signUp(UserLogin(username, password)) }
    }

    private fun authenticate(request: suspend () -> AuthResult) {
        viewModelScope.launch {
            // Whatever happens, the user must leave the loading state: a request
            // that throws (not just returns Failure) would otherwise spin forever.
            val outcome = try {
                request()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AuthResult.Failure(e)
            }
            when (val result = outcome) {
                is AuthResult.Success -> {
                    repository.saveToken(result.response.token)
                    repository.saveTokenValidity(result.response.validUntil)
                    val routes = result.response.routes
                    val startRoute = routes.firstOrNull()
                    _uiState.value = UiState.Content(
                        routes = routes,
                        currentRoute = startRoute.orEmpty(),
                        loading = startRoute != null,
                    )
                    startRoute?.let(::loadRoute)
                }

                is AuthResult.Rejected -> {
                    val signIn = (_uiState.value as? UiState.SignIn) ?: UiState.SignIn()
                    _uiState.value = signIn.copy(
                        usernameError = result.error.errorCode == WRONG_MAIL,
                        passwordError = result.error.errorCode == WRONG_PASSWORD,
                        submitting = false,
                    )
                }

                is AuthResult.Failure -> {
                    _uiState.value = UiState.Error(
                        title = "We couldn't sign you in",
                        message = result.cause.toFriendlyMessage(),
                        requestId = result.cause.requestIdOrNull(),
                    )
                }
            }
        }
    }

    // --- content ---

    fun navigate(route: String, keys: List<String>? = null, payload: Map<String, JsonElement> = emptyMap()) {
        val content = _uiState.value as? UiState.Content ?: return
        this.keys = keys ?: this.keys
        // Switching a tab/filter of the same page replaces it in place: Back
        // then leaves the page instead of walking through every tab visited.
        if (route != content.currentRoute) {
            _uiState.value = content.copy(backStack = content.backStack + content.currentRoute)
        }
        loadRoute(route, payload)
    }

    fun navigateBack() {
        val content = _uiState.value as? UiState.Content ?: return
        val previous = content.backStack.lastOrNull() ?: return
        _uiState.value = content.copy(backStack = content.backStack.dropLast(1))
        loadRoute(previous)
    }

    fun retry() {
        _errorReportStatus.value = null
        val content = _uiState.value as? UiState.Content ?: return
        loadRoute(content.currentRoute)
    }

    /**
     * Reports the window size class the app is currently drawn at. The value
     * goes out on every content request (X-SDUI-Viewport); when the class
     * changes while a page is shown (rotation, window resize, fold/unfold),
     * the page silently reloads so server-side layouts can adapt - grid
     * density needs no reload, the client reflows it locally.
     */
    fun setViewport(bucket: ViewportBucket) {
        repository.setViewport(bucket.wireValue)
        if (bucket == viewportBucket) return
        viewportBucket = bucket
        val content = _uiState.value as? UiState.Content ?: return
        if (content.page != null) loadRoute(content.currentRoute, silent = true)
    }

    fun onPageDataChanged(id: String, value: String) {
        pageData.put(id, value)
    }

    /**
     * Loads one island's content for [route], carrying the current page data
     * like a normal content request. Returns null when it can't be loaded, so
     * the island can offer a retry instead of breaking the page.
     */
    suspend fun loadIsland(route: String): nyx.sdui.components.base.Component? {
        if (route.isBlank()) return null
        return runCatching { repository.getContent(route.trimStart('/'), selectedPageData()) }
            .onFailure { error ->
                AppLog.log("Loading island $route failed: ${error.message}")
                if ((error as? SduiRequestException)?.statusCode == 401) expireSession()
            }
            .getOrNull()
    }

    /** Fetches a file from the server and saves it on the device. */
    fun download(route: String, keys: List<String>? = null) {
        val data = pageData.snapshot(keys?.toSet())
        viewModelScope.launch {
            runCatching {
                val file = repository.download(route, data)
                fileSaver.save(file.fileName, file.mimeType, file.bytes)
            }.onSuccess { saved ->
                _events.send(UiEvent.DownloadFinished(saved))
            }.onFailure { error ->
                AppLog.log("Download failed: ${error.message}")
                showNotice(
                    message = "Sorry, the download didn't work. Please check your connection and try again.",
                    requestId = error.requestIdOrNull(),
                )
            }
        }
    }

    /**
     * Executes a capability the server asked for and stores the result for the
     * next request. Anything the engine throws (a missing permission, a camera
     * that is already in use, a broken device service) becomes a failure the UI
     * shows as a dialog - it never takes the app down.
     */
    fun executeCapability(request: CapabilityRequest) {
        viewModelScope.launch {
            val result = try {
                capabilities.execute(request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLog.log("Capability ${request.capability} crashed: $e")
                CapabilityResult.Failure(e.message ?: "The action could not be completed")
            }
            pageData.put(request.storageKey, result.toPageValue())
            if (result is CapabilityResult.Failure || result is CapabilityResult.Unsupported) {
                val reason = when (result) {
                    is CapabilityResult.Failure -> result.reason
                    is CapabilityResult.Unsupported -> result.reason
                    else -> ""
                }
                showNotice(reason.ifBlank { "That didn't work just now. Please try again." })
            }
            _events.send(UiEvent.CapabilityFinished(request, result))
        }
    }

    /**
     * Subscribes to a page's event stream and reloads the page when events
     * arrive. A dropped stream (server restart, network blip, SSE timeout)
     * reconnects with backoff instead of leaving the page silently dead.
     */
    fun watchLive(path: String) {
        liveJob?.cancel()
        liveJob = viewModelScope.launch {
            var attempt = 0
            while (isActive) {
                val outcome = runCatching {
                    repository.events(path).collect {
                        attempt = 0 // a working stream resets the backoff
                        val content = _uiState.value as? UiState.Content ?: return@collect
                        loadRoute(content.currentRoute, silent = true)
                    }
                }
                val error = outcome.exceptionOrNull()
                // Normal end or explicit cancellation: stop. Only a drop reconnects.
                if (error == null || error is CancellationException) break
                attempt++
                AppLog.log("Live stream $path dropped (${error.message}) - reconnecting")
                delay(liveRetryDelay(attempt))
            }
        }
    }

    fun stopLive() {
        liveJob?.cancel()
        liveJob = null
    }

    private fun loadRoute(
        route: String,
        payload: Map<String, JsonElement> = emptyMap(),
        silent: Boolean = false,
    ) {
        contentJob?.cancel()
        slowJob?.cancel()
        refreshJob?.cancel()
        // Intent payloads change what a route shows (e.g. "add item"), so they
        // get their own cache slot instead of flashing the plain page.
        val cacheKey = route + payload.entries
            .sortedBy { it.key }
            .joinToString(prefix = if (payload.isEmpty()) "" else "?", separator = "&") { "${it.key}=${it.value}" }
        if (!silent) {
            // Show the last known page for this route right away so taps feel
            // instant; without one, the previous page stays visible (blocked by
            // the loading overlay) instead of flashing an empty screen. The
            // fresh response replaces either.
            val cached = pageCache.get(cacheKey)?.page
            _uiState.update { current ->
                (current as? UiState.Content)?.copy(
                    currentRoute = route,
                    page = cached ?: current.page,
                    loading = true,
                    loadingSlow = false,
                    error = null,
                    errorRequestId = null,
                    offlineShowingCache = false,
                ) ?: current
            }
            // Still waiting after the threshold? The backend is presumably waiting
            // for its service - escalate from the small to the big spinner.
            slowJob = viewModelScope.launch {
                delay(LOAD_SLOW_THRESHOLD_MS)
                _uiState.update { current ->
                    (current as? UiState.Content)?.takeIf { it.currentRoute == route && it.loading }
                        ?.copy(loadingSlow = true) ?: current
                }
            }
        }
        contentJob = viewModelScope.launch {
            runCatching { repository.getContent(route, selectedPageData() + payload) }
                .onSuccess { page ->
                    slowJob?.cancel()
                    pageCache.put(cacheKey, page, nowMillis())
                    _uiState.update { current ->
                        (current as? UiState.Content)?.takeIf { it.currentRoute == route }
                            ?.copy(
                                page = page,
                                loading = false,
                                loadingSlow = false,
                                offlineShowingCache = false,
                            ) ?: current
                    }
                    scheduleRefresh(route, page)
                }
                .onFailure { error ->
                    slowJob?.cancel()
                    AppLog.log("Loading $route failed: ${error.message}")
                    if ((error as? SduiRequestException)?.statusCode == 401) {
                        // Server-side token validity: the token is no longer accepted.
                        expireSession()
                        return@onFailure
                    }
                    // A server answer (403, 404, version mismatch, ...) is a real
                    // error and must be shown; only connectivity trouble falls
                    // back to the saved copy that is already on screen.
                    val serverAnswered = error is SduiRequestException || error is VersionMismatchException
                    val cached = pageCache.get(cacheKey)?.page
                    val cacheAllowed = pageCache.isUsable(cacheKey, nowMillis())
                    _uiState.update { current ->
                        val content = (current as? UiState.Content)?.takeIf { it.currentRoute == route }
                            ?: return@update current
                        if (!serverAnswered && cacheAllowed && cached != null) {
                            content.copy(
                                page = cached,
                                loading = false,
                                loadingSlow = false,
                                error = null,
                                errorRequestId = null,
                                offlineShowingCache = true,
                            )
                        } else {
                            content.copy(
                                loading = false,
                                loadingSlow = false,
                                error = error.toFriendlyMessage(),
                                errorRequestId = error.requestIdOrNull(),
                                offlineShowingCache = false,
                            )
                        }
                    }
                }
        }
    }

    /** Auto-reload loop for pages that declare [nyx.sdui.components.base.Component.refreshSeconds]. */
    private fun scheduleRefresh(route: String, page: nyx.sdui.components.base.Component) {
        val seconds = page.refreshSeconds?.takeIf { it > 0 } ?: return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(seconds * 1000L)
            val content = _uiState.value as? UiState.Content ?: return@launch
            if (content.currentRoute == route) loadRoute(route, silent = true)
        }
    }

    private fun selectedPageData(): Map<String, JsonElement> = pageData.snapshot(keys?.toSet())

    companion object {
        /** After this, a page load counts as "backend waiting for its service". */
        const val LOAD_SLOW_THRESHOLD_MS = 2_000L

        /** Backoff between live-stream reconnects: 1 s, 2 s, 4 s ... capped at 30 s. */
        internal fun liveRetryDelay(attempt: Int): Long =
            (1_000L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(30_000L)

        fun factory(
            repository: SduiRepository,
            capabilities: CapabilityManager,
            serverSettings: ServerSettingsStore,
            logExporter: LogExporter,
            fileSaver: FileSaver,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
                MainViewModel(repository, capabilities, serverSettings, logExporter, fileSaver) as T
        }
    }
}

/**
 * Turns technical failures into calm, user-facing wording: what happened in
 * plain words, plus what the user can do next. The raw error always goes to
 * the app log first - the screen never shows exception text, HTTP codes or
 * platform fetch failures.
 */
private fun Throwable.toFriendlyMessage(): String = when (this) {
    is VersionMismatchException -> if (serverApi > 0) {
        "This app version ($clientApi) doesn't match the server version ($serverApi). " +
            "Please update the app so everything works as expected."
    } else {
        "This app version doesn't match the server. Please update the app to continue."
    }

    is SduiRequestException -> {
        val serverText = message?.takeIf { it.isNotBlank() && !it.contains("HTTP") }
        when {
            statusCode == 401 -> "Your sign-in has expired. Please sign in again."
            statusCode == 403 ->
                "You don't have access to this. If you think that's wrong, please contact your administrator."

            statusCode == 404 ->
                "We couldn't find that on the server. It may have moved or been removed."

            statusCode != null && statusCode in 500..599 ->
                "The server had a problem just now. Please try again in a moment."

            serverText != null -> serverText
            else -> "Something didn't work as expected. Please try again."
        }
    }

    is kotlinx.coroutines.CancellationException ->
        "Something didn't work as expected. Please try again."

    // Everything else is a transport problem: no connection, a timeout, or
    // the platform fetch failing before any server answer existed.
    else -> "We couldn't reach the server. Please check your internet connection " +
        "and the server address, then try again."
}

@OptIn(kotlin.time.ExperimentalTime::class)
private fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** Short, log-friendly id for one app run (8 hex characters). */
internal fun newSessionId(): String = buildString {
    repeat(8) { append("0123456789abcdef"[kotlin.random.Random.nextInt(16)]) }
}

/** The server request id carried by [SduiRequestException] / version errors, if any. */
private fun Throwable.requestIdOrNull(): String? = when (this) {
    is SduiRequestException -> requestId
    is VersionMismatchException -> requestId
    else -> null
}
