# JSON Schema contract

The wire format of SDUI is defined by JSON Schema (Draft 2020-12) documents in
the repository's [`schema/`](../schema) directory, not by prose or plain JSON
fixtures. Every schema is self-contained (no external `$ref`) and carries its
canonical `$id` under
`https://raw.githubusercontent.com/Equinox-Software/sdui/main/schema/<file>`.

| Schema | Root | Who validates it |
| --- | --- | --- |
| `sdui-page.schema.json` | `AppComponent` page tree (content and click responses) | server (cached and dynamic pages), client (every page response), server tests |
| `sdui-theme.schema.json` | `theme.json` / `GET /theme` | server at start (`THEME_FILE` or bundled), client on `GET /theme`, tests |
| `sdui-login.schema.json` | `UserLogin` request body | backend tests |
| `sdui-token.schema.json` | backend login success response | backend tests |
| `sdui-route-token.schema.json` | SDUI server login success response | server API tests, backend tests |
| `sdui-error.schema.json` | error response body (`BackendError`) | server API tests, backend tests |
| `sdui-health.schema.json` | `GET /health` | server API tests |
| `sdui-version.schema.json` | `GET /version` | server API tests |
| `sdui-version-mismatch.schema.json` | `426 Upgrade Required` body | server API tests |
| `sdui-user-profile.schema.json` | backend profile responses | backend tests |
| `sdui-notification.schema.json` | `notification` SSE event data | schema tests |
| `sdui-warehouse-event.schema.json` | `warehouse` SSE event data | schema tests |
| `tabris-ui.schema.json` (`tabris/schema/`) | Tabris/SWT backend UI page/node tree | server pipeline (`SwtPipeline.convertJson`, served at `/schema/tabris-ui.schema.json`), shared client `TabrisSchemaValidator` (Android/desktop/iOS/web), tests |

## Page schema

`sdui-page.schema.json` validates the complete JSON an `AppComponent` tree
serializes to, recursively (including dialog `content` trees):

- **Component types**: `type` is one of the `ComponentType` enum values, with
  per-type `if`/`then` rules for required fields and data encodings:
  - `TEXT` needs `data` (non-blank unless `dataKey` is set), `BUTTON` needs a
    label and a real `action`, `IMAGE` / `IMAGE_VIEWER` need an `http(s)` URL;
  - `SLIDER` `min:max:value[:step]`, `CHECKBOX`/`SWITCH` `true`/`false`,
    `PROGRESS` `0..1`, `DATE` ISO shape, `CHART` `label=value;...` with
    `bar|line|area|pie`, `QR_CODE` binary matrix, `MAP_TRAIL` `lat,lng;...`,
    `GRID` `phone:tablet:expanded` 1..6 with children;
  - `DROPDOWN`, `CHIP_GROUP`, `RADIO_GROUP` options (non-empty, unique) and
    their bound `dataKey`; `IMAGE_SWIPER` `IMAGE` children and `dataKey`;
    `ISLAND` needs `islandRoute`; `IMAGE_CAPTURE` needs a `CAMERA` capability
    request; `SELECTABLE_ROW` needs `selectGroup`; `CUSTOM` needs a name;
  - `TABLE` data is `TableData`: columns (`key`, `title`, `kind` in
    `text|check|switch`, at least one), rows (`id`, string cells), optional
    `selectionKey`.
- **Actions**: `CAction` allows `click`, `navigate`, `select`, `keys`,
  `payload`, `request`, `download`, `dialog`, `toast`, `bottomSheet` and
  requires at least one action verb; `CapabilityRequest` has an id matching the
  capability's lowercase name and a non-empty `resultKey`; dialogs need a title
  and bottom sheets a title or message.
- **Styles**: `CStyle` padding is 2 or 4 non-negative integers, `width`/`height`
  are `-1` (fill) or positive, `fontSize` 8..48, non-negative `corner`/
  `spacing`, positive `weight`.
- **Metadata**: `id` non-empty; `dataKey`, `visibleWhen`, `live` (`/events/...`),
  `refreshSeconds`/`cacheSeconds` > 0, unknown properties rejected (a server
  typo fails the contract instead of being silently ignored).

What JSON Schema cannot express stays in
[`ProtocolContractTest`](../server/src/test/kotlin/sdui_frontend/ProtocolContractTest.kt):
slider `min < max` and value range, calendar-valid dates, selected option
membership, unique input keys / table column keys / row ids, button/action route
registries, message-key leftovers, and validation rule consistency
(`minLength <= maxLength`, compilable regexes).

## Where validation runs

- **Server** (`server/.../schema/SduiSchema.kt`, networknt
  `json-schema-validator`):
  - `ThemeSource.load` validates the theme JSON before decoding; failures name
    the offending paths and fail server start.
  - `CachedPage` validates pre-serialized pages when they are built (first
    request or test); `respondPage` validates dynamic pages before sending.
    Invalid pages fail fast with `JSON does not match schema/sdui-page.schema.json: ...`
    instead of reaching a client that cannot render them. Valid page JSON is
    remembered in a bounded 128-entry cache (`validateCached`) so repeated
    dynamic pages skip the schema walk; invalid JSON is never cached.
  - `GET /schema/<file>` serves any bundled schema document as
    `application/schema+json` (unknown names return the normal JSON error).
- **Client** (`client/shared/.../schema/SduiSchemaValidator.kt`, KMP
  `json-schema-validator`): `HttpSduiRepository` parses a page response once,
  validates the `JsonElement` against the embedded page schema, then decodes
  that same element (no second parse); violations are logged and shown as a
  calm request error. The theme response uses the same parse-once path
  (invalid themes are ignored like a missing theme). The schema files are
  embedded into `commonMain` by the `generateSduiSchemas` Gradle task from
  `schema/`, so both server and client use the exact same files on JVM,
  Android, iOS and wasmJs.
- **Backend**: `SchemaContractTest` validates login/profile payloads and
  serialized models against the shared schemas.
- **Tests**: `ProtocolContractTest` validates every real page in English and
  German, `ProtocolSnapshotTest` validates the exact snapshots, and
  `SduiSchemaTest` covers positive and negative schema cases for every document.

## Changing the contract

1. Edit the schema in `schema/` first; keep it self-contained (Draft 2020-12,
   no remote `$ref`).
2. Update the Kotlin models / DSL to match.
3. Run the three test suites:
   ```sh
   cd backend  && ./gradlew test
   cd server   && ./gradlew test
   cd client   && ./gradlew :shared:desktopTest :app:testDebugUnitTest
   ```
   New/changed page shapes may require regenerating snapshots
   (`SDUI_UPDATE_SNAPSHOTS=true ./gradlew test --tests "*ProtocolSnapshot*"`).
   The client's embedded schema is regenerated automatically by Gradle.
4. Never edit generated `SduiSchemas.kt` by hand - change `schema/` instead.
