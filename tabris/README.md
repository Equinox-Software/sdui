# Tabris backend-UI module

The `tabris/` folder holds the SWT/Tabris backend-UI compatibility runtime,
the compiler/bridge to native SDUI, the example Tabris page and its JSON
Schema (Draft 2020-12). The folder is shared by the server (JVM) and the
client (Kotlin Multiplatform, including the Android app):

```text
tabris/
  schema/tabris-ui.schema.json          # Draft 2020-12 contract for SwtPage/SwtNode JSON
  src/jvm/kotlin/                       # compiled into server/ (Gradle source dir)
    org/eclipse/swt/...                 # headless SWT compatibility runtime
    com/eclipsesource/tabris/ui/...     # headless Tabris AbstractPage/PageData/UI
    org/eclipse/osgi/util/NLS.kt        # .properties resource bundles
    sdui_frontend/swtbridge/            # SwtNode model, SwtToSdui compiler, runtime, CLI, routes
    nyx/tabris/schema/TabrisSchemaValidator.kt  # server Draft 2020-12 validator (networknt)
  src/commonMain/kotlin/                # compiled into client/shared/ (Android, desktop, iOS, web)
    nyx/tabris/schema/TabrisSchemaValidator.kt  # shared Draft 2020-12 validator (optimumcode)
  resources/swt-pages/plant.json        # generated example page served at /content/swt/plant
  examples/garden/src/                  # Tabris/SWT Java example (PlantPage, NLS Messages)
```

## JSON Schema 2020

`tabris/schema/tabris-ui.schema.json` uses
`https://json-schema.org/draft/2020-12/schema` and validates Tabris/SWT UI
definitions before the pipeline parses them.

- **Server:** `server/build.gradle.kts` compiles `tabris/src/jvm/kotlin` and
  bundles `tabris/schema` + `tabris/resources`; the server validates tree JSON
  with `nyx.tabris.schema.TabrisSchemaValidator` (networknt `V202012`) in the
  pipeline and serves the schema at `GET /schema/tabris-ui.schema.json`.
- **Android app / client shared:** `client/shared/build.gradle.kts` compiles
  `tabris/src/commonMain/kotlin` and embeds the same schema via the
  `generateSduiSchemas` task (`TabrisSchemas.ui`); `TabrisSchemaValidator`
  compiles it with `SchemaType.DRAFT_2020_12` (optimumcode `json-schema-validator`)
  for Android, desktop, iOS and wasmJs. The Android app also validates every
  Tabris-generated SDUI page against the Draft 2020-12 SDUI page schema it will
  find in its shared `SduiSchemaValidator` dependency.

Run the checks:

```bash
cd server && ./gradlew test --tests "*TabrisSchema*" --tests "*Swt*"
cd client && ./gradlew :shared:desktopTest :app:testDebugUnitTest
```

See [../docs/swt-tabris-pipeline.md](../docs/swt-tabris-pipeline.md) for the
full pipeline documentation.
