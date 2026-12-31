# SDUI monorepo

Server-driven UI: the server describes screens as component trees, the Android client renders them.

## Layout

Example pages are reachable through `/content/index`: POS with shopping cart and payment on
delivery, delivery tracking, inhouse team tasks, warehouse inventory with pallet booking and
put-away into storage locations (Stellplatz), image loading, layout basics and hardware
capabilities.

The `tabris/` folder contains the SWT/Tabris backend-UI runtime, native bridge
and JSON Schema Draft 2020-12 contract, shared by the server and client. Java/
Tabris pages (and SWT widget trees) are compiled into the same SDUI JSON and
rendered natively by the client. See [docs/swt-tabris-pipeline.md](docs/swt-tabris-pipeline.md)
and [tabris/README.md](tabris/README.md); try the `/content/swt` demo or the
generated `/content/swt/plant` sample.

The example pages get their data from a `BackendApi`. The Vercel deployment uses
`MockBackendApi` (in-memory demo data for POS, delivery, inhouse and warehouse); when
`BACKEND_HOST` is set, `HttpBackendApi` talks to a real backend over HTTP instead.

| Path | What it is |
|---|---|
| `client/` | Kotlin Multiplatform client: `app/` is the Android app, `shared/` holds the Compose UI and logic for Android, desktop, iOS and web |
| `server/` | Ktor server serving SDUI pages, proxying auth to the backend |
| `backend/` | Ktor backend with JWT auth and profile storage (MongoDB) |
| `tabris/` | Shared SWT/Tabris compatibility runtime, native bridge and Draft 2020-12 schema/validators (compiled into `server/` and `client/shared/`) |

All Kotlin/Gradle projects are independent builds with their own Gradle wrapper and version catalog
(`gradle/libs.versions.toml`).

## Requirements

- JDK 21
- Android SDK (platform 37) for `client/`

## Build and test

