# Client reference

`client/` is a Kotlin Multiplatform Compose application. All protocol, state
and UI logic lives in `shared/src/commonMain`; platform source sets add wiring
for Android, desktop JVM, iOS and web (wasmJs), and `app/` is the Android
application. For how the client fits into the system see
[architecture.md](architecture.md); the JSON contract is in
[schema.md](schema.md).

```sh
cd client
./gradlew :app:assembleDebug                 # Android APK
./gradlew :shared:run                        # desktop window
./gradlew :shared:wasmJsBrowserDistribution  # web bundle in shared/build/dist/wasmJs
./gradlew :shared:linkDebugFrameworkIosArm64 # iOS framework (macOS only)

./gradlew :shared:desktopTest :app:testDebugUnitTest   # unit + Robolectric tests
```

Android needs JDK 21 and an Android SDK with compileSdk 37 (minor 2); set
`ANDROID_HOME` (here `~/.local/android-sdk`).

## Source layout

| Source set | What it provides |
| --- | --- |
| `commonMain` | `SduiApp` root, `MainViewModel`, `UiState`, screens, `ComponentRenderer` + widgets, `ComponentRegistry`, `HttpSduiRepository`, wire models, `PageDataStore`/`PageCache`, `SduiSchemaValidator`, Coil image loader, `CapabilityManager`, `AppLog`, `SduiVersion`. |
| `androidMain` | `EncryptedCredentialsStore` / `EncryptedServerSettingsStore` (Android Keystore-backed), CIO HTTP engine, Android file saver, hardware engines (NFC, Bluetooth, Location, Camera, barcode scanners, VR Payme payment), adaptive theme, log export to app-private files. |
| `desktopMain` | Java `Preferences` stores, CIO engine, desktop file saver, native window entry (`nyx.sdui.main`), desktop theme and image cache directory. |
| `iosMain` | `NSUserDefaults` stores, Darwin HTTP engine, iOS file saver, iOS theme and image cache directory. |
| `wasmJsMain` | `localStorage` stores, Ktor JS engine, browser file saver/log exporter, web entry. |
| `app/` | Android `MainActivity` (permissions, camera scanner UI, VR Payme activity result, display mode), manifest/resources, Android UI unit and `androidTest` instrumented tests. |

## Startup and app state

`MainActivity` (Android) or the platform entry (`shared/src/*Main/...`) builds
`AppServices` and a `MainViewModel`, then calls `SduiApp(viewModel, notify, qrScanner)`.

`MainViewModel` exposes:

- `uiState: StateFlow<UiState>` — `Loading`, `ServerSelection`, `SignIn`,
  `Content` or `Error`. `Content` holds `routes`, `currentRoute`, `backStack`,
  `page: Component?`, `loading`, `loadingSlow` (after ~2 s), `error`,
  `errorRequestId` and `offlineShowingCache`.
- `theme: StateFlow<ServerTheme?>` — fetched on connect (`GET /theme`),
  validated against the embedded theme schema; failures keep built-in colors.
- `language`, `darkMode` — persisted user settings (content language and
  System/Light/Dark appearance).
- `notice: StateFlow<AppNotice?>` — problem dialog with message, request id and
  a short app **session id**; exportable error reports include the app log,
  server, API version, request id and session id.
- `pageData: PageDataStore` — typed values entered in widgets/capabilities.
- `events: Flow<UiEvent>` — capability/download completion toasts.

Flow:

1. **Server selection**: `normalizeServerUrl` trims, adds a scheme (https for
   public hosts; http only for loopback/private/local hosts), rejects cleartext
   http to public hosts, remembers history and optional auto-connect. A QR
   scanner hook can fill the URL on platforms that provide one.
2. **Sign-in**: `POST /auth/login` with `{username,password}`; on success the
   token, expiry and permitted routes are stored and the first route loads.
   A stored token whose expiry passed is cleared and sign-in is shown with the
   username prefilled. Any `401` later ends the session (`expireSession`).
3. **Content**: `navigate` loads a route with a back stack, `retry` reloads,
   `navigateBack` pops; pages declare `refreshSeconds` for silent auto-refresh
   and `live` for SSE updates. The loading indicator escalates to a full-screen
   one after ~2 s. Failures show calm language plus the request id (never HTTP
   codes/exceptions); connectivity failures may show the cached page when its
   `cacheSeconds` window allows and mark `offlineShowingCache`.
