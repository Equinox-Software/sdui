# Development

The repository contains three independent Gradle builds. Each has its own
wrapper and version catalog (`gradle/libs.versions.toml`).

## Requirements

- JDK 21 (Temurin; used by all three builds).
- Android SDK with platform `android-37.2` and build-tools for `client/`
  (`ANDROID_HOME`, e.g. `$HOME/.local/android-sdk`).
- No Node/Bun is needed for the Kotlin builds.
- Optional: [apksim](https://github.com/aglose/apksim) for headless Android
  instrumented tests, and `python3`/Podman for the agy-sandbox contribution in
  the software-factory repo (not part of sdui).
- Benchmark tooling needs `python3` (stdlib only), `cc` (or `$CC`), `curl` and
  `git`.

## Build and test commands

```sh
# backend (JWT auth, profile storage)
cd backend && ./gradlew test

# server (Ktor SDUI server)
cd server && ./gradlew test

# client (shared tests + Android unit tests; then build the APK)
cd client
ANDROID_HOME=$HOME/.local/android-sdk ./gradlew :shared:desktopTest :app:testDebugUnitTest --no-daemon
ANDROID_HOME=$HOME/.local/android-sdk ./gradlew :app:assembleDebug --no-daemon

# deterministic benchmark tooling tests (no JVM/network needed)
scripts/check-bench.sh

# full deterministic dispatcher (scripts + server + backend + client if SDK found)
scripts/check.sh --scripts-only
scripts/check.sh --all
scripts/check.sh --all --require-client

# named baseline build + paired fresh-server A/B benchmark (see docs/performance.md)
python3 scripts/build_baseline.py --ref 2fd8888 --label baseline
python3 scripts/bench-ab.py --a-dist ~/.cache/sdui-bench/baseline-dist \
  --b-dist server/build/install/sdui_frontend --warmup 3 --reps 8 --seconds 1.5

# other client targets
cd client
./gradlew :shared:run                        # desktop window
./gradlew :shared:wasmJsBrowserDistribution  # web app in shared/build/dist/wasmJs
./gradlew :shared:linkDebugFrameworkIosArm64 # macOS only (iOS targets are skipped on Linux)
```

Run heavy Gradle jobs one at a time on a shared host; the wrappers are bounded by
`gradle.properties` (`org.gradle.jvmargs`, `org.gradle.workers.max=2`, JVM
daemon memory); `--no-daemon` avoids leaving a Gradle daemon behind after a
one-off check. Configuration cache and build cache are enabled.

## Test suites

### Backend (`backend/src/test/kotlin/sdui_backend/`)

| Suite | Covers |
| --- | --- |
| `AuthServiceTest`, `AuthE2ETest`, `KeysTest` | Login success/failure, JWT claims/issuer/audience/expiry, JWKS shape, rate limiting, protected `/hello` |
| `RoutingE2ETest` | Demo routes, locations/types resources, profile lifecycle (`GET/PUT`) |
| `BsonMappingTest`, `SerializationTest` | Model serialization and MongoDB document mapping |
| `SchemaContractTest` | Login/token/error/profile payloads and serialized models against `schema/*.schema.json` |

### Server (`server/src/test/kotlin/sdui_frontend/`)

| Suite | Covers |
| --- | --- |
| `*E2ETest` (`AllPagesE2ETest`, `ExamplePagesE2ETest`, `FurniturePagesE2ETest`, `HrAndShippingTest`, `OperationsFlowsE2ETest`, `ContractE2ETest`, `GalleryPageTest`, `ArticleDetailE2ETest`, `RolesE2ETest`, `ModuleLicenseE2ETest`, `CorsPreflightTest`, `SecurityE2ETest`, `MultiInstanceE2ETest`, `VersioningE2ETest`, `PickingAndVersioningE2ETest`, `NotificationsTest`, `ServerInfoTest`, `TracingTest`, `NetworkClientTest`) | Full HTTP flows through `testApplication`: login, content pages, mutations, roles/licenses, headers, SSE, tracing, multi-instance behaviour |
| `ProtocolContractTest` | Every real page in English and German: JSON Schema validation + cross-field/semantic invariants (routes, message keys, unique keys, slider/date/table rules) |
| `ProtocolSnapshotTest` | Exact canonical JSON snapshots (`server/src/test/resources/protocol/*.json`), schema-validated |
| `SduiSchemaTest`, `ApiSchemaE2ETest` | Schema documents load, positive/negative schema cases, validation cache, `/schema/<file>` endpoint and API payload schemas over HTTP |
| `ThemeTest`, `PageCacheTest`, `ModelSerializationTest`, `UiModelTest` | Theme validation and errors, cached/localized page validation, model round-trips, DSL/ui model |
| `ViewModelTest`, `Backend/*Test`, `Cache/*Test`, `mvvm/PageInputTest`, `pages/PageCacheTest`, `ui/dsl/*` | ViewModels with fake backend, cached backend TTLs, app scopes/caches, input parsing, DSL |

### Client (`client/shared/src/commonTest`, `client/app/src/test`, `client/app/src/androidTest`)

| Suite | Covers |
| --- | --- |
| `commonTest` | Pure logic: `PageDataStore`, `PageCache`, `SduiJson`, `SduiSchemaValidator`, `ViewportBucket`/`resolveGridColumns`, charts, tables, i18n, markdown, components, capabilities |
| `shared/src/desktopTest` | `FileLogExporterTest`, `GoldenScreenshotTest` |
| `app/src/test` (Robolectric/Compose) | `MainViewModelTest`, `HttpSduiRepositoryTest`, `ComponentSerializationTest`, sign-in screen, custom components, hardware/capability UI |
| `app/src/androidTest` | `MainActivityE2ETest` — instrumented Compose UI flow on an Android runtime |

## Changing the wire contract (JSON Schema first)

The contract lives in [`schema/`](../schema) and is explained in
[schema.md](schema.md).

1. Edit the schema document first (Draft 2020-12, self-contained, no remote
   `$ref`).
2. Update server/client/backend models or pages.
3. The server validates static pages when caching and dynamic pages before
   responding; the client validates page/theme JSON before decoding; tests
   validate all real pages, snapshots, API payloads and schema edge cases.
4. Run backend + server + client suites.
5. If a page's wire shape changed intentionally, regenerate snapshots:
   ```sh
   cd server && SDUI_UPDATE_SNAPSHOTS=true ./gradlew test --tests "*ProtocolSnapshot*"
   ```
   Review the diff under `server/src/test/resources/protocol/` and commit it.
   Add new top-level apps to `ProtocolSnapshotTest` (and update its
   `SDUI_APPS.size` assertion).
6. The client's embedded schema copy (`nyx.sdui.schema.SduiSchemas`) is
   generated automatically by the `:shared:generateSduiSchemas` Gradle task
   from `schema/`; never edit it by hand.

If a client widget's visual output changed, regenerate the golden screenshot:

```sh
cd client && SDUI_UPDATE_GOLDEN=true ./gradlew :shared:desktopTest --tests "*GoldenScreenshot*"
```

## Adding a page

Follow [adding-a-page.md](adding-a-page.md): ViewModel in `viewmodel/`, pure
View in `pages/` using the SDUI DSL, route registered in `Routing.kt`, messages in
both `messages_en.properties` and `messages_de.properties`, shortcuts in the
`SDUI_APPS`/`appStyles` tables for a top-level app, then tests, snapshots and
visual checks. Prefer `respondPage` for dynamic pages and `CachedPage`/
`LocalizedPage` for static/localized pages.

## CI and releases

`.github/workflows/ci.yml`:

- `jvm-tests` matrix (`backend`, `server`): `./gradlew test` with configuration
  cache and Gradle setup.
- `android`: `:app:testDebugUnitTest :shared:desktopTest :app:assembleDebug
  --parallel --max-workers=4`, uploads `sdui-debug-apk` artifact.

`.github/workflows/release.yml` triggers on `v[0-9]*` tags (and manual
dispatch): builds `:app:assembleRelease`, derives version name/code from the
tag (`YYYY.MM.N` → code `YYYY*10000 + MM*100 + N`), aligns and signs the APK
using `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, verifies with `apksigner`, uploads
the `sdui-release-apk` artifact and publishes a GitHub Release.

Deployments: pushing `main` to `Equinox-Software/sdui` deploys the server via
Vercel (`vercel.json` + `server/Dockerfile`) and the web client where
configured. See [scaling.md](scaling.md) for multi-instance Docker setups.

## Conventions

- **Server MVVM**: ViewModels contain no SDUI DSL or Ktor types and are unit
  testable with `PageInput.of(...)`/`PageContext(messages, username, viewport)`;
  Views are pure `Messages + UiState -> AppComponent`; Routing stays a thin
  controller. Read input through `PageInput` helpers (`string`, `int`, `has`,
  `isOne`), never raw `JsonElement` in Views.
- **i18n**: every user-visible string comes from `messages_<lang>.properties`
  with matching keys in English and German; placeholders use `{0}`, `{1}` that
  `fastFormatMessage` can handle (or MessageFormat-compatible syntax).
- **Caching**: only immutable reference reads belong in `CachedBackendApi`;
  user-mutable data must never be served from `BackendReadCache`. Static pages
  use `CachedPage`/`LocalizedPage`; dynamic pages declare `pageMeta(...)` when
  they need refresh/cache metadata.
- **JSON Schema**: contracts are enforced in server runtime + tests and client
  runtime; keep `schema/` and the models in sync.
- **Client**: protocol/state logic belongs in `commonMain`; platform source
  sets only provide stores, engines, file savers, theme and entry points. Use
  `AppLog` for technical details and calm user-facing messages (with request id
  when available). Keep `sduiJson` lenient/ignore-unknown-keys for forward
  compatibility.
- **Comments**: explain non-obvious invariants or workarounds, not what the next
  line does; keep them current when changing code next to them.

## Debugging tips

- `GET /version`, `/health`, `/theme`, `/schema/<file>` are quick smoke checks;
  `SDUI_PRETTY_JSON=true` prettifies server JSON.
- Every response carries `X-Request-Id`; search the server log (MDC `requestId`)
  or the client's error report for that id.
- `GET /schema/sdui-page.schema.json` returns the exact schema the server and
  client enforce.
- On the client, `AppLog` keeps the last 500 lines; Settings → export logs or
  the error dialog's error report includes the app log + session id.
- Android instrumented tests can run without a device via apksim; see
  [visual-checks.md](visual-checks.md).
