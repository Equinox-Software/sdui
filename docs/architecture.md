# Architecture

SDUI (server-driven UI) is a monorepo with three independent Gradle builds:

| Module | What it is | Runs on | Tests |
| --- | --- | --- | --- |
| `client/` | Kotlin Multiplatform Compose client: `shared/` is the UI and protocol logic, `app/` the Android application | Android, desktop JVM, iOS, web (wasmJs) | unit + Robolectric + desktop + instrumented Android |
| `server/` | Ktor server that turns backend data into SDUI page trees and serves auth, themes, schemas and live streams | JVM 21 (Vercel, Docker, multi-instance behind Caddy) | unit + Ktor `testApplication` E2E |
| `backend/` | Ktor + MongoDB backend with JWT auth and profile storage | JVM 21 | unit + Ktor `testApplication` E2E |
| `tabris/` | Shared Tabris/SWT backend-UI runtime, native bridge, Draft 2020-12 schema and validators (compiled into `server/` and `client/shared/`) | JVM server + KMP client | server tests + shared/Android tests |

The wire format between `server` and `client` is defined by JSON Schema in
[`schema/`](../schema); see [schema.md](schema.md). The client can also run on
the server's in-memory `MockBackendApi` (demo/Vercel mode), while a real
deployment points `BACKEND_HOST` at `backend/`.

```text
 Android / Desktop / iOS / Web (Compose Multiplatform)
   SduiApp ── MainViewModel ── HttpSduiRepository
     │  UiState (StateFlow)        │  POST /content/{route}, GET /theme,
     │  Component composite tree   │  POST /auth/login, POST /click{id},
     │  PageDataStore              │  GET /events/* (SSE)
     ▼                             ▼
 ComponentRenderer + ComponentRegistry (built-in widgets + CUSTOM specs)
                                   │
                         ┌─────────┴──────────┐
                         │  SDUI server       │  Ktor + CIO
                         │  Routing           │  request id, instance, logging,
                         │   → PageViewModel  │  CORS, compression, tracing,
                         │   → BackendApi     │  JWT auth (cached verification)
                         │   → View (DSL)     │  module license gate
                         │   → AppComponent   │
                         │   → JSON Schema    │  static CachedPage / dynamic
                         │   → JSON response  │  PageRenderer response cache
                         └─────────┬──────────┘
                                   │ BACKEND_HOST (HTTP + SSE), or
                                   │ MockBackendApi + CachedBackendApi
                                   ▼
                         backend/ (Ktor + MongoDB)
                         /auth/login, /profile/{id}, /hello, /.well-known/jwks.json
```

## Request lifecycle (`GET`/`POST /content/{route}`)

1. **Client request** (`HttpSduiRepository`): sends the page-data map as JSON
   with `Authorization: Bearer <jwt>` (when signed in), `Accept-Language`,
   `X-SDUI-Client-Version` and `X-SDUI-Viewport`.
2. **Server setup** (`plugins/Monitoring.kt`, `Tracing.kt`, `Versioning.kt`):
   assigns/forwards `X-Request-Id`, adds `X-SDUI-Instance`, logs method/path/
   status/duration through an async logger, optionally creates a Zipkin span,
   and rejects clients below `SduiVersion.MIN_CLIENT_API` with `426`.
3. **Authentication** (`security/Security.kt`): `JwtAuthenticator` parses the
   Bearer header without regex, verifies via `CachedJwtVerifier` (local RSA
   public key, cached until `exp + 3s`) and caches parsed claims by raw header
   until expiry (max 512); invalid or no-expiry tokens get `401` with
   `WWW-Authenticate` and are never cached. A structured `RenderIdentity`
   (username, roles, licenses, or raw header for unguarded routes) feeds the
   response cache key.
4. **License gate** (`plugins/Routing.kt` → `pages/Apps.kt`): the content path
   is mapped to its licensed module (sub-routes belong to the parent module,
   percent-encoded segments are decoded first); callers without the license in
   the signed JWT get `403` with a JSON error.
5. **Controller** (`Routing.kt`): parses `PageInput` (the JSON body as typed
   values) and `PageContext` (messages for the language, username, viewport
   bucket), runs the page's `PageViewModel`, and passes the immutable `UiState`
   to the page's View.
6. **View** (`pages/*.kt`): builds an `AppComponent` tree with the Compose-like
   SDUI DSL (`ui/dsl/`), reading data only from `BackendApi` (cached through
   `CachedBackendApi` where safe).