4. **Settings**: switch language (sent as `Accept-Language`), appearance, log
   out (clears token, page cache and refresh/live loops), export app logs.

## Network protocol implementation

`HttpSduiRepository` (`network/HttpSduiRepository.kt`):

- Sends page data as JSON to `POST /content/{route}` and `POST /click{id}`;
  attaches `Authorization: Bearer`, `Accept-Language`, `X-SDUI-Client-Version`
  (`SduiVersion.CLIENT_API = 3`), and `X-SDUI-Viewport` when the window size
  class is known.
- Request/connect timeout: 15 s each (`NetworkClient.kt`); SSE plugin installed
  for `events(path)` streams; requests are logged through `AppLog`.
- **Schema validation**: the raw response text is parsed once with
  `sduiJson.parseToJsonElement`, validated against the embedded
  `schema/sdui-page.schema.json` via `SduiSchemaValidator.validatePage(element)`,
  then decoded from the same element into `Component`. Malformed JSON or a
  contract violation logs details and throws `SduiRequestException` with the
  calm message "The server sent a page this app cannot display..." and the
  request id. Themes use the same parse-once path with the embedded theme
  schema (invalid themes are ignored like a missing theme). Outgoing JSON is
  compact (`sduiJson.prettyPrint` is off) while decoding remains lenient and
  ignores unknown keys.
- **Error mapping** (`ensureOk`): `426` becomes `VersionMismatchException`
  (server/client API versions + message), other non-2xx become
  `SduiRequestException` (message from `BackendError`, request id from header
  or body, status code) with friendly fallbacks for 401/403/404/5xx.
- **Downloads**: `download(route, data)` POSTs page data and returns
  `DownloadedFile(fileName, mimeType, bytes)`; the platforms save it to
  downloads via `FileSaver`.

`SduiSchemaValidator` builds `JsonSchema` instances from the generated
`SduiSchemas` object (`generateSduiSchemas` Gradle task embeds the two schema
files into `commonMain` at build time) using the KMP
`io.github.optimumcode:json-schema-validator` library, so validation works on
JVM, Android, iOS and wasmJs.

## Rendering

- **Component model**: `nyx.sdui.components.base` mirrors the wire models
  (`Component`, `CAction`, `CStyle`, `ComponentType`, `Validation`, `TableData`).
  `sduiJson` is lenient and ignores unknown keys, so older clients still decode
  pages that carry new fields.
- **Renderer**: `ui/ComponentRenderer.kt` maps each `ComponentType` to a
  renderer (layouts, text/inputs, sliders, dropdown/chips/radio, date,
  progress, badges, charts, QR, map trail, image viewer/swiper, tables,
  selectable rows, draggable boards, islands, custom). `ComponentRegistry` can
  override a built-in type or register a `CUSTOM` widget by name
  (`registerCustom("name") { ... }`), letting a client add widgets without a
  protocol change; unknown custom names show an "update the app" placeholder.
- **Theme**: `SduiTheme` applies the server theme's light/dark color roles,
  `fontScale` (through `LocalDensity`) and system/light/dark preference; on
  Android `displayMode: fullscreen` hides system bars. Without a server theme
  it uses platform dynamic colors.
- **Responsive**: `ViewportBucket.fromWidthDp` maps width to `compact`
  (< 600dp), `medium` (< 840dp) or `expanded`; grids resolve their
  `phone:tablet:expanded` column counts locally (`resolveGridColumns`), while
  the bucket is also sent to the server on every content request so server-side
  layouts can adapt without another round trip (the page reloads silently when
  the bucket changes).
- **Dialogs, sheets, toasts, downloads**: action-level `dialog` (with optional
  rich `content` tree and `confirm` action), `bottomSheet`, `toast` and
  `download` are handled by `ComponentActions`; confirmation dialogs can carry
  input components sharing the page's data store.
- **Tables**: client-side search, sorting, pinning, hiding and rearranging
  columns; `check`/`switch` cells write back typed values; optional selection
  column writes selected row ids to `selectionKey`.
- **Charts, QR, map, image viewer**: pure data encodings rendered locally;
  viewer supports pinch/double-tap zoom and pan.

