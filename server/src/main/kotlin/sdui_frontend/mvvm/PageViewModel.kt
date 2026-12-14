package sdui_frontend.mvvm

import sdui_frontend.i18n.Messages
import sdui_frontend.ui.viewport.ViewportBucket

/**
 * Everything about the caller that a ViewModel may need, already resolved
 * from the request: language, identity and window size class.
 *
 * Keeping this a plain value (instead of passing the Ktor call around) is
 * what makes ViewModels unit-testable without HTTP: a test builds a context
 * with `PageContext(Messages.forLanguage(Language.EN), username = "pos")`.
 */
data class PageContext(
    val messages: Messages,
    val username: String? = null,
    /** Window size class reported by the client; older clients without the header get COMPACT. */
    val viewport: ViewportBucket = ViewportBucket.COMPACT,
)

/**
 * The Model-View-ViewModel contract for one SDUI page of the backend app:
 *
 *  - **Model** is [sdui_frontend.backend.BackendApi] (the repository) plus the
 *    `domain` data classes. ViewModels are the only layer that talks to it.
 *  - **ViewModel** (implementations in `sdui_frontend.viewmodel`) turns a
 *    [PageInput] into an immutable UiState `S`: it interprets the input keys,
 *    runs the mutations those keys encode ("intents" - add-to-cart, pay,
 *    claim, ...), fetches the data, and precomputes everything the View
 *    needs. It contains no SDUI DSL and no Ktor types.
 *  - **View** is the rendering functions in `sdui_frontend.pages`: pure
 *    `Messages + UiState -> AppComponent`, no backend calls, no mutation
 *    logic. The SDUI DSL is the View layer here - it replaces Compose the
 *    same way the client renders a component tree.
 *  - The **controller** is Routing: it parses the request into a
 *    [PageInput]/[PageContext], calls the ViewModel, renders the View and
 *    responds. It holds no business logic of its own.
 *
 * A page is therefore three small, separately testable pieces, and adding
 * one means: UiState + ViewModel (data) and a `xxxView` (rendering), plus
 * one routing line. Fully custom SDUI components (see the DSL's `Custom`)
 * slot into the View side without touching the other layers.
 */
interface PageViewModel<S> {
    suspend fun uiState(input: PageInput, context: PageContext): S
}