7. **Response**:
   - Static/localized pages are built once as `CachedPage` (`PageCache.kt`),
     pre-serialized to UTF-8 JSON bytes and validated against the page schema
     when built; requests only write those bytes.
   - Dynamic pages go through `PageRenderer`/`respondPageCached`: a bounded
     two-generation response cache (256 entries) keyed by path, raw body +
     JSON content-type, language, viewport, structured identity, route
     variant and backend `stateRevision` returns stored validated UTF-8 bytes
     on hits. On misses the build runs inside `AppScope`; `preparePage` applies
     the app client TTL when the page has no `cacheSeconds`; `pageJson`
     serializes; `SduiSchemaDocument.PAGE` validates (128-entry sampled
     signature + exact string equality cache, invalid never cached); mutations
     during render are not stored. External backends and bodies >512 chars
     bypass the cache. Direct `respondPage` routes (mutations/time/PDF/demo)
     use `withPageAppScope` where cached reference reads are needed.
8. **Client decode** (`network/HttpSduiRepository.kt`): reads the body once,
   parses the JSON element once, validates it against the embedded page schema
   (`schema/SduiSchemaValidator.kt`), then decodes the same element into
   `Component` (`kotlinx.serialization`). A schema or decode failure becomes a
   calm `SduiRequestException` with the request id; technical details go to
   `AppLog`.
9. **Render** (`ui/ComponentRenderer.kt`): walks the component tree, looks up
   `ComponentRegistry` overrides/custom specs, and draws built-in widgets with
   Compose. `PageDataStore` holds field values/capability results; `UiState.Content`
   holds the page, route stack, loading/error/offline flags and live state.
10. **Interaction**: actions run on the client (`navigate`, `select`,
    `download`, `toast`, `dialog`, `bottomSheet`, `request` capability), then
    the next request carries the selected page data; capability results and
    input values round-trip as typed `JsonElement`s.

## Server layers

| Package (`server/src/main/kotlin/sdui_frontend/`) | Responsibility |
| --- | --- |
| `Application.kt` | Ktor module wiring: serialization, monitoring, tracing, compression, CORS, security, routing. |
| `config/` | `ServerDependencies` (backend client/host, auth, theme, backend API) and `Instance` id. |
| `plugins/` | `Serialization` (`pageJson`), `Monitoring` (request id, headers, logging, error envelope), `Routing` (controllers, SSE, downloads), `Versioning`, `Tracing`, `ServerInfo`. |
| `security/` | `AuthConfig`/`AuthService` (login, JWT minting), `JwtAuthenticator` (identity cache/challenge), `CachedJwtVerifier`, `RenderIdentity`, rate limiting, JWKS helpers. |
| `pages/` | Views (`xxxView`/`xxxPage`) written in the SDUI DSL, `Apps.kt` (apps/modules/roles/route lookup), `PageCache.kt` (`CachedPage`, `LocalizedPage`, `PageRenderer`/`respondPageCached`, `withPageAppScope`, raw body/pageData), PDF generation. |
| `viewmodel/` | One `PageViewModel` per page (`PosViewModel`, `DeliveryViewModel`, ...) turning `PageInput` into immutable `UiState`; `mvvm/` holds `PageInput`, `PageContext`, `PageViewModel`. |
| `backend/` | `BackendApi` interface, `MockBackendApi` (in-memory demo), `HttpBackendApi` (Ktor client), `CachedBackendApi` (reference-data cache decorator). |
| `cache/` | `AppCaches` (per-app backend/client TTL policies from env), `AppScope` (coroutine app scope), `BackendReadCache` (TTL read-through cache keyed by app+method+args). |
| `ui/` | `AppComponent` model, `ComponentType`, DSL (`dsl/`: `SduiDsl`, `Actions`, `SduiModifier`, `IdGenerator`), actions (`CAction`, `DialogSpec`), styles (`CStyle`), capabilities, viewport buckets, `TableData`, `Validation`. |
| `i18n/` | `Language`, cached `Messages` bundles (UTF-8 properties), fast `{n}` formatting with `MessageFormat` fallback, `Accept-Language` parsing. |
| `theme/` | `ThemeConfig`/`ColorTheme` and `ThemeSource.load` (schema-validated `theme.json`/`THEME_FILE`). |
| `schema/` | `SduiSchemaDocument` registry, networknt Draft 2020-12 validators, validated-page cache, `GET /schema/<file>` serving. |
| `domain/` | Business DTOs (`Product`, `Delivery`, `PickingOrder`, `Invoice`, ...) and value helpers. |
| `network/` | Backend `HttpClient` factory (CIO, JSON, SSE, timeouts) and request error helpers. |

