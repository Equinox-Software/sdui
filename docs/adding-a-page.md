# Adding a page

Pages of the backend demo app follow **MVVM**, with the SDUI DSL as the View
layer (the client only renders the component tree it receives):

- **Model** - `domain/` data classes plus `backend/BackendApi` (the repository;
  `MockBackendApi` for the demo, `HttpBackendApi` for a real backend).
- **ViewModel** - one class per page in `server/.../viewmodel/` implementing
  `PageViewModel<S>`: it receives the typed `PageInput` (everything the client
  sent, via `string()/int()/has()` - never raw JSON) and a `PageContext`
  (messages, username, viewport), runs the mutations the input encodes
  ("intents": add-to-cart, pay, claim, …), fetches the data from the model and
  returns an **immutable UiState**. No SDUI DSL, no Ktor types - unit-testable
  without HTTP (see `viewmodel/ViewModelTest`).
- **View** - a pure `xxxView(messages, state)` function in `pages/` that renders
  the UiState with the DSL. It never calls the backend, so it can be fed a
  hand-built state in tests and previews.
- **Routing** is only the controller: `call.pageInput()` + `call.pageContext()`
  → ViewModel → View → respond. It holds no business logic.

The old suspend page functions (`posPage(messages, api, …)`) still exist as
thin adapters - they build the `PageInput`, run the ViewModel and render the
View - but new code uses ViewModel + View directly.

This checklist takes a new page from idea to a tested, localized route.

## 1. Write the ViewModel (data + intents → UiState)

```kotlin
/** Immutable state for the tickets page. */
data class TicketsUiState(val tickets: List<Ticket>, val openOnly: Boolean)

class TicketsViewModel(private val api: BackendApi) : PageViewModel<TicketsUiState> {
    override suspend fun uiState(input: PageInput, context: PageContext): TicketsUiState {
        // Intent: the "close" button navigates here with payload "close" to id.
        input.stringOrNull("close")?.let { api.closeTicket(it) }
        val openOnly = input.isOne("openOnly")
        val tickets = api.tickets().filter { !openOnly || it.status == "open" }
        return TicketsUiState(tickets, openOnly)
    }
}
```

## 2. Write the View

Put it next to the other pages (`server/.../pages/ExamplePages.kt` or
`BasicPages.kt`). Reuse the shared design system in
`server/.../pages/DesignSystem.kt` (`pageRoot`, `pageHeader`, `sectionTitle`,
`card`, `pill`, `iconTile`, `primaryButton`, `ghostButton`, `navRow`, …) so new
pages look like the existing ones, and the shared `UiScope` building blocks -
those *are* the reusable (fully custom) View components of this layer.

```kotlin
fun ticketsView(messages: Messages, state: TicketsUiState): AppComponent {
    val tickets = state.tickets
    return pageRoot(title = messages["tickets.title"], cacheSeconds = 300) {
        pageHeader(
            route = "tickets",
            title = messages["tickets.title"],
            subtitle = messages["tickets.subtitle"],
        )
        tickets.forEach { ticket ->
            card {
                Row(
                    Modifier.fillMaxWidth().spacing(12),
                    action = { navigate("tickets/detail", "id" to ticket.id) },
                ) {
                    iconTile("🎫", C_PRIMARY)
                    Column(Modifier.weight(1f).spacing(2)) {
                        Text(ticket.title, Modifier.color(C_INK).fontSize(16).bold())
                        statusPill(ticket.status, C_PRIMARY)
                    }
                    Text("›", Modifier.color(C_MUTED).fontSize(24).bold())
                }
            }
        }
        Checkbox("tickets-open-only", messages["tickets.openOnly"])
        Conditional(key = "tickets-open-only", equals = "true") {
            Text(messages["tickets.filtered"], Modifier.color(C_MUTED).fontSize(13))
        }
    }.live("/events/tickets")
}
```

DSL essentials:

- Layouts: `Column`, `Row`, `Box`, `LazyColumn`, `LazyRow`, `Conditional` (client-side
  visibility via `visibleWhen`). Style with `Modifier.padding().color().corner().weight()`.
- Inputs bind page data by key: `TextField(key)`, `Checkbox(key, label)`,
  `Switch(key, label)`, `Slider(key, min, max, value, label)`,
  `Dropdown(key, options, label)`, `DatePicker(key, label)`.
  The key is the component `id`; values flow back in the next POST body.
- `Text(text, bind = "key")` shows a live page-data value.
- Declarative validation: `TextField(..., validation = Validation(required = true, minLength = 2, message = "..."))`.
- Actions: `navigate(route)`, `navigate(route, "k" to v)`, `carry("a", "b")` (send only
  these keys), `toast("…")`, `dialog(title, message) { … }`,
  `bottomSheet(title, message, confirmText) { … }`, `download(route)`,
  `requestCapability(Capability.NFC)`.
- Display widgets: `Badge`, `Progress`, `BarChart(pairs)`, `QrCode(value)`,
  `MapTrail(points)`, `ImageCapture(key, label)` (camera capability),
  `Signature(key, label)`, `Image(url)`, `Divider`, `Spacer`.
