# SWT / Tabris backend UI → native device pipeline

The `tabris/` folder ships a headless **SWT/Tabris compatibility runtime** and a compiler
that turns backend-defined SWT/Tabris widget trees into the same SDUI page JSON
the native Compose client renders on Android, desktop, iOS and web. A backend
can keep writing Java SWT/Tabris pages (`AbstractPage.createContent`, widgets,
layouts, `GridData`, NLS bundles) while the device shows real native controls
instead of a web view or a Java desktop frame.

## Pipeline at a glance

```text
 SWT/Tabris Java pages  ──compile─┐
 SWT/Tabris widget tree  ─────────┼─► SwtNode tree ─► SwtToSdui ─► SDUI page JSON ─► native client
 SWT tree JSON snapshot  ─────────┤   (neutral)        (compiler)    (schema-valid)   (Compose)
 live SWT/Tabris objects ─reflect─┘
```

| Stage | Code |
| --- | --- |
| Headless SWT/Tabris API | `tabris/src/jvm/kotlin/org/eclipse/swt/`, `.../com/eclipsesource/tabris/ui/`, `.../org/eclipse/osgi/util/NLS.kt` |
| Neutral tree and reflection adapter | `tabris/src/jvm/kotlin/sdui_frontend/swtbridge/SwtModel.kt` |
| Layout/widget compiler to SDUI | `tabris/src/jvm/kotlin/sdui_frontend/swtbridge/SwtToSdui.kt` |
| Stateful request runtime (inputs + listeners) | `tabris/src/jvm/kotlin/sdui_frontend/swtbridge/SwtRuntime.kt` |
| Java source / JSON CLI pipeline | `tabris/src/jvm/kotlin/sdui_frontend/swtbridge/SwtPipeline.kt`, `scripts/swt-tabris-pipeline.sh` |
| Demo page, generated page store and routes | `tabris/src/jvm/kotlin/sdui_frontend/swtbridge/SwtPages.kt`, `/content/swt`, `/content/swt/{name}` |
| JSON Schema 2020-12 contract | `tabris/schema/tabris-ui.schema.json` (`GET /schema/tabris-ui.schema.json`) |
| Server Draft 2020-12 validator | `tabris/src/jvm/kotlin/nyx/tabris/schema/TabrisSchemaValidator.kt` (networknt) |
| Shared/Android Draft 2020-12 validator | `tabris/src/commonMain/kotlin/nyx/tabris/schema/TabrisSchemaValidator.kt` (optimumcode, compiled into `client/shared`) |

## Quick start

Compile the example Tabris page and install the generated page into the server:

```bash
./scripts/swt-tabris-pipeline.sh \
  --source tabris/examples/garden/src \
  --out tabris/resources/swt-pages \
  --lang en
# plant  swt/plant  Garden plants
```

`tabris/examples/garden/src/com/example/garden/PlantPage.java` is ordinary
Tabris/SWT Java: it extends `AbstractPage`, sets `GridLayout`, creates
`Label`, `Text`, `Combo`, `Button`, `ProgressBar` widgets and loads texts with
`Messages extends NLS` from `messages.properties` / `messages_de.properties`.
`--lang de` produces the German page from the same source.

Convert a serialized SWT tree instead (for producers that already emit a tree
snapshot):

```bash
./scripts/swt-tabris-pipeline.sh --in page.json --out page.sdui.json --route swt/demo --title "My page"
```

Serve generated pages on the server:
- Bundled pages live in `tabris/resources/swt-pages/<name>.json` and
  are served at `/content/swt/<name>` (the example is `/content/swt/plant`).
- Point `SDUI_SWT_PAGES_DIR` at a directory of `<name>.json` files to serve
  freshly generated pages without rebuilding the server.
- `/content/swt` is a stateful demo written with the SWT/Tabris compatibility
  API (`SwtDemoPage`). It shows form inputs, a checkbox, a progress bar and two
  buttons; clicking **Water plants** runs the backend `SelectionListener`,
  increments the counter, preserves the submitted fields and re-renders the
  native page. **Open Java/Tabris page** navigates to the pipeline-generated
  `swt/plant` page.

The server exposes an `SWT / Tabris bridge` app tile on the home screen. The
same page JSON can be rendered in the deterministic previews:

```bash
python3 scripts/preview-ui.py --label swt --only swt --sizes 390x1600,1280x1000
```

## JSON Schema 2020-12

Tabris UI definitions are also a first-class JSON Schema Draft 2020-12
contract (`tabris/schema/tabris-ui.schema.json`) covering `SwtPage`,
`SwtNode`, layouts, layout data and page actions.

- **Server:** `tabris/src/jvm/kotlin/...` is compiled into the server build and
  `SwtPipeline.convertJson` calls `TabrisSchemaValidator.requireValid(text)`
  (networknt `SpecVersion.V202012`) before parsing a tree JSON. The schema is
  bundled into resources and served at `GET /schema/tabris-ui.schema.json`.
- **Android app / shared client:** `client/shared` compiles
  `tabris/src/commonMain/kotlin` and embeds the same schema through
  `generateSduiSchemas`; `nyx.tabris.schema.TabrisSchemaValidator` uses
  optimumcode `SchemaType.DRAFT_2020_12` on Android, desktop, iOS and web.
  The Android app inherits it through `client/shared`, and every
  Tabris-generated SDUI page is additionally validated against the embedded
  Draft 2020-12 SDUI page schema by `SduiSchemaValidator` before rendering.

The folder layout is documented in [tabris/README.md](../tabris/README.md).

## Three ways to feed it