## State, actions and capabilities

- **PageDataStore / PageValue**: `Text`, `Number`, `Flag`, `Raw` values keyed by
  component id/`dataKey`. Widgets update it live; `Text(bind=...)` and
  `visibleWhen`/`visibleEquals` read from it; `selectedPageData()` sends only
  the keys carried by the last action (`keys == null` means all registered
  values) plus navigation `payload` values merged in on the next request.
- **Navigation**: `navigate(route)` with optional `keys`/`payload`; routes
  replace the current page only for the same route (tabs/filters do not pile
  up the back stack); hardware/system Back is intercepted at the root so it
  never drops back to sign-in/launcher.
- **Capabilities**: `CAction.request` (`CapabilityRequest` with `id`,
  `capability`, `parameters`, `resultKey`) is passed to `CapabilityManager`.
  Supported capabilities: `NFC`, `BLUETOOTH`, `LOCATION`, `CAMERA`,
  `BARCODE_SCANNER`, `PAYMENT`. The result is stored in page data under
  `resultKey` (or the request id) so the next request carries it back.
  Android registers real engines: NFC, Bluetooth, Location, Camera/video, a
  composite barcode scanner (Zebra DataWedge → keyboard-wedge scanners →
  camera scanner UI), and VR Payme payment via Intent (`VrPaymeGateway` /
  `VrPaymeContract`; the Volksbank app must be installed). Android requests
  runtime permissions on first use (camera, location, Bluetooth, etc.).
  Desktop, iOS and web currently wire an empty `CapabilityManager`, so
  capability requests return `Unsupported`.
- **Islands**: `ISLAND` children call `loadIsland(islandRoute)` on their own
  and show a localized loading/retry placeholder while the rest of the page is
  already interactive.
- **Live updates**: pages with `live: "/events/..."` subscribe via SSE in
  `watchLive`; every event triggers a silent reload of the current route, and
  a dropped stream reconnects with backoff (reset after a working event);
  subscriptions stop on navigation away/dispose/logout.
- **Offline cache**: `PageCache` is an LRU of 32 entries keyed by route plus
  sorted payload; `cacheSeconds` from the page controls usability. The cached
  page is shown immediately on navigation (instant-feeling taps) and as a
  fallback only when the failure is connectivity-related; server errors are
  always shown as errors.
- **Auto-refresh**: positive `refreshSeconds` schedules a silent reload; timers
  are cancelled on navigation, manual retry and logout.

## Platform details

| Concern | Android | Desktop | iOS | Web |
| --- | --- | --- | --- | --- |
| HTTP engine | CIO | CIO | Darwin | Ktor JS |
| Credentials/settings | encrypted stores | Java Preferences | NSUserDefaults | localStorage |
| File saving | Android file saver | desktop saver | iOS Documents saver | browser download |
| Log export | app-private files | home directory | Documents | browser download |
| Hardware capabilities | full engines | none (Unsupported) | none | none |
| Theme | Material + server theme, displayMode system bars | desktop theme | iOS theme | web theme |
| QR server scan | camera/ML Kit + scanner UI | — | — | — |

The shared Coil `ImageLoader` uses 25% of app memory for decoded images and a
100 MB disk cache where the platform has a filesystem, with crossfade, so
images/icons are fetched once across screens and restarts.

## Testing and verification

- `commonTest`: pure logic — `PageDataStore`, `PageCache`, `SduiJson`,
  `SduiSchemaValidator`, viewport/grid, charts, tables, i18n, markdown,
  components, hardware manager.
- `shared/desktopTest`: `FileLogExporterTest` and golden screenshots
  (`GoldenScreenshotTest`; regenerate with
  `SDUI_UPDATE_GOLDEN=true ./gradlew :shared:desktopTest --tests "*GoldenScreenshot*"`).
- `app/src/test`: Robolectric/Compose UI tests (`MainViewModelTest`,
  `HttpSduiRepositoryTest`, `ComponentSerializationTest`, sign-in screen,
  custom component etc.).
- `app/src/androidTest`: instrumented smoke/e2e Compose tests
  (`MainActivityE2ETest`) runnable on a device/emulator or headlessly through
  [apksim](https://github.com/aglose/apksim).
- Visual Android/iOS notes and commands: [visual-checks.md](visual-checks.md).