## Client layers

`client/shared/src/commonMain/kotlin/nyx/sdui/`:

| Package | Responsibility |
| --- | --- |
| `App.kt`, `UiState.kt`, `MainViewModel.kt` | Shared Compose root, single `UiState` state machine, navigation stack, page-data/capability/live/refresh/download orchestration, server settings actions, error notices and report export. |
| `screens/` | Server selection, sign-in, loading/slow-loading, error, page top bar, settings, notice dialog. |
| `network/` | `SduiRepository` abstraction, `HttpSduiRepository` (Ktor client, headers, timeouts, SSE, schema validation, calm errors), stores interfaces, URL normalization, file saver. |
| `model/` | Wire models: `ServerTheme`, `UserLogin`, `RouteTokenResponse`, `BackendError`, `UserEntity`. |
| `components/base/` | Wire `Component`, `CAction`/`DialogSpec`/`BottomSheetSpec`, `CStyle`, `ComponentType`, `Validation` (+`errorFor`), `TableData`, signature data. |
| `state/` | `PageDataStore`/`PageValue` (typed form state), `PageCache` (bounded offline copy per route, LRU 32). |
| `ui/` | `ComponentRenderer`, per-widget renderers, `ComponentRegistry` for overrides/custom widgets, charts, tables, image viewer, viewport buckets/responsive grid, theme (`SduiTheme`). |
| `schema/` | `SduiSchemaValidator` over generated `SduiSchemas` (embedded `schema/sdui-page.schema.json` and `sdui-theme.schema.json`). |
| `hardware/` | `CapabilityManager`, capability requests/results, engines (`NFC`, Bluetooth, Location, Camera, composite barcode scanner, payment). |
| `image/`, `logging/` | Coil image loader (25% memory + 100 MB disk cache), in-memory `AppLog` ring buffer (500 lines), platform log/file exporters. |
| platform source sets | `androidMain` (encrypted stores, CIO engine, hardware engines, file saver, theme), `desktopMain` (Java Preferences, CIO, file saver), `iosMain` (NSUserDefaults, Darwin), `wasmJsMain` (localStorage, JS engine, browser file saver/exporter). |

## Backend

`backend/` is a small Ktor service:

- `Security.kt` — JWT auth (`AUTH_JWT`), `/auth/login` (bcrypt passwords,
  rate-limited per IP), `/hello` (protected), `/.well-known/jwks.json`.
- `Routing.kt` — demo routes and `/profile/{id}` (GET, `PUT /profile/{id}/create`,
  `GET /profile/{id}/createGET`), responses validated against the shared JSON
  Schema in tests.
- `data/` — `ProfileRepository` with an in-memory test implementation and a
  MongoDB driver implementation (`MONGODB`, `MONGODB_DATABASE`).
- Models live in `model/` (`TokenResponse`, `BackendError`, `UserLogin`,
  `UserProfile`, `RouteTokenResponse`); serialization uses `encodeDefaults=true`.

## Wire model in brief

- **Pages** are recursive `AppComponent` JSON: `id`, `type`, optional `action`,
  `style`, `data`, `dataKey`, `label`, `live`, `validation`, `visibleWhen`,
  `visibleEquals`, `options`, `selectGroup`, `applyToSelection`, `islandRoute`,
  `title`, `refreshSeconds`, `cacheSeconds`, `children`. The complete contract
  is [schema/sdui-page.schema.json](../schema/sdui-page.schema.json).
- **Actions** carry one or more verbs (`click`, `navigate`, `download`,
  `request`, `toast`, `dialog`, `bottomSheet`, `select`), optional `keys` and
  `payload`. Navigation payloads are merged into page data for the next request.
- **Page data** is a `Map<String, JsonElement>` keyed by component ids/`dataKey`;
  values are strings/numbers/booleans (or raw JSON from capability results),
  carried back by `keys` (null = all registered values).
- **Capabilities** (`NFC`, `BLUETOOTH`, `LOCATION`, `CAMERA`, `BARCODE_SCANNER`,
  `PAYMENT`) are requested by actions, executed through `CapabilityManager`, and
  stored under `resultKey` (default request id) so the next request sees them.