- Responsive widgets: `Grid(phoneColumns, tabletColumns, expandedColumns)` reflows
  its children locally on the client (no round trip) at Material width classes
  (<600dp / 600–839dp / ≥840dp). `ImageSwiper(images, key)` renders a swipeable
  photo carousel with dots and reports the current page index under `key`.
  `ChipGroup(key, options, selected)` highlights the chip matching the page-data
  value and updates it on tap - use it for article versions, finishes, filters.
- Fully custom widgets: `Custom("name")` emits a client-defined component. The
  client renders it when the app registered a spec for that name
  (`ComponentRegistry.registerCustom("name") { … }`, see the client docs/code),
  and shows an "update the app" placeholder otherwise - no protocol change
  needed to add a new widget kind. On the server side, prefer reusable
  `UiScope` helpers (`pageHeader`, `card`, `navRow`, …) as your custom components
  and keep their inputs in the UiState.

## Responsive pages and licenses

Layout density (how many columns) belongs in `Grid` so it adapts instantly when a
window is resized. If the *structure* of a page should change with the width
(e.g. two panes instead of a stacked list), the ViewModel receives it as
`PageContext.viewport` (`ViewportBucket.COMPACT/MEDIUM/EXPANDED`,
sent by every client in the `X-SDUI-Viewport` header. Omitting the header falls
back to compact, so old clients keep working.

Every app is also a licensed module. Roles decide which apps are *relevant* to a
user; the signed `licenses` claim in the JWT decides which ones they *may open*.
The server enforces this on every `content` route (including crafted POSTs to
sub-routes such as `pos/cart`): a client cannot grant itself a license by sending
one in the request body, and dropping the token grants nothing in real
deployments. Configure entitlements with `LICENSES=userA:pos,revenue;userB:warehouse`.
When that variable is absent the server behaves as a self-contained demo and
grants all demo users every module.

## 2. Localize

Add keys to **both** message files (English is the fallback for missing keys):

- `server/src/main/resources/messages_en.properties`
- `server/src/main/resources/messages_de.properties`

Naming: `tickets.title`, `tickets.subtitle`, … and the index entry:
`index.tickets=…`, `index.tickets.desc=…`.

## 3. Register the route

In `server/.../plugins/Routing.kt` the ViewModels are created once next to
`ServerRuntime`; inside `route("content")` a route is then one line -
parse typed input, run the ViewModel, render the View:

```kotlin
val ticketsViewModel = TicketsViewModel(backendApi)
// ...
getOrPost("tickets") {
    call.respond(ticketsView(call.messages(), ticketsViewModel.uiState(call.pageInput(), call.pageContext())))
}
```

- Static/localized page (no backend data): build it once per language with
  `internal val pageTickets = LocalizedPage { m -> ticketsView(m, TicketsUiState(emptyList(), false)) }`
  in `BasicPages.kt` and serve `call.respondCached(pageTickets.forLanguage(call.language()))`.
- State-changing sub-routes get their own path, e.g. `getOrPost("tickets/close")`;
  the intent handling itself belongs in the ViewModel (`uiState` reads
  `input.has("close")`), not in the route. Client buttons navigate there with `carry(...)`.

## 4. Make it reachable (optional)

For a top-level app tile on the index page:

1. `pages/Apps.kt`: add `SduiApp("tickets", "index.tickets", setOf("admin", "user"))`.
   Roles gate who sees it; `routesFor(roles)` derives the allowed routes from the JWT.
2. `ExamplePages.kt`: add an `appStyles` entry (icon emoji + color + `index.tickets.desc`).

## 5. Test and snapshot

- Route/e2e coverage lives in `server/src/test/kotlin/sdui_frontend/*E2ETest.kt`
  (login, then POST `/content/<route>`), and page builders can get a plain unit test.
- JSON Schema contract (`schema/sdui-page.schema.json`, see
  [schema.md](schema.md)): every page is validated in `ProtocolContractTest`
  automatically. If you add a new component type, data encoding or top-level
  field, update the schema first - a page violating it fails when cached/served
  and in the client.
- Protocol snapshots pin the exact JSON: after an intentional page/protocol change run
  ```bash
  cd server && SDUI_UPDATE_SNAPSHOTS=true ./gradlew test --tests "*ProtocolSnapshot*"
  ```
  and review/commit the diff under `server/src/test/resources/protocol/`.
  Add the new page to `ProtocolSnapshotTest` when it is a top-level app.
- If you used new/changed client widgets, regenerate the golden screenshot:
  ```bash
  cd client && SDUI_UPDATE_GOLDEN=true ./gradlew :shared:desktopTest --tests "*GoldenScreenshot*"
  ```

## 6. Verify visually

- Web preview: `:shared:wasmJsBrowserDistribution`, serve the dist, sign in, open the page.
- Android emulator: `scripts/android-ui-preview.sh` (see `docs/visual-checks.md`).

## Checklist

- [ ] ViewModel in `viewmodel/` (typed `PageInput` in, immutable UiState out; intents handled there)
- [ ] View function built with the DSL over the UiState, reusing design helpers
- [ ] en + de message keys
- [ ] Route registered (`getOrPost`) as ViewModel + View; no business logic in Routing
- [ ] Roles considered (`Apps.kt` for tiles)
- [ ] ViewModel/View unit tests (`viewmodel/ViewModelTest` style) + e2e green; snapshots/goldens regenerated if the wire format changed
- [ ] `pageMeta` set if the page needs a title, auto-refresh, or offline cache
