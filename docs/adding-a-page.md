# Adding a page

A page is one Kotlin function that builds a component tree with the Compose-like
DSL (`server/src/main/kotlin/sdui_frontend/ui/dsl/`). The client only renders it.
This checklist takes a new page from idea to a tested, localized route.

## 1. Write the page function

Put it next to the other example pages (`server/.../pages/ExamplePages.kt` or
`BasicPages.kt`). Reuse the design helpers there (`hero`, `card`, `sectionTitle`,
`primaryButton`, `ghostButton`) so new pages look like the existing ones.

```kotlin
fun ticketsPage(messages: Messages, tickets: List<Ticket>) = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(12),
) {
    hero(messages["tickets.title"], messages["tickets.subtitle"])
    tickets.forEach { ticket ->
        Row(
            Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(16),
            action = { navigate("tickets/detail", "id" to ticket.id) },
        ) {
            Column(Modifier.weight(1f).spacing(2)) {
                Text(ticket.title, Modifier.color(C_INK).fontSize(16).bold())
                Text(ticket.status, Modifier.color(C_MUTED).fontSize(13))
            }
            Text("›", Modifier.color(C_MUTED).fontSize(24).bold())
        }
    }
    Checkbox("tickets-open-only", messages["tickets.openOnly"])
    Conditional(key = "tickets-open-only", equals = "true") {
        Text(messages["tickets.filtered"], Modifier.color(C_MUTED).fontSize(13))
    }
}.live("/events/tickets").pageMeta(title = messages["tickets.title"], cacheSeconds = 300)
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

## 2. Localize

Add keys to **both** message files (English is the fallback for missing keys):

- `server/src/main/resources/messages_en.properties`
- `server/src/main/resources/messages_de.properties`

Naming: `tickets.title`, `tickets.subtitle`, … and the index entry:
`index.tickets=…`, `index.tickets.desc=…`.

## 3. Register the route

In `server/.../plugins/Routing.kt`, inside `route("content")`:

- Static/localized page:
  ```kotlin
  getOrPost("tickets") { call.respond(ticketsPage(call.messages(), backendApi.tickets())) }
  ```
  For a page built once per language, add `internal val pageTickets = LocalizedPage { m -> ticketsPage(m) }`
  in `BasicPages.kt` and serve `call.respondCached(pageTickets.forLanguage(call.language()))`.
- State-changing sub-routes get their own path, e.g. `getOrPost("tickets/close")` reading
  `call.pageData()`. Client buttons navigate there with `carry(...)`.

## 4. Make it reachable (optional)

For a top-level app tile on the index page:

1. `pages/Apps.kt`: add `SduiApp("tickets", "index.tickets", setOf("admin", "user"))`.
   Roles gate who sees it; `routesFor(roles)` derives the allowed routes from the JWT.
2. `ExamplePages.kt`: add an `appStyles` entry (icon emoji + color + `index.tickets.desc`).

## 5. Test and snapshot

- Route/e2e coverage lives in `server/src/test/kotlin/sdui_frontend/*E2ETest.kt`
  (login, then POST `/content/<route>`), and page builders can get a plain unit test.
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

- [ ] Page function built with the DSL, reusing design helpers
- [ ] en + de message keys
- [ ] Route registered (`getOrPost`), reads/writes via `call.pageData()`
- [ ] Roles considered (`Apps.kt` for tiles)
- [ ] Tests green; snapshots/goldens regenerated if the wire format changed
- [ ] `pageMeta` set if the page needs a title, auto-refresh, or offline cache