1. **Java / Tabris source (CLI).** `SwtPipeline.compileAndRender` compiles the
   `.java` files with `javac` against the server jar's compatibility runtime
   (plus any `--classpath` dependencies), copies `.properties`/image resources,
   instantiates every `AbstractPage` subclass, calls `createContent(shell,
   PageData())` and translates the recorded widget tree. `--page <FQCN>`
   restricts which page classes run; otherwise every concrete `AbstractPage`
   subclass is discovered. `NLS.initializeMessages` loads the selected language
   bundle (`--lang`).
2. **SWT/Tabris widget tree JSON.** A file containing a `SwtNode` (or a
   `SwtPage` with `root`) is converted directly with `--in`.
3. **Runtime bridge for live backend pages.**
   - Build a tree with a headless `Shell` from `org.eclipse.swt.widgets.*`
     (or pass an object graph read by `SwtNodeMapper.fromExternal` through
     reflection, e.g. real SWT/Tabris objects on a backend classpath) and call
     `SwtPage.toSdui()` / `SwtRuntime.render`.
   - `SwtRuntime.render(route, input, build = { shell })` preserves form values
     across requests, applies submitted keys to widgets before dispatching the
     selected event, runs `SelectionListener`s on the backend (widget changes
     are kept; model-only changes trigger a rebuild), and returns the validated
     native page tree. `SwtDemoPage` is a complete example.

## Widget and layout mapping

| SWT / Tabris | Native SDUI |
| --- | --- |
| `Shell` title, `Group` title | `pageHeader` (tinted header, top-bar title), `card` + `sectionTitle` |
| `Composite` + `FillLayout`, `RowLayout`, `GridLayout`, `StackLayout`, `FormLayout` | `Column`, `Row`, responsive `Grid`, weighted rows; `GridData` spans/exclude, `RowData` width hints, stack top control |
| `Label` / `CLabel` (style, font, colour, `SWT.SEPARATOR`, image) | `Text` with style role/title/caption, `Divider`, `Image`; image-only labels become `Image` |
| `Button` `PUSH` | native button (`accentButton`) |
| `Button` `CHECK` / `TOGGLE` / `RADIO` | `Checkbox` / `Switch` / `RadioGroup` |
| `Text` (single/multi/read-only/search, message, text) | `TextField` bound to the page-data key, paired `Label` becomes the field label |
| `Combo` / `CCombo` | `Dropdown` with items and selected option |
| `DateTime` | `DatePicker` (ISO date) |
| `Scale` / `Slider` / `Spinner` | `Slider` with min/max/value/step |
| `ProgressBar` | `Progress` |
| `List` | `RadioGroup` (single) or `Checkbox` rows (multi) |
| `Table` / `TableColumn` / `TableItem` | SDUI `Table` with columns and rows |
| `TabFolder` / `TabItem` | titled sections with each tab's content |
| `Link` | tappable primary `Text` |
| `Canvas` | child layout or a sized placeholder/image |
| `SWT.BOLD` / font height / foreground/background | native bold/font-size/token/text colours; card background for containers |
| Grid layout two-column label + field rows | native stacked field rows; spans become full-width rows; tile grids become responsive `Grid` |

Inputs are bound to page-data keys. A widget's key is `sdui-key` /
`sdui-id`, otherwise a deterministic `swt-<kind>-<path>` key. Every generated
button/link action carries all input keys back to the server under
`__swt_event=<widget-id>` so the same route can run the matching SWT listener.

Custom widget data attributes (`Widget.setData`):

| Key | Effect |
| --- | --- |
| `sdui-id` / `sdui-event` | Stable event key sent as `__swt_event` |
| `sdui-key` / `key` | Page-data key for an input widget |
| `sdui-route` | Navigate to this route instead of round-tripping the event |
| `sdui-download` | Download route instead of another action |
| `sdui-toast` | Show a toast instead of another action |
| `sdui-action` | `toast:<text>`, `navigate:<route>` or `download:<route>` |
| `sdui-label` / `label` | Explicit field/button label |
| `sdui-role` | `title`, `section`, `caption` styling on labels |
| `sdui-card` | Render a nested composite as a card |
| `sdui-subtitle` | Header subtitle on the shell |
| `sdui-actions` | `List<SwtPageAction>` for header buttons |

## Scope and limits

- The compatibility runtime is headless: it records widgets/layout/listeners
  and does not open windows or paint on a display. Drawing (`GC`, custom
  Canvas paint), browser widgets, drag-and-drop and native menus are outside
  the translated subset; use `sdui-*` data attributes or SDUI widgets directly
  for those.
- `javac` compilation needs a JDK (the server build already requires JDK 21).
  Extra app libraries can be supplied with repeated `--classpath` options.
- Text properties are read from UTF-8 `.properties` files through `NLS`.
  Images work from URLs (`http(s)://`); local file paths are passed through as
  URLs, so host them behind the server or use remote URLs for device rendering.
- Static pipeline output renders natively and preserves form data, but its
  backend listeners cannot run unless the page is served by a live runtime
  (`SwtRuntime.render` / `SwtDemoPage`) with the compiled page code. The
  pipeline emits round-trip events for every button so a backend can wire the
  route when it wants live behaviour.

## Verification

`server/src/test/kotlin/sdui_frontend/SwtBridgeTest.kt`,
`SwtPipelineTest.kt`, `SwtReflectionTest.kt` and `SwtPagesE2ETest.kt` cover the
compiler, reflection adapter, Java source pipeline (including the German
bundle and bundled `plant.json`), stateful listener round-trips, schema
validation and the HTTP routes. Run `cd server && ./gradlew test`; the
`ProtocolContractTest` also validates the SWT pages in English and German.
