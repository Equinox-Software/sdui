package sdui_frontend.viewmodel

import sdui_frontend.pages.SduiApp
import sdui_frontend.pages.appsFor
import sdui_frontend.plugins.ServerInfo

/**
 * Immutable state for the homescreen: the apps this user may open, who they
 * are, and the harmless server info shown on the launch page.
 */
data class IndexUiState(
    val apps: List<SduiApp>,
    val username: String?,
    val info: ServerInfo,
)

/**
 * Homescreen ViewModel. Its only inputs are the caller's roles/licenses
 * (from the verified JWT, never from page data) and the runtime info
 * supplier - the license/role filtering itself lives in `appsFor`.
 */
class HomeViewModel(private val info: () -> ServerInfo) {

    fun uiState(roles: Set<String>, licenses: Set<String>?, username: String?): IndexUiState =
        IndexUiState(
            apps = appsFor(roles, licenses),
            username = username,
            info = info(),
        )
}
