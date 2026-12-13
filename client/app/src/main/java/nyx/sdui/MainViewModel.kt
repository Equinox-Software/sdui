package nyx.sdui

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import nyx.sdui.model.UserLogin
import nyx.sdui.network.AuthResult
import nyx.sdui.network.SduiRepository
import nyx.sdui.util.WRONG_MAIL
import nyx.sdui.util.WRONG_PASSWORD

sealed interface UiEvent {
    data class CapabilityFinished(val request: CapabilityRequest, val result: CapabilityResult) : UiEvent
}

class MainViewModel(
    private val repository: SduiRepository,
    private val capabilities: CapabilityManager = CapabilityManager(),
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _events.receiveAsFlow()

    /** Values entered in edit-text components and capability results, keyed by component id. */
    val pageData = mutableStateMapOf<String, Any>()

    private var keys: List<String>? = null
    private var contentJob: Job? = null

    init {
        val savedLogin = repository.getUserLogin()
        if (savedLogin != null) {
            authenticate { repository.logIn(savedLogin) }
        } else {
            _uiState.value = UiState.SignIn()
        }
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
            when (val result = request()) {
                is AuthResult.Success -> {
                    repository.saveToken(result.response.token)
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
                    _uiState.value = UiState.Error("Login failed.", result.cause.message ?: "Unknown error")
                }
            }
        }
    }

    fun navigate(route: String, keys: List<String>? = null) {
        val content = _uiState.value as? UiState.Content ?: return
        this.keys = keys ?: this.keys
        _uiState.value = content.copy(backStack = content.backStack + content.currentRoute)
        loadRoute(route)
    }

    fun navigateBack() {
        val content = _uiState.value as? UiState.Content ?: return
        val previous = content.backStack.lastOrNull() ?: return
        _uiState.value = content.copy(backStack = content.backStack.dropLast(1))
        loadRoute(previous)
    }

    fun retry() {
        val content = _uiState.value as? UiState.Content ?: return
        loadRoute(content.currentRoute)
    }

    fun onPageDataChanged(id: String, value: String) {
        pageData[id] = value
    }

    /** Executes a capability the server asked for and stores the result for the next request. */
    fun executeCapability(request: CapabilityRequest) {
        viewModelScope.launch {
            val result = capabilities.execute(request)
            pageData[request.storageKey] = result.toPageValue()
            _events.send(UiEvent.CapabilityFinished(request, result))
        }
    }

    private fun loadRoute(route: String) {
        contentJob?.cancel()
        _uiState.update { current ->
            (current as? UiState.Content)?.copy(
                currentRoute = route,
                page = null,
                loading = true,
                error = null,
            ) ?: current
        }
        contentJob = viewModelScope.launch {
            runCatching { repository.getContent(route, selectedPageData()) }
                .onSuccess { page ->
                    _uiState.update { current ->
                        (current as? UiState.Content)?.takeIf { it.currentRoute == route }
                            ?.copy(page = page, loading = false) ?: current
                    }
                }
                .onFailure { error ->
                    _uiState.update { current ->
                        (current as? UiState.Content)?.takeIf { it.currentRoute == route }
                            ?.copy(loading = false, error = error.message ?: "Unknown error") ?: current
                    }
                }
        }
    }

    private fun selectedPageData(): Map<String, Any> =
        keys?.let { selectedKeys -> pageData.filterKeys { it in selectedKeys }.toMap() }
            ?: pageData.toMap()

    companion object {
        fun factory(repository: SduiRepository, capabilities: CapabilityManager) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MainViewModel(repository, capabilities) as T
            }
    }
}
