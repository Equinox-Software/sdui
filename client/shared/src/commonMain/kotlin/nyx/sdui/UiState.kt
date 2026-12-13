package nyx.sdui

import nyx.sdui.components.base.Component

/** Single source of truth for everything the UI shows. */
sealed interface UiState {

    data object Loading : UiState

    data class ServerSelection(
        val url: String = "",
        val history: List<String> = emptyList(),
        val autoConnect: Boolean = false,
        val invalidUrl: Boolean = false,
    ) : UiState

    data class SignIn(
        val username: String = "",
        val password: String = "",
        val usernameError: Boolean = false,
        val passwordError: Boolean = false,
        val submitting: Boolean = false,
    ) : UiState

    data class Content(
        val routes: List<String>,
        val currentRoute: String,
        val backStack: List<String> = emptyList(),
        val page: Component? = null,
        val loading: Boolean = true,
        /**
         * The load is taking unusually long - the backend is likely waiting for
         * its service. The UI escalates from the small to the big spinner.
         */
        val loadingSlow: Boolean = false,
        val error: String? = null,
        /** Server request id of the failed load, shown so support can find the log line. */
        val errorRequestId: String? = null,
        /** True when [page] is a cached copy shown because the server is unreachable. */
        val offlineShowingCache: Boolean = false,
    ) : UiState

    data class Error(
        val title: String,
        val message: String,
        val requestId: String? = null,
    ) : UiState
}