```bash
# backend / server
cd backend && ./gradlew test
cd server  && ./gradlew test

# client (unit + Robolectric UI tests, then APK)
cd client && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK ends up in `client/app/build/outputs/apk/debug/`.

Visual checks on the Android emulator (and iOS Simulator notes) are documented in
[docs/visual-checks.md](docs/visual-checks.md) and automated by
`scripts/android-ui-preview.sh`.

Client platforms (all from `client/`):

```bash
./gradlew :app:assembleDebug                 # Android APK
./gradlew :shared:run                       # Desktop window
./gradlew :shared:wasmJsBrowserDistribution # Web bundle in shared/build/dist/wasmJs
./gradlew :shared:linkDebugFrameworkIosArm64  # iOS framework (macOS only)
```

## Writing pages (server)

Pages are written with a Compose-like DSL:

```kotlin
call.respond(
    Column(Modifier.padding(16).fillMaxWidth()) {
        Text("Hello")
        TextField(key = "name")             // input flows back to the server under "name"
        Text(bind = "name")                // live client-side preview of that value
        Button("Send") { carry("name"); navigate("next") }
        CapabilityButton(Capability.NFC)    // asks the client for hardware access
        LazyColumn {
            items(pages) { page -> Text(page.text) }
        }
    },
)
```

Ids are generated automatically, `Modifier` mirrors Compose (`padding`, `fillMaxWidth`, `color`, ...),
and nested layouts open their own scope just like composables. Step-by-step checklist for a new page
(route, messages, roles, tests, snapshots): [docs/adding-a-page.md](docs/adding-a-page.md). The
`gallery` app page exercises every widget, dialog, toast and bottom sheet the protocol offers.

## Client start

On launch the app asks for the server URL. Addresses are remembered in a history list when you tap
Connect, and with the "auto connect" checkbox the app skips the dialog on the next start.
The URL can also be scanned from a QR code.

After signing in, the index page shows only the apps allowed for the user's roles. The demo users
(all with `password = username`) are `admin` (everything), `pos`, `delivery`, `inhouse`, `warehouse` and `user`.
The settings button at the bottom shows the signed-in user, lets you switch the content language
(English/German), export the app logs and log out.

### Appearance, loading and errors

- **Theme**: the server reads its theme file at start (`server/src/main/resources/theme.json`, or the
  path in the `THEME_FILE` environment variable) and serves it at `GET /theme`. The client fetches it
  on connect and applies the light/dark colors; an invalid file fails the server start with a clear
  message. Without a server theme the client falls back to platform dynamic colors.
- **Dark mode**: Settings -> Appearance switches between System, Light and Dark, applies immediately
  and is remembered per device (all platforms).
- **Loading**: waiting for the backend shows the small spinner (sign-in button, page loads). If a page
  load takes longer than ~2 s - the backend is presumably waiting for its service - it escalates to a
  full-screen big spinner saying so. Live reloads behind a visible page only show a slim progress bar.
- **Errors**: failures show a calm, plain-language page - what happened and what to do next,
  with no HTTP codes, exception text or route names on screen (technical details stay in the app
  log) - and the server's request id kept small at the bottom (`Request ID: ...`). The same id is
  in the `X-Request-Id` response header, in error response bodies and in the server log (MDC), so
  a user report maps straight to the log line. Unexpected server exceptions answer with a generic
  friendly message instead of internals.

## Roles and authentication

- The backend puts the user's roles into the JWT (`roles` claim).
- The server reads the roles from the token the client sends with every content request and filters
  the app list (`server/.../pages/Apps.kt`).
- Without a `BACKEND_HOST` environment variable the server authenticates logins itself against the
  mock users (this is how the Vercel deployment runs). With `BACKEND_HOST` set it proxies to the
  backend instead.

## Server-driven UI contract

The wire format is defined by JSON Schema (Draft 2020-12) documents in
[`schema/`](schema): `sdui-page.schema.json` for the component tree,
`sdui-theme.schema.json` for themes and schemas for the JSON API payloads
(errors, login, health, version, profile, SSE events). The server and the
client validate against the same files; details and the per-layer checks are in
[docs/schema.md](docs/schema.md). The schemas are also served at
`GET /schema/<file>` (`application/schema+json`).

- **Pages**: the server answers `GET`/`POST /content/{route}` with an `AppComponent` tree
  (`id`, `type`, `data`, `children`, `action`, `style`), validated on the server
  before caching/sending and on the client before rendering.
- **Actions**: a component action can `navigate` to another route, `click` a server action,
  or `request` a hardware capability.
- **Capabilities**: `NFC`, `BLUETOOTH`, `LOCATION`, `CAMERA`, `BARCODE_SCANNER`, `PAYMENT`.
  The client executes the request through `CapabilityManager` and stores the result in its page data
  under `resultKey` (or the request id), so the next request to the server carries it back.
  Android engines live in `client/.../hardware/engines`. Barcode scanning is a composite: Zebra
  DataWedge, keyboard-wedge scanners (Honeywell guns and other HID/Bluetooth scanners), then the
  camera scanner UI (live bounding boxes, flash toggle when the device has one).
  Payments go through the Volksbank VR Payme app
  ([VrPaymeGateway](client/app/src/main/java/nyx/sdui/hardware/engines/VrPaymeGateway.kt)): VR Payme
  has no in-process SDK, so the Volksbank app must be installed and is started with an Intent
  (the contract constants live in `VrPaymeContract`).
- **Payloads**: navigation actions can carry `payload` values that the client merges into the page
  data of the next request, so buttons can drive server-side flows (add to cart, put away, ...).
- **i18n**: the example pages are localized through `Accept-Language` with message files
  (`server/src/main/resources/messages_en.properties`, `messages_de.properties`) and are cached
  per language.
- **Caching**: the client uses a shared Coil image loader with a memory cache (25% of app memory)
  and a 100 MB disk cache, so images and icons are fetched once and reused across screens.
- **Page data**: values entered in edit-text components are sent back with the next page request,
  optionally filtered by the `keys` of the navigation action.

## Security and operations

- JWTs are verified against the locally derived RSA public key (no JWKS round trip on the request
  path), including issuer, audience and expiry checks; `/.well-known/jwks.json` serves the matching
  JWKS generated from the actual key.
- Login endpoints are rate limited per IP (`AUTH_RATE_LIMIT_PER_MIN`, default 20/min), passwords are
  bcrypt-hashed, and responses carry hardened headers (`nosniff`, `DENY`, `no-referrer`).
- Every request is logged with a request id (propagated from `X-Request-ID` or generated), status,
  method, path and duration; logging runs through an async appender so I/O never blocks requests.
  Error responses carry that request id in the body too, and the client shows it to the user.
- Responses are gzip/deflate compressed and static SDUI pages are built once and pre-serialized.
- Optional distributed tracing: set `ZIPKIN_URL` (e.g. `http://zipkin:9411`) and the server exports
  one Zipkin span per request (B3 headers honoured, sampled-out upstream stays sampled out,
  `SDUI_SERVICE_NAME` overrides the service name). Unset means zero tracing overhead.

