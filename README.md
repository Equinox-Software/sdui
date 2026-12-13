# SDUI monorepo

Server-driven UI: the server describes screens as component trees, the Android client renders them.

## Layout

| Path | What it is |
|---|---|
| `client/` | Android app (Jetpack Compose) rendering SDUI pages and executing hardware capability requests |
| `server/` | Ktor server serving SDUI pages, proxying auth to the backend |
| `backend/` | Ktor backend with JWT auth and profile storage (MongoDB) |
| `examples/irene/` | The original Irene demo app (`client` + `backend`), kept for reference |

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
and nested layouts open their own scope just like composables.

## Client start

On launch the app asks for the server URL. Addresses are remembered in a history list when you tap
Connect, and with the "auto connect" checkbox the app skips the dialog on the next start.

## Server-driven UI contract

- **Pages**: the server answers `GET content/{route}` with an `AppComponent` tree
  (`id`, `type`, `data`, `children`, `action`, `style`).
- **Actions**: a component action can `navigate` to another route, `click` a server action,
  or `request` a hardware capability.
- **Capabilities**: `NFC`, `BLUETOOTH`, `LOCATION`, `CAMERA`, `BARCODE_SCANNER` (Zebra DataWedge), `PAYMENT`.
  The client executes the request through `CapabilityManager` and stores the result in its page data
  under `resultKey` (or the request id), so the next request to the server carries it back.
  Android engines live in `client/.../hardware/engines`; the payment engine accepts a provider
  `PaymentGateway` adapter (for example a VR Payme SDK integration).
- **Page data**: values entered in edit-text components are sent back with the next page request,
  optionally filtered by the `keys` of the navigation action.

## Deployment

- **CI** (`.github/workflows/ci.yml`): tests backend and server, runs client tests and uploads the debug APK.
- **Server on Vercel**: `vercel.json` declares the Ktor server as a container service
  (`server/Dockerfile`). Import the repo on Vercel (`Equinox-Software/sdui`) or run `vercel deploy --prod`.
  The container listens on `$PORT` (Vercel defaults to 80), the server reads it from the environment.
- **Android**: the APK is a CI artifact; distribute it from there.