- **Live pages** subscribe to `/events/<name>` (`notification`/`warehouse` SSE
  events); **islands** fetch their `islandRoute` independently; **auto-refresh**
  re-fetches after `refreshSeconds`; **offline cache** shows a saved page for
  `cacheSeconds` when the server is unreachable.
- **Responsive**: `GRID` `data` = `phone:tablet:expanded` columns resolved
  locally from width dp; `X-SDUI-Viewport` lets the server restructure pages by
  `ViewportBucket` (`compact < 600dp`, `medium < 840dp`, `expanded`).
- **Versioning**: server `2026.12.2`, API `3`, minimum client API `3`; requests
  with an older client API get `426` with `VersionMismatch`.

## Caching layers

| Layer | What | Key / lifetime |
| --- | --- | --- |
| Server static pages | `CachedPage`/`LocalizedPage` bytes | built once per route/language; validated once |
| Server dynamic responses | `PageRenderer` validated UTF-8 bytes | key: path, raw body + JSON flag, language, viewport, structured identity, variant, backend revision; 256 entries in two 128-entry generations; no time bucket; bypass external backends/>512-char bodies |
| Server schema validation | Validated page JSON signature -> exact string | bounded 128 entries; sampled signature selects candidate, exact `String.equals` hit; invalid never cached |
| Server JWT verification + identity | `CachedJwtVerifier` + `JwtAuthenticator` | decoded signature until `exp + 3s` (512); parsed claims by raw header until `exp + 3s` (512); invalid/no-expiry never cached |
| Server auth header/request body | call attributes | Authorization header read once per call; raw body read once; parsed page data memoized per call |
| Server backend reads | `BackendReadCache` reference data only | per app + method + args; TTL `AppCaches` (`SDUI_CACHE_<APP>_BACKEND_SECONDS`) |
| Server messages | `Messages` property bundles | once per language |
| Server client TTL | `cacheSeconds` in page JSON | page override, else app policy (`SDUI_CACHE_<APP>_CLIENT_SECONDS`) |
| Client offline copy | `PageCache` (LRU 32 routes) | shown for page `cacheSeconds`; keyed by route+payload |
| Client image cache | Coil `ImageLoader` | memory 25% of app memory + 100 MB disk |
| Client app log | `AppLog` ring buffer | last 500 lines |

## Security and operations

- JWTs are self-contained RS256 tokens verified locally (no JWKS round trip on
  the request path; `/.well-known/jwks.json` publishes the matching JWKS).
  Roles and paid-module licenses are signed claims; the license gate is
  enforced server-side on every content path.
- Passwords are bcrypt-hashed in the backend; login is rate-limited per IP
  (`AUTH_RATE_LIMIT_PER_MIN`, default 20/min, per instance). Responses carry
  `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer`, and a friendly `BackendError` envelope that
  never leaks internals. Request ids flow through logs, headers and error bodies.
- Optional Zipkin tracing (`ZIPKIN_URL`) exports one span per request; unset
  means zero overhead.
- Deployment: the server is stateless (replicas behind Caddy, see
  [scaling.md](scaling.md)); the Vercel service uses `server/Dockerfile`;
  Android APKs are built by CI and signed for `v*` tags.

## Extension points

- **New page**: add a ViewModel + View + one route, then tests, snapshots and
  schema validation — see [adding-a-page.md](adding-a-page.md).
- **SWT/Tabris backend UI**: compile Java/Tabris `AbstractPage` classes or SWT
  widget trees into native SDUI pages with the headless runtime and bridge —
  see [swt-tabris-pipeline.md](swt-tabris-pipeline.md).
- **New protocol field/component**: update `schema/sdui-page.schema.json` and
  the server DSL/model; the server tests, snapshots, backend tests and client
  embedded schema all enforce the contract ([schema.md](schema.md)).
- **Custom widget without protocol changes**: emit `Custom("name")` from the
  server and register `ComponentRegistry.registerCustom("name")` on the client.
- **Theme**: edit `server/src/main/resources/theme.json` (or set `THEME_FILE`);
  the client applies `light`/`dark` colors, `fontScale`, and `displayMode`.
- **Backend**: implement `BackendApi` or set `BACKEND_HOST` for
  `HttpBackendApi`; add cheap reference reads to `CachedBackendApi` only when
  staleness is acceptable.