Performance work is measured with paired A/B runs, means/SD/median/95% CIs and
paired log-ratio speedups. See [docs/performance.md](docs/performance.md) for
the historical before/after table, the current optimization summary, exact
benchmark methodology (fresh managed servers, warm repeated vs `--bust`
render-path workloads, host-load/CV warnings), tuning bounds and remaining
reruns. The deterministic A/B workflow uses:

```sh
python3 scripts/build_baseline.py --ref 2fd8888 --label baseline
scripts/check-bench.sh
python3 scripts/bench-ab.py --a-dist ~/.cache/sdui-bench/baseline-dist \
  --b-dist server/build/install/sdui_frontend --warmup 3 --reps 8 --seconds 1.5
```

`scripts/bench-server.sh` remains a quick single-build smoke benchmark, not a
reproducer for historical paired tables.

## Documentation

| Page | What it covers |
| --- | --- |
| [Architecture](docs/architecture.md) | Modules, request lifecycle, layers, wire model, caching layers, security and extension points. |
| [Server](docs/server.md) | HTTP API reference, endpoints, modules/roles, configuration, caching/validation and observability. |
| [Client](docs/client.md) | KMP layout, app state flows, rendering, actions/capabilities, platform stores and tests. |
| [JSON Schema contract](docs/schema.md) | Schema files, what they enforce, where validation runs and how to change the contract. |
| [Adding a page](docs/adding-a-page.md) | MVVM checklist for a new SDUI page, localized messages, tests and snapshots. |
| [Development](docs/development.md) | Build/test commands, test suites, snapshots, CI/releases and conventions. |
| [Performance](docs/performance.md) | Benchmarks, optimizations, design trade-offs and tuning. |
| [Scaling](docs/scaling.md) | Running several server instances behind a load balancer. |
| [Visual checks](docs/visual-checks.md) | Android emulator/apksim and iOS Simulator preview and instrumented tests. |

## Deployment

- **CI** (`.github/workflows/ci.yml`): tests backend and server, runs client tests and uploads the debug APK.
- **Versioning**: calendar versioning in UTC - `YYYY.MM.N` (`v2026.12.1` = first release in December 2026).
  Pushing such a tag builds, signs and publishes the release APK.
- **Server on Vercel**: `vercel.json` declares the Ktor server as a container service
  (`server/Dockerfile`). Import the repo on Vercel (`Equinox-Software/sdui`) or run `vercel deploy --prod`.
  The container listens on `$PORT` (Vercel defaults to 80), the server reads it from the environment.
- **Android**: the APK is a CI artifact; distribute it from there.
- **Several server instances**: the server is stateless and can run as N replicas behind a load balancer -
  see [docs/scaling.md](docs/scaling.md) and the example `server/compose.yaml` + `server/Caddyfile`.
