# Pain points: sdui performance work

This is a retrospective on the performance work on `sdui` (roughly commits
`2fd8888` → `ed9f958` → `49fcb40`) and on the subagents used during that work.
It records what actually slowed the work down, where measurements were
misleading, which approaches were reverted, and where the subagents were
useful versus where they were wrong, stale or blocked.

The goal of the work was: improve performance substantially, keep behavior and
the JSON Schema contract correct, use paired A/B tests with means and
confidence intervals, and use subagents for analysis.

---

## 1. Environment and benchmarking pain points

### 1.1 Shared-host noise dominated small effects

The benchmarks ran on a shared 14-vCPU Linux host with 13 GiB RAM that also
runs several background services and other agent sessions. Load average moved
between roughly 3 and 41 during the work:

- load average was ~41/25/11 during one early A/B run;
- later it was ~30/26/18 during a run that produced 45–51% CV on the candidate;
- only some runs happened at ~3 load and produced usable tight CIs.

Effects of this:

- Static and cache-hit endpoints fluctuated by 10–50% between repetitions.
- A 2–5% optimization (for example request-ID generation or header caching)
  was often below the noise floor even with 8–12 paired repetitions.
- A candidate occasionally looked dramatically slower or faster on one
  endpoint purely because another process was active during those reps.
- The same baseline build measured ~29.5k req/s in one run and ~24.8k req/s
  in another few minutes later, before any code change to that endpoint.

Mitigation that helped: always start both builds fresh, use paired alternating
order (A/B then B/A), use logarithmic paired ratios and report CIs, and run
longer/cleaner warmups when the host was quiet. That still did not fully solve
the problem; several commits contain optimizations whose A/B result was
unresolved (`1.00×`–`1.03×` with CIs crossing 1).

### 1.2 JIT warmup created a fake "regression" and misleading ramps

Early A/B runs reused one long-lived baseline server while restarting each new
candidate build. The baseline had accumulated JIT compilation and profile
data over many benchmark runs; the candidate had only 1–2 s of warmup.

Examples of the resulting artifacts:

- `index` looked 10% slower in the lock/batch run (`0.90×`,
  `[0.84, 0.96]`) even though the response-cache candidate on that path was
  not expected to be slower. The baseline had simply been running much longer.
- In the delivery endpoint, throughput ramped across the six measured rounds:

  | Round | baseline A (req/s) | pagecache B (req/s) |
  | ---: | ---: | ---: |
  | 1 | 8,262 | 11,191 |
  | 2 | 14,038 | 25,212 |
  | 3 | 21,166 | 32,611 |
  | 4 | 32,907 | 42,129 |
  | 5 | 39,317 | 50,663 |
  | 6 | 41,971 | 56,240 |

  This was JIT compilation happening during the measured rounds, not a
  property of the change. It produced 52.8% / 46.1% CVs and a very wide
  paired CI `[1.24, 1.63]` even though the throughput nearly doubled.
- `inventory` showed the same ramp (`13.8k → 22.8k` on A and
  `34.5k → 47.6k` on B across rounds).

Mitigation: a helper script (`run-ab.sh`, kept outside the repo) restarts both
servers for every run and warms up each endpoint for 3 s on both builds. Even
with that, some endpoints (especially delivery and index) still had 7–30% CV
on noisy host periods.

### 1.3 JFR profiling distorted throughput

Flight Recorder was useful for relative hotspots, but it cut throughput
substantially:

- POS under load without JFR: ~17.8k req/s after lock/batch;
- POS under JFR: ~9.5k req/s;
- unique-page POS without JFR: ~44k req/s;
- unique-page POS under JFR: ~23.4k req/s.

That is expected for a sampling profiler, but it meant absolute throughput
numbers from profiled runs could not be compared with non-profiled runs. JFR
was only used for leaf-method percentages and stack aggregation.

### 1.4 JFR sample attribution was initially confusing

The first useful JFR analysis on the cache-hit path showed large percentages
under `CallLogging`, `MDC`, `guarded`, and `PageRenderer` frames, but those
were often ancestors on the stack rather than leaf CPU consumers. It took a
small Python stack aggregator (`jfr print` + regex over `jdk.ExecutionSample`
blocks) to separate:

- leaf method costs (`AbstractStringBuilder.ensureCapacityInternal`,
  `CharArrayBuilder.subSequence`, regex, `utf16hashCode`, etc.);
- ancestor/plugin participation (`CallLogging` 16.7%, MDC 13.9%, guarded
  17.0% of sample stacks) which is not the same as CPU spent inside the
  plugin.

One particularly misleading attribution: `kotlin.jvm.internal.Intrinsics.
throwParameterIsNullNPE` showed up repeatedly in profiles even though no NPEs
were thrown; the samples were actually in calls where JFR attributed a
safepoint/check to that method. It was a profiling artifact, not a real hot
spot.

### 1.5 Baseline binaries disappeared from the temp directory

The initial baseline distribution copy was placed in a shared temp directory
(`/tmp/opencode/sdui-build-A`). Between turns it vanished (likely cleaned by
another session or a cleanup job). Its `sdui_frontend-0.0.1.jar` hash
`63541a011eae0c68` was recorded, but the files were gone.

Recovery and fallout:

- Rebuilt the baseline from `git archive 2fd8888` into a local cache
  directory (`~/.cache/sdui-bench/baseline-src`) and ran `installDist`.
- The rebuilt jar had a different hash (`e98077fdd9f780a7`) because
  `build-info.properties` embeds a `builtAt` timestamp in the jar. That was
  harmless for behavior except `/content/index` includes build info, and the
  preflight response-size check warned `13812` vs `13811` bytes because of
  uptime/build-info string differences.
- Every step of the optimization needed its own distribution snapshot
  (`lockbatch-dist`, `pagecache-dist`, `auth-dist`, `pagedata-dist`,
  `micro1-dist`, `opt1-dist`, `rawbody-dist`, `rawbody2-dist`), because
  `server/build/install/sdui_frontend` is overwritten by each build and
  comparing against the wrong snapshot would silently measure the wrong code.

### 1.6 Preflight size mismatch on index

The A/B runner preflights each endpoint and compares response bytes. For
`/content/index` the byte count differs by 1 between runs (uptime digits and
build info). The tool emits a warning and continues; treating it as an error
would have blocked all index benchmarks. The warning was useful to notice
that index has genuinely time-dependent output.

### 1.7 Host memory / build serialization constraints

The host has ~13 GiB RAM shared by services and other sessions. Gradle and
`svelte-check`/Bun jobs are heavy and must be serialized. During this task:

- concrete builds/tests were bounded with `timeout`;
- server builds used `--no-daemon` and took typically 4–20 s;
- full server test runs took 12–33 s when no test hung (one hung run took
  1 m 13 s because of the SSE test timeout);
- memory was checked before heavy work, and no heavy Gradle job was run in
  parallel with the benchmark servers except the benchmark itself.

---

## 2. Benchmarking and statistical pain points

### 2.1 A/B runner design defects and fixes

`scripts/bench-ab.py` was added during this work. Its first versions had
several practical issues:

- **No cache-buster initially.** All dynamic endpoints hit the new response
  cache, so render-path optimizations (`toEuro`, `JsonPrimitive`, DSL
  allocation, schema validation) were invisible in A/B tests. Added `--bust`
  to both `bench-http.c` and `bench-ab.py`.
- **Query-string cache-buster was the wrong mechanism.** The first `BUST=1`
  appended `?b=<counter>` to the request path. Content handlers do not read
  query parameters, so query could be (and later was) removed from the render
  key; that would make the benchmark hit cache again and no longer measure the
  intended path. Changed `BUST=1` to send a fixed-length body
  `{"_b":"0000000000"}` with the 10 digits patched in place each request.
  Using a JSON string (not a number) avoided leading-zero invalid JSON;
  patching in place avoided rebuilding the request per request on the client.
- **Markdown meta line bug.** A literal newline inside the cache-busting
  message initially produced a stray blank/indented line; fixed.
- **No barrier/latency histogram.** The methodology subagent recommended a
  start barrier and latency percentiles; the C client has no barrier and
  reports only req/s/errors/bytes. This was left as a known limitation.
- **No true cold-cache mode.** `bench-server.sh --no-warmup` only skips the
  script's warmup; the JVM/JIT and process startup still happen. Warm-cache
  and cold-cache regimes were therefore not separately measured properly.

### 2.2 Small effects were below the noise floor

Examples of changes whose A/B result was unresolved:

| Change | Compared against | Result |
| --- | --- | --- |
| `pageData()` direct `receiveText` + JSON decode | auth build | index `0.97×` `[0.91,1.03]`, pos `0.99×` `[0.92,1.08]`, inventory `0.99×` `[0.96,1.02]`; focused pos 12-rep run `0.98×` `[0.92,1.04]` |
| Auth-header attribute cache + fast request-ID | auth build | index `0.98×`, pos `1.02×`, delivery `1.03×`, inventory `1.00×`, all CIs crossing 1 |
| `toEuro` + `JsonPrimitive` + remove query from key (unique-page mode) | micro1 build | index `0.84×` `[0.55,1.27]`, pos `1.02×` `[0.88,1.18]`, delivery `1.15×` `[0.86,1.55]`, inventory `0.99×` `[0.91,1.09]` |
| Raw-body cache key + AppScope move | opt1 build | index `1.27×` `[0.85,1.92]`, pos `0.67×` `[0.26,1.73]`, inventory `1.05×` `[1.00,1.10]` — run was extremely noisy |

For the last run, host load had risen again and individual CVs reached 38–51%.
The raw-body/AppScope change was kept based on code reasoning and targeted
tests plus earlier profile evidence, not on a resolved A/B win. The final
background benchmark attempt for this comparison failed before producing a
result file (see §5.5).

### 2.3 Changes that did resolve

The large changes did produce strong, resolved paired results:

- **Lock/batch + revision base vs baseline `2fd8888`**:
  - pos `6,079 → 17,814 req/s`, paired geo-mean **2.93×** `[2.83,3.03]`
  - delivery `12,544 → 29,103`, **2.01×** `[1.03,3.93]` (huge CV from JIT)
  - inventory `9,399 → 21,602`, **2.27×** `[1.90,2.71]`
  - index `29,521 → 26,559`, `0.90×` — later recognized as JIT/warmup bias,
    not a real regression (see §1.2)
- **Response cache vs lock/batch**:
  - pos `16,941 → 49,881`, **2.95×** `[2.80,3.10]`
  - inventory `16,166 → 36,123`, **2.24×** `[1.74,2.90]`
  - index `17,355 → 33,175`, **1.94×** `[1.62,2.32]`
  - delivery `26,277 → 36,341`, **1.42×** `[1.24,1.63]` (with high CV)
- **Auth identity cache vs pagecache** (fresh both builds, 3 s warmup,
  8 reps × 1.5 s):
  - index `53,271 → 60,921`, **1.14×** `[1.08,1.21]` resolved
  - inventory `48,378 → 54,188`, **1.12×** `[1.05,1.20]` resolved
  - pos `47,065 → 50,057`, **1.06×** `[0.98,1.15]` unresolved
  - delivery `50,802 → 61,651`, **1.25×** `[1.00,1.57]` unresolved
- **Unique-page (cache-busting) baseline vs micro1**:
  - index `25,204 → 42,427`, **1.66×** `[1.36,2.03]`
  - pos `4,744 → 39,135`, **9.00×** `[5.13,15.80]` (baseline was heavily
    affected by mutex contention)
  - delivery `10,438 → 53,306`, **5.08×** `[4.50,5.73]`
  - inventory `9,398 → 44,978`, **4.78×** `[4.61,4.97]`

### 2.4 Short-sample experiment

To fight drift, a 30-rep × 0.4 s run was attempted on the last comparison.
The background tool call failed (`Shell.NotFoundError`) before results were
written; the distribution had been built but the benchmark never produced a
results file. This illustrates another process-related pain point: long
background shell commands can be lost between tool calls/compactions.

### 2.5 Response-cache effect masks render optimizations

The response cache made repeated identical requests ~2–3× faster than
lock/batch, and nearly as fast as static cached pages. After that, render-path
optimizations (`toEuro`, `JsonPrimitive`, DSL allocation, schema validation
hash) do not show up on warm repeated requests:

- cache-hit POS ≈ 44–60k req/s;
- unique-page POS ≈ 39–45k req/s, but the unique-page profile is dominated by
  schema-validation cache hashing (see §3.4).

Measuring render-path improvements required the cache-busting mode; even then,
the unique-page workload with an ignored body field hits the validation cache
on the same JSON while still hashing the full 23 KB string.

### 2.6 `bench-ab.py` statistical implementation details

- Uses stdlib only (no numpy/scipy/wrk/hyperfine).
- Two-sided t critical values for df 1..30 plus interpolation; paired ratio
  uses `d_i = ln(B_i / A_i)` and `exp(mean ± t·SD/√R)`.
- Endpoint order is shuffled with a recorded seed; within each endpoint rounds
  alternate A-first/B-first.
- It reports arithmetic mean, sample SD, CV, 95% CI, and paired geometric
  ratio CI. It does **not** report medians or percentiles, and it treats each
  run (not each request) as the statistical sample — the methodology
  subagent explicitly recommended this.
- In noisy periods the arithmetic means still swing heavily even when the
  paired ratio CI is narrower, so both are reported.

---

## 3. Technical implementation pain points

### 3.1 Initial `Messages` optimization looked good but measured almost zero

The analysis identified synchronized `java.util.Properties` lookups as a top
hot-path problem, estimated at 10–30% throughput. Replacing `Properties` with
an immutable map, switching to `lazy` enum bundles, and adding an
allocation-light `Accept-Language` parser was implemented and unit-tested.

A/B reality:

- First version also cached language/messages/callerModules in
  `call.attributes` per request; on POS it measured **`0.98×` resolved
  slower** `[0.97,0.99]` (`6,461 → 6,329 req/s`). The extra attribute map
  puts/gets cost more than the saved lookups.
- Reverted the attribute caching; kept the immutable map and parser.
  Re-measured `messages2`: pos `1.02×` `[0.99,1.05]`, inventory `1.02×`
  `[0.98,1.07]`, index `0.96×` `[0.86,1.08]` — not resolved.
- The real bottleneck at the time was the global `MockBackendApi` mutex and
  N+1 locked inventory reads; message lookup was tiny in comparison.

Lesson: a plausible hot path from code reading can be real but negligible
relative to lock contention. Also, naive per-request attribute memoization can
be net negative.

### 3.2 `MockBackendApi` lock, N+1 reads and mutation revision

Changes:

- replaced `kotlinx.coroutines.sync.Mutex` with `ReentrantLock`;
- changed `PosViewModel` from 15+ `api.inventoryItem(id)` calls to one
  `api.inventoryItems()` call and a first-wins `buildMap` matching
  `inventoryItem(sku)` semantics;
- added `BackendApi.stateRevision` (default `-1L` for external HTTP backends)
  and `MockBackendApi` override with an `AtomicLong` incremented on every
  mutation.

Pain points:

- **Classifying all mutators.** There are 36 mutating methods in
  `MockBackendApi` (`addToCart`, `removeFromCart`, `applyDiscount`,
  `checkout`, `advanceDelivery`, `completeTask`, `createCustomer`,
  `updateCustomer`, `addCustomerNote`, `recordPayment`, `sendReminder`,
  `adjustStock`, `reserveStock`, `transferStock`, `receivePurchaseOrder`,
  `advanceWorkOrder`, `assignWorkOrder`, `reportWorkOrderIssue`,
  `scheduleService`, `startService`, `completeService`, `addTask`,
  `recordAgreement`, `reportDeliveryIssue`, `createPicking`, `claimPicking`,
  `completePicking`, `clearNotifications`, `clockIn`, `clockOut`,
  `pauseShift`, `requestLeave`, `decideLeave`, `createShipment`, `receive`,
  `putAway`). They were annotated `locked(write = true)` by a script that
  tracked the current function name; the test
  `every mutating operation bumps the backend state revision` verifies all 36,
  including `putAway` with setup inside the lambda.
- **`locked(write = true)` bumps even on early return or exception.** That is
  intentional for cache invalidation safety (an extra miss is safer than a
  stale cache hit), but it means a no-op mutation such as invalid id still
  bumps revision.
- **Tests needed setup.** `clockOut` and `pauseShift` require `clockIn`;
  `putAway` requires a received pallet; `approveLeave`/`rejectLeave` target
  `LR-2` (PENDING) in the seeded data.
- **Kotlin `return@locked` labels** survived the regex rename because the
  helper kept the old name `locked`; otherwise every early return inside the
  mutated methods would have failed to compile.
- **ReentrantLock vs coroutine suspension:** ReentrantLock blocks an OS thread
  while contended; critical sections are tiny in-memory operations, and this
  was a huge win, but it is a trade-off to keep in mind if backend operations
  become slow/blocking.

### 3.3 Dynamic-page response cache correctness

The render cache (`PageRenderer` in `pages/PageCache.kt`) was the largest
single architecture change and produced the most subtle correctness work:

- Key fields evolved:
  1. initially path + query + method + parsed `PageInput` string + language +
     viewport + full `Authorization` header + variant + backend revision +
     one-second time bucket;
  2. query string was later removed (no content handler reads it; SSE is not
     cached), which also removed a key field/allocation;
  3. parsed `PageInput` string was later replaced by the raw request body text
     (safe: different body text is at worst a cache miss, never a wrong hit).
- **Identity in the key** uses the raw Authorization header (not parsed
  claims). That is safe but means a new token for the same user misses old
  entries; tests in `PageCacheTest` probe that `Bearer one` and `Bearer two`
  isolate.
- **Time dependence is real.**
  - `/content/index` shows `ServerRuntime.uptimeText()`. Its displayed seconds
    change aligned to server start fractional seconds, not to wall-clock whole
    seconds. A pure one-second bucket could serve an uptime value from up to
    one second early across the boundary. Fixed by passing
    `variant = runtime.uptimeText()` for index.
  - `/content/inhouse/time` shows live worked minutes derived from
    `Instant.now()`. It was left uncached (uses `respondPage` directly)
    rather than risking sub-second minute-boundary staleness.
  - Other pages have clock-derived only on mutations; revision covers them.
- **Mutation during render must not be cached.** If a page build mutates the
  backend (for example `notifications/clear`, or customer creation redirect,
  or any input-triggered mutation), `backend.stateRevision` changes during
  `build()`. The renderer re-checks revision after building and only stores
  if unchanged. A test (`page renderer never caches a request that mutates
  the backend`) sends a mutating request twice and asserts the stock
  increments both times and cache stays empty.
- **External HTTP backends bypass caching.** `BackendApi.stateRevision`
  defaults to `-1`; `PageRenderer` falls back to `respondPage(build())`.
  `CachedBackendApi` uses Kotlin `by inner` delegation so it forwards the
  revision automatically.
- **Bounded cache eviction:** `ConcurrentHashMap` capped at 256 entries and
  `cache.clear()` when full. Clear-all is simple and lock-free but can cause
  a thundering-herd refresh burst on mixed unique inputs; not changed yet.
- **Index handler closure/state:** The cache check happens before `build()`,
  so `homeViewModel.uiState(...)` and `call.roles()/callerModules()` are
  skipped on hits. The variant `runtime.uptimeText()` is computed before the
  cache lookup on every index request (cheap).
- **Test expectation mistakes:** While writing `PageCacheTest`, stock was
  initially expected as `"stock 7"` instead of `"stock 8"` (two increments
  from initial 6), and render counts were off by one after adding a
  non-empty-body probe variant. These were fixed by reading the test
  assertions against actual semantics.

### 3.4 Schema validation cache's full-JSON hash became 25% of unique-path CPU

After response caching and auth caching, a JFR profile of the cache-busting
unique-page POS workload showed:

- `jdk.internal.util.ArraysSupport.utf16hashCode`: **370 / 1,478 samples =
  25.03%**;
- stack context was exactly:

  `String.hashCode ← ConcurrentHashMap.get ← ConcurrentHashMap.containsKey ←
  SduiSchemaDocument.validateCached ← SduiSchemaDocument.requireValid ←
  PageRenderer.respond`

- `StringUTF16.toBytes`: 68 samples (4.60%);
- `JsonToStringWriter.writeQuoted`: 42 (2.84%);
- `String.encodeUTF8_UTF16`: 39 (2.64%).

Every unique-body request missed the response cache, re-serialized the
identical page JSON, and `validateCached` hashed the entire newly allocated
23 KB string to check the validation cache. The `ConcurrentHashMap` lookup
was ~1.3 µs per call in a standalone microbenchmark (`String.hashCode` vs
`String.equals` both scan the full string; mapGet warmed to ~1.3 µs).

Why this was not trivially fixed:

- Using a cheaper non-unique fingerprint (length/sample chars) as a key would
  risk false validation hits unless an exact equality check is still done,
  which scans the string anyway.
- Hashing over bytes/CRC/xxHash still scans all bytes; exact verification
  still needed.
- Replacing `ConcurrentHashMap` with a synchronized LRU would serialize
  validation lookups under concurrency.
- Clear-all eviction at 128 entries avoids locks but loses hot entries after
  churn; a two-generation cache doubles hash work on misses.
- Response-cache hits skip validation entirely, so this mostly affects
  unique/mutating page states and the artificial ignored-field bust workload.

This remains an unresolved hotspot and the main lesson from the unique-page
profile.

### 3.5 `pageData()` behavior and content-type edge cases

To move body parsing off the cache-hit path, `pageData()` and
`PageRenderer` were changed twice:

1. **Direct parse attempt (reverted):** Read body via `receiveText()`, check
   `ContentType.Application.Json` with `ContentType.parse(...).match(...)`,
   skip decode for `"{}"`, else `pageJson.decodeFromString<Map<String,
   JsonElement>>`. A/B showed no gain (`0.97×`–`1.06×`, focused pos `0.98×`),
   so it was reverted to keep the smaller diff.
2. **Raw body cache key (kept):** Store raw request body string once in a
   call attribute; `PageRenderer` keys the cache by raw body text (bounded to
   512 chars) and only parses JSON inside `pageData()` on a cache miss.
   `pageData()` still preserves old behavior:
   - no body / `Content-Length: 0` / no Content-Length and no
     Transfer-Encoding → `emptyMap()`;
   - empty body or exact `"{}"` → `emptyMap()`;
   - non-JSON Content-Type or malformed/non-object JSON → `emptyMap()`;
   - valid JSON object with `application/json` (including charset) → map.

Pain points encountered:

- Probing the old server showed that POST `/content/e` with a JSON body but
  **missing or `text/plain` Content-Type** returned **500**, not 200/empty,
  because `pageData()` returned emptyMap → `Text("")` failed the schema
  regex `\\S` for non-empty text data. This confirmed that content-type
  gating had to be preserved; direct parsing of text/plain bodies would have
  changed behavior.
- `import io.ktor.http.match` does not exist — `match` is a member on
  `ContentType`, so the import line failed compile with
  `Unresolved reference 'match'`.
- `pageData()` stores parsed map in `call.attributes` using an
  `AttributeKey<Map<String, JsonElement>>`; body reading is also memoized
  with `AttributeKey<String>`. Ktor attributes cannot store null, so absence
  is represented by no entry rather than a cached null.

### 3.6 Moving `AppScope` out of the request guard

`Routing.kt` previously wrapped every content handler in
`withContext(AppScope(AppCaches.appForModule(module) ?: "default"))`, even
static cached pages and response-cache hits that never touch a backend.
Moved the scope to `PageRenderer` only around cache-miss `build()`:

- audited all content handlers remaining on direct `respondPage`:
  `notifications/clear`, `inhouse/time`, `contract/pdf`,
  `revenue/export` — none call `CachedBackendApi`'s cached reference reads
  (`products`, `suppliers`, `employees`, `boxTypes`, `shippingProviders`), so
  they do not need `AppScope`;
- risk noted: if a future non-`PageRenderer` content handler calls a cached
  reference read, `BackendReadCache.currentApp()` will see no app scope and
  bypass the cache. This should be documented or enforced when adding routes.

### 3.7 `toEuro()` locale parity

`String.format("%.2f €", cents / 100.0)` used the default JVM locale. The
replacement formats integer cents directly with a cached
`DecimalFormatSymbols` state and falls back to `String.format` for locales
whose numbering/sign conventions are not common ASCII:

- fast path only if `zeroDigit == '0'`, `minusSign == '-'`, and decimal
  separator is `.` or `,`;
- `Int.MIN_VALUE` handled through `toLong()`;
- threads isolate locale state via `ThreadLocal`, and the state refreshes when
  `Locale.getDefault()` changes;
- tests compare old vs new across `Int.MIN_VALUE`, `Int.MAX_VALUE`, boundary
  values, 500 random ints, and 16 locales including `ar_EG`, `fa_IR`,
  `hi_IN`, `Locale.ROOT`.

The A/B test of this change was unresolved due host noise; the change is
covered by parity tests and removes `Formatter` construction on price-heavy
pages.

### 3.8 `JsonPrimitive` migration

`TopLevelWidget` and CPage primitives used
`Json.encodeToJsonElement(text)` per widget; replaced with
`JsonPrimitive(...)`. Pain points:

- `CPage.kt` still needs `Json` and `encodeToJsonElement` for `CList`,
  `CMapStr`, `CMap` branches, so imports are mixed;
- protocol snapshot tests verify serialized output; `ProtocolSnapshotTest`,
  `SduiDslTest`, `ViewModelTest` passed;
- `JsonPrimitive` changes allocation/call path but not JSON bytes.

### 3.9 Response wire defaults / lazy children not attempted

The second analysis subagent suggested `encodeDefaults = false` and making
`AppComponent.children` default null / lazily initialized to omit
`"children":[]`, `"payload":{}`, `"parameters":{}` from JSON. Investigation:

- Schema allows omitted `children` for most component types (required only
  together with non-empty data for grid/swiper-style types), payload and
  parameters are optional, and client models default `children=null`,
  `payload=emptyMap()`.
- Snapshot counts showed many empty children (pretty snapshots: index 63,
  gallery 113, images 23, capabilities 26) plus empty payloads/parameters.
- Risk: this changes the public wire JSON and protocol snapshots; older
  deployed clients could in principle differ; it requires regenerating
  `server/src/test/resources/protocol/*.json` and careful cross-platform
  client tests. It was left undone pending a deliberate protocol decision.

---

## 4. Framework, Ktor and Kotlin pitfalls

### 4.1 Ktor JWT authentication was far more expensive than it looked

JFR on cache-hit requests revealed:

- `HttpAuthHeader.Single.<init>` runs `token68Pattern.matches(blob)` — a
  regex over the whole ~700-char compact JWT — on every request;
- `HttpAuthHeaderKt.parseAuthorizationHeader` calls it after scheme parsing;
- Ktor `verifyAndValidate` calls `parsePayload(decodedJWT)` on every request,
  which base64-decodes and runs Jackson `PayloadDeserializer` even when the
  RSA verify cache hits;
- `JsonNodeClaim.asList` / `JsonNodeClaim` and `TypeFactory._fromAny` showed
  up from claim conversion per request.
- Together, header parsing + payload parse was ~17% of samples on a cache-hit
  profile (11.6% parseAuthorizationHeader with 6.2% Single regex, 5.2%
  parsePayload).

Attempt to keep Ktor's `authenticate` with a custom `authHeader` cache:

- `authHeader { call -> ... }` exists on Ktor `jwt` config, and returning a
  cached `HttpAuthHeader.Single` would avoid re-running regex on repeated
  token strings.
- But `HttpAuthHeader.Single` is a final class and Ktor's `getBlob` checks
  `header instanceof HttpAuthHeader.Single`, so a custom `HttpAuthHeader`
  subclass cannot substitute without losing the verifier's blob extraction.

Final approach: replaced Ktor JWT authentication on content routes, `/hello`
and SSE with `JwtAuthenticator`:

- caches `AuthenticatedUser(username, roles, licenses, expiresAtMillis)` by
  raw Authorization header string until `exp + 3 s` leeway;
- parses Bearer header without regex: skip leading whitespace, require scheme
  exactly 6 chars equal ignore-case to `"Bearer"`, skip whitespace, trim
  trailing whitespace; invalid/missing blob returns null;
- calls `CachedJwtVerifier` (auth0 RSA verify) only on identity-cache miss;
- verifies `expiresAt != null` and non-blank username, matching old `validate`;
- roles default `setOf("user")`, licenses remain nullable so the existing
  `allowAnonymousModules` fallback remains exact;
- malformed claim conversion fails closed to `emptySet()`;
- bounded by `maxEntries` (default 512) with expired prune then clear.

### 4.2 Preserving Ktor optional-auth semantics

A curl matrix had to be captured against the old build before rewriting auth:

| Request | Old response |
| --- | --- |
| `/content/a` no Authorization | 200 anonymous |
| `/content/a` `Bearer garbage` | 401, `WWW-Authenticate: Bearer realm=...` |
| `/content/a` `Basic abc` | 401 |
| `/content/a` `Bearer ` (empty) | 401 |
| `/content/a` `bearer <valid>` | 200 |
| `/content/a` `  Bearer   <valid>  ` | 200 |
| `/hello` no token / garbage / Basic | 401 with same challenge header |
| `/events/notifications` no token | 401 |

Notable semantics:

- optional auth on content only stays anonymous when the Authorization header
  is **absent**; any present invalid/non-Bearer header is challenged 401;
- challenge has an empty body and header exactly `Bearer realm=<realm>` (no
  quotes in this Ktor version);
- `/hello` now uses `AuthenticatedUser.expiresAtMillis` directly rather than
  Ktor `JWTPrincipal`.

### 4.3 SSE route interceptor resolved to the wrong `intercept`

After removing `authenticate(AUTH_JWT) { sse(...) }`, the SSE routes needed an
auth check. First attempt inside routing:

```kotlin
route("events") {
    intercept(ApplicationCallPipeline.Call) {
        if (authenticator.require(call) == null) finish()
    }
    sse("/notifications") { ... }
    sse("/warehouse") { ... }
}
```

Result: no token got **200 text/event-stream** instead of 401, and
`SecurityE2ETest > live event streams require a token` hung for 1 minute
(`UncompletedCoroutinesError: After waiting for 1m, the test body did not run
to completion`) because the SSE stream stayed open.

Root cause found by decompiling the compiled `RoutingKt`:

- `intercept(ApplicationCallPipeline.Call)` resolved to the outer
  `Application.intercept` member (member of the outer receiver wins) instead
  of the `Route.intercept` extension in `io.ktor.server.routing`;
- the interceptor was installed globally at an application pipeline phase
  that effectively never ran for the resolved SSE route.

Fix:

```kotlin
val events = route("events") {}
events.intercept(ApplicationCallPipeline.Call) {
    if (authenticator.require(call) == null) finish()
}
events.sse("/notifications") { ... }
events.sse("/warehouse") { ... }
```

with `import io.ktor.server.routing.intercept`. Using a typed local `Route`
variable forces the extension on the route. Tests then passed.

### 4.4 JWT cache test clock mismatch

`CachedJwtVerifier` accepts an injected `clock` for its expiry checks, but the
underlying auth0 `JWTVerifier` always uses real system time. Tests that used a
fake clock near epoch zero and tokens with `exp` near that fake clock failed
because auth0 considered the 1970-ish expiry already expired long ago.

Also, advancing an injected clock past `exp + 3s` while auth0 still sees real
time inside leeway causes delegate verification to succeed again; an identity
expiry test cannot simply fake the clock forward.

Fix: tests use real `System.currentTimeMillis()` as the base time, and the
expiry test creates a token expired by 2 s (within the 3 s leeway), verifies
it, sleeps 1.2 s until the leeway has passed, then asserts `null`. This adds
1.2 s to the test suite and relies on timing margin, but tests the real
verifier path.

### 4.5 `ThreadLocalRandom` UUID hex literal range

`newRequestId()` implements RFC 4122 v4 UUID formatting manually to avoid
`UUID.randomUUID()`'s synchronized `SecureRandom`. Kotlin rejects signed Long
literals above `Long.MAX_VALUE`:

- `0xffffffffffff0fffL` → `Value out of range` (line 78)
- `0x8000000000000000L` → `Value out of range` (line 79)

Fixed with unsigned literals converted to signed:
`0xffffffffffff0fffuL.toLong()` and `0x8000000000000000uL.toLong()`.

### 4.6 Header/path lookup allocation costs

CIO Ktor headers are backed by a `CharArrayBuilder`; each header lookup can
convert a subsequence to a String (`CharArrayBuilder$SubSequenceImpl.toString`
→ `StringBuilder` growth), showing up in top leaf methods (`ensureCapacityInternal`
3.77%, `CharArrayBuilder.subSequence` 2.52%). Similarly routing path segment
decoding allocates substrings (`StringLatin1.newString` 1.44%).

Cache-hit profile totals (2,147 samples):

- `guarded` 17.0%, `PageRenderer` 11.3%, `CallLogging` 16.7%, MDC 13.9%,
  `HttpParser` 11.8%, `CharArrayBuilder` 7.6%, Logback 6.9%,
  `pageData` 4.8%, `RoutingResolve` 4.8%, `auth header` 3.7%,
  `Authenticator` 4.3%, `DefaultHeaders` 3.1%, schema validation 1.5%,
  response write 1.2%, versioning 0.5%, CORS 0.4%.

Partially addressed:

- Authorization header cached in call attribute;
- request body and parsed pageData cached in call attributes;
- request ID generation moved off SecureRandom.

Still unaddressed: repeated `call.request.path()`, `language()`,
`viewport()`, `moduleForContentPath`, `withContext`/coroutine allocations,
`CallLogging`/MDC machinery, Ktor header parsing.

### 4.7 `PageRenderer.preparePage` / module lookup duplication

`respondPage` and `PageRenderer` both computed
`AppCaches.forModule(moduleForContentPath(request.path()))`. On misses this
was duplicated with `Routing`'s license guard and `pageApp()`. Consolidated
`pageApp()` + `preparePage(page, app)` in `PageCache.kt`; cache hits no
longer compute app/module for cache policy. Still, `guarded` computes
`moduleForContentPath` per request for the license check, and `Monitoring`
computes `request.path()` again for logging.

---

## 5. Tooling, shell and workflow pain points

### 5.1 Pkill/kill loops killed the agent's own shell twice

Shell commands to clean up stale servers using patterns like
`pkill -f "...sdui_frontend..."` or a `ps | grep ... | while read pid; kill`
loop matched the current shell's own `bash -c` command line (which contained
the pattern string/literal class name), sending SIGTERM to the tool shell
(exit code `143`) before the desired restart could happen.

Mitigations used afterward:

- track server PIDs via pidfiles;
- verify `/proc/$pid/cmdline` matches the Java main class `ApplicationKt`
  before killing;
- never include the literal class name in the outer shell command in a way
  that self-matches; use separate commands or pidfiles.

### 5.2 `run-ab.sh` hung due to Bash EXIT trap inheritance

The first fresh-server A/B helper had:

```bash
trap cleanup EXIT
start() {
  (cd /tmp/opencode && PORT="$port" nohup "$dist/bin/sdui_frontend" >"$log" 2>&1 & echo $! > "$pidfile")
  cat "$pidfile"
}
PID_A=$(start ...)
```

Problems:

1. `(cd ... && cmd & echo $!)` backgrounds the whole `cd && cmd` AND-list,
   depending on shell parsing; the captured PID may be a subshell, not the
   Java process.
2. Running `start` inside `PID_A=$(...)` created a command-substitution
   subshell that inherited the `EXIT` trap. `cleanup` ran inside that subshell
   and executed `wait`, which blocked forever waiting for the background
   server. `timeout 60 bash -x run-ab.sh ...` showed trace lines
   `++ cleanup`, `++ wait` and exited with 124 after 60 s; the attempt to
   start B never happened.
3. A bare `wait` in cleanup also waits for all background jobs and can hang.

Fix: no command substitution around server start; launch servers directly in
the main shell, read pidfiles into variables (`read -r PID_A < file`), kill
both PIDs and `wait "$PID_A"`/`wait "$PID_B"` specifically; avoid `$(...)`
after trap installation where possible.

### 5.3 Leftover servers and port conflicts

Several early runs failed because an earlier server was still listening on
18080/18081/18082 or a script aborted leaving one alive. A stale baseline
server occupied 18081 for many minutes after a broken script because cleanup
did not have the correct PID. Subsequent runs explicitly check `/health` on
both ports and fail fast if a server doesn't start. A health probe on 18082
was used for quick curl matrices and killed via its pid file.

### 5.4 Background shell `Shell.NotFoundError`

The final 30-rep × 0.4 s raw-body A/B run was issued as a background shell
command. The tool reported:

> Shell.NotFoundError

The distribution had been built (`rawbody2-dist` timestamp exists), but no
`ab-rawbody2.md`/`.jsonl` result files were written and no server process was
left behind. The output file path was also gone when checked. This forced a
manual state check (git status, dist timestamp, result files, processes)
before responding. Similar issues earlier: a background shell could survive
or disappear across compactions, and an attempted restart after a lost shell
must first confirm whether the previous process is still running.

### 5.5 Test and compile iteration friction

- **Compile errors from Kotlin/JDK APIs:**
  - `io.ktor.http.match` unresolved (member function, not extension);
  - Kotlin signed Long hex literal out of range for UUID masks;
  - missing imports (`Text`, `sdui_frontend.i18n.language`) in tests;
  - duplicate `assertNotEquals` import in a test file.
- **Test logic mistakes:**
  - expected `"stock 7"` instead of `"stock 8"` in a mutating renderer test;
  - expected `MessageFormat.format("{0} items", 7)` while the actual
    `shop.cartBadge` bundle string is `{0} in the cart · {1}`;
  - render-count assertions off by one when adding cached body variants.
- **One hung test:** SSE auth failure test waited 60 s for coroutine
  completion; full test run took 1 m 13 s until fixed. The rest of the suite
  normally runs in 12–26 s.
- **Temporary benchmark test** (`OptBenchTmpTest.kt`) existed untracked while
  measuring in-process build/encode/validate; it had to be removed before
  commit. Gradle `--tests "*OptBenchTmpTest*"` also unexpectedly reported
  other test classes (e.g., `HrAndShippingTest`) in output due to how test
  filters/classes were configured; harmless but noisy.
- **Janky locale testing:** to avoid breaking other tests, `Locale.setDefault`
  was always restored in `finally`; `Locale.ROOT` and exotic locales (Arabic,
  Persian, Hindi) had to be included to validate the fallback branch.
- **Build-info timestamp** changes jar bytes each `installDist`, so verifying
  "same build" by jar hash required accounting for generated
  `build-info.properties` (or comparing class files/behavior instead).

### 5.6 Untracked generated files

Running `python3 -m py_compile scripts/bench-ab.py` created
`scripts/__pycache__/` in the repo root; it appeared as untracked in
`git status` and was removed before committing. `.gitignore` does not ignore
`__pycache__` in that location.

---

## 6. Subagent pain points

Four subagents were launched. All were read-only analysis delegates; none ran
builds, benchmarks, or modified files.

### 6.1 Subagent A — initial server hot-path analysis (`ses_d40751111ffenjBQrTMYmpdFJB`)

What worked:

- Produced a useful prioritized list of 8 bottlenecks with file paths/line
  numbers: `Messages` synchronized `Properties` + duplicate lookup,
  `MockBackendApi` global `Mutex` + POS N+1 inventory, `respondPage` rebuild/
  serialize/validate/compress, DSL/`Json.encodeToJsonElement` allocations,
  `Int.toEuro` `String.format`, schema cache full-string keys/clear-all,
  `pageData()` exception-on-empty-body/duplicate resolution, and
  `UUID.randomUUID`/CallLogging/CORS overhead.
- Its recommendations directly seeded several successful changes: immutable
  Messages map, batch POS read, response cache concept, `toEuro` formatter,
  request-ID generator, pageData fast path.

What it struggled with / where it was misleading:

- **Impact estimates were rough and often far off:**
  - `Messages` estimated "10–30% throughput"; measured A/B was ~1.02× or
    unresolved (and attribute caching made it slower). The actual dominant
    costs were lock contention and serialization/validation.
  - Response cache estimated "30–70%+" — conceptually directionally right
    (the biggest win) but actual resolved gains were ~1.4–3× depending on
    endpoint and prior state.
  - Suggested caching dynamic page render results with mutation epoch; good
    idea, but underestimated the correctness complexity: identity in key,
    language/viewport, input canonicalization, time-dependent index uptime
    fractional alignment, mutation-during-render exclusion, and external
    backend revision fallback all had to be designed and tested.
- **Some easy suggestions were already there or not useful:** e.g.,
  `respondPage` `respondText` re-encoding was already switched to bytes
  earlier; schema validation cache clear was already implemented; compressing
  cached static pages was proposed but compression is handled by Ktor plugin
  only when the client negotiates `Accept-Encoding` (bench client does not).
- **No validation or measurements:** It could not compile, run, or benchmark;
  all impact numbers were static estimates. It also didn't know that the
  benchmark client/baseline runs would be affected by JIT warmup, shared-host
  noise, or that one subagent would be needed just for measurement design.
- Its recommendations for `Json.encodeToJsonElement` and `toEuro` were later
  implemented, but their A/B impact was too small to resolve separately
  before the response cache changed the workload mix.

### 6.2 Subagent B — A/B methodology/statistics (`ses_d4075110bffdvbUwEEiNYoZytG`)

What worked:

- Recommended run-level samples (not request-level), R ≥ 5–8 repetitions,
  paired alternating order, randomized endpoint order with recorded seed,
  t-distribution CIs, paired log-ratio geometric mean CI
  `exp(mean(ln(B/A)) ± t·SD/√R)`, zero-error/payload-size gating, and
  separating warm-cache from cold-cache regimes.
- Pointed out `bench-http.c` lacked a start barrier, latency histogram, and
  body variation; noted `bench-server.sh --no-warmup` is not a true cold
  cache regime.
- These ideas became `scripts/bench-ab.py` (paired runner) and later the
  `--bust` body-variation mode.

What it struggled with / gaps:

- It only proposed methodology; there was no implementation or harness in
  the repo and it did not write code. Integrating it showed practical gaps:
  preflight didn't know index sizes vary by 1 byte; the runner had no
  per-round sample logging/JSONL initially (added later), no latency
  percentiles or barrier, and no way to bypass the new response cache until
  `--bust` was added.
- It did not anticipate the **JIT warmup/restart asymmetry** that produced
  the biggest misleading A/B result (index `0.90×`); its recommendation said
  "keep warm and cold separate" but the runner initially warmed only per
  endpoint for 1 s and reused a long-lived baseline across candidate builds.
  Fixing this required external `run-ab.sh` restarting both servers and
  increasing warmup to 3 s.
- Its advice to randomize endpoint order was implemented, but in several
  reported runs the endpoint order was deterministic/stable due to fixed
  seed; noise still dominated.
- No statistical software (numpy/scipy) was available; stdlib t-table
  interpolation is approximate between df 30 and 120.
- Cold-cache regime was never actually measured/implemented in the final
  runs; docs still mention `--no-warmup` as cold-cache in the older
  `docs/performance.md`, which is inaccurate but remained from before.

### 6.3 Subagent C — schema validation optimization (`ses_d4075110bffeUKuagiSCaL0s43`)

Failed immediately:

- Error: `Prompt text cannot contain a NUL (U+0000) character`.
- No output was produced; the schema-validation optimization analysis was
  never obtained from that subagent.
- Likely cause: the prompt/schema snippet included a literal control
  character/NUL (possibly passed in a regex/JSON schema sample). Exact source
  was not investigated because the subagent never started.
- No replacement subagent was launched for that specific analysis; schema
  cache behavior was analyzed empirically later via JFR (which found the
  25% full-string hash hotspot in unique-page workload, §3.4).
- This is a harness-level fragility: subagent prompts containing NUL bytes
  fail at dispatch with no partial work or obvious way to sanitize from the
  origin.

### 6.4 Subagent D — remaining hotspots analysis (`ses_d3e4c4805ffegxGWSTg2LvdsPL`)

This subagent ran while the working tree was being edited concurrently
(`Monitoring.kt`, `Security.kt`, `PageCache.kt` had uncommitted changes). Its
own report explicitly noted "line numbers are from the files as inspected
just now."

What worked:

- Identified remaining cache-hit cost areas: pageData JSON parse, repeated
  header/path/language/viewport lookups, `withContext(AppScope)` on every
  request, MDC/CallLogging overhead, missing request ID/header caching already
  in progress.
- Suggested raw-body cache key plus parse-on-miss (closest to the final
  `rawBodyPage()` design), `ConcurrentHashMap` cache eviction improvements,
  `toEuro` integer formatter, `JsonPrimitive`, `ReentrantReadWriteLock` for
  mock reads, hoisting `DateTimeFormatter`, and client-side low-risk fixes
  (validation regex cache, double numeric parse in `PageValue`, outgoing
  JSON `prettyPrint=false`, etc.).

Where it struggled / was stale or wrong:

- **Stale/duplicated recommendations due to concurrent edits:** It reported
  request-ID `ThreadLocalRandom` and Authorization-header cache as
  "in-progress" items (already implemented/being edited); it recommended
  `pageData()` direct parse as #1, but we had already tried that approach
  and A/B showed no gain, later reverting it. It recommended `toEuro`
  integer formatting but its note suggested considering locale-independent
  output; that would have broken existing default-locale formatting
  (German comma output in tests and actual renderer behavior). We preserved
  locale parity with a fallback instead.
- **Wire-changing optimization was risky and unvetted:** `encodeDefaults =
  false` / nullable `children` would drop `"children":[]`, `"payload":{}`,
  `"parameters":{}` and require snapshot regeneration plus cross-platform
  client compatibility checks. The subagent suggested it as high-value
  without measuring byte savings or checking older deployed clients/schema
  required arrays carefully. It was not implemented.
- **Validation cache suggestion was incomplete:** It recommended avoiding
  double `containsKey`/`putIfAbsent` or changing eviction, but the actual
  unique-page profile showed the dominant cost is the single full-string
  `String.hashCode` inside `containsKey` (25% of samples). Any exact-content
  cache must still scan/compare ~23 KB per lookup; the suggestion to switch
  to two-generation rotation would cause two full-string lookups on misses
  unless carefully keyed, and doesn't remove the hash cost on hits.
- **No measurements:** Estimate ordering ("highest expected return is 1, 5,
  6, 7") was not backed by benchmarks. Items 6/7 (`toEuro`/`JsonPrimitive`)
  produced unresolved A/B deltas under host noise; item 1 direct parse was
  reverted after neutral A/B; item 5 was not attempted for compatibility
  reasons.
- **Busy-worktree collision:** Because it inspected files during edits, its
  file/line citations went stale quickly and some recommendations overlapped
  changes already made or reverted; coordinating a read-only subagent with
  active edits requires either freezing the tree or accepting stale output.
- **Client recommendations unverified:** Items 11–13 (regex compilation per
  `errorFor`, `PageValue.fromJson` double parse, `ComponentRenderer` JSON
  decoding, outgoing request prettyPrint) are plausible code-reading wins,
  but no client test runner/benchmark was run as part of this work, and some
  could change expected request-body snapshots (`SduiJsonTest`). They remain
  suggestions, not proven improvements.

### 6.5 Cross-cutting subagent patterns

- **Read-only agents cannot measure.** They provide hypotheses with estimated
  percentages; those estimates are useful for prioritization only, never as
  evidence. Every actual claim in commits came from local A/B/tests/JFR.
- **Concurrency with edits causes stale context.** Subagent D inspected a
  dirty tree; its report mixed done, in-progress and rejected items.
- **Prompt fragility:** NUL byte killed one subagent at dispatch.
- **Overlap with existing work:** Subagents A and D spent sections on items
  already implemented or already known; without sharing the current commit
  and a change log in the prompt, output duplicates effort.
- **Different definitions of correctness:** Subagent D proposed changing
  wire defaults and locale-independent money formatting; both conflict with
  existing contract/tests unless done as deliberate protocol changes with
  migration. Human/agent judgment and tests must remain the gate.

---

## 7. What was reverted, left unresolved or not done

### Reverted / not kept

- Per-call `call.attributes` memoization of language/messages/callerModules
  from the first `Messages` pass: measured `0.98×` resolved slower on POS in
  one controlled run; reverted.
- Direct `pageData()` `receiveText` + `decodeFromString` with content-type
  check: A/B `0.97×–1.06×` unresolved, focused POS `0.98×` `[0.92,1.04]`
  (slightly worse/neutral); reverted before later raw-body-key design.
- Query-string cache-busting benchmark: replaced with body-field busting
  (`"_b"`) because content ignores query and the key was changed to omit it.

### Kept without a clean resolved A/B win

- `toEuro` integer formatter (locale parity tests pass).
- `JsonPrimitive` widget/CPage migration (snapshot/schema tests pass).
- Per-call Authorization header cache + fast request-ID generator (format,
  concurrency tests pass; A/B ~1.00–1.03× unresolved).
- Raw-body render key (replaces per-hit JSON parse) and AppScope move: all
  server tests pass; final A/B attempt failed with `Shell.NotFoundError` and
  the earlier one was 38–51% CV.

### Still unresolved / future work

- `docs/performance.md` still documents the older `79cb23b → 2fd8888`
  benchmark numbers and `--no-warmup` wording; it has not yet been updated
  with the `2fd8888 → ed9f958 → 49fcb40` A/B tables, the response-cache/JWT
  identity/raw-body changes, or the cache-busting benchmark mode.
- Schema validation cache full-string hash (~25% of unique-page profile) not
  optimized; exact-content cache needs a cheaper exact comparison/fingerprint
  design or validation-avoidance proof.
- `CallLogging`/MDC and repeated Ktor header/path/language/viewport parsing
  remain top cache-hit framework costs (~10–20% combined sample stacks) but
  changes would alter observable logging or touch framework internals.
- Response cache clear-all eviction at 256 entries can thrash with mixed
  unique inputs; no LRU/two-generation replacement implemented.
- Wire payload default omissions (`children:[]`, `payload:{}`,
  `parameters:{}`) not implemented; protocol snapshot/client compatibility
  review needed.
- Client-side low-risk suggestions from Subagent D not implemented or
  benchmarked (validation regex cache, double parse in `PageValue.fromJson`,
  `ComponentRenderer` JSON decode, outgoing JSON prettyPrint).
- True cold-cache benchmarking, barrier synchronization, and latency
  percentiles were not implemented.
- `MockBackendApi` `ReentrantReadWriteLock`/snapshot read optimization not
  done; `DateTimeFormatter` hoist in `notify`/`timestamp` not done.
- `run-ab.sh` fresh-server helper lives outside the repo; reproducibility
  requires recreating it or adding a repo script.
- No final single clean A/B table comparing `2fd8888` to `49fcb40` on all
  endpoints with quiet-host conditions.

---

## 8. Mitigations and practices that worked

- **Fresh servers for both A and B** before every A/B run; longer warmup
  (3 s) per endpoint; never compare a newly restarted candidate against an
  old, JIT-warmed baseline.
- **Paired alternating rounds**, paired log-ratio geometric mean and t-CI,
  plus mean/SD/CV/CI per build; report unresolved results honestly.
- **Cache-busting by body field**, not query, for render-path measurements;
  use fixed-width JSON string digits to keep request length constant and
  valid JSON.
- **JFR only for relative profiles**, aggregated with a small stack parser;
  use leaf-method profiles, not ancestors, to prioritize.
- **Immutable snapshot dists** per optimization step in a persistent cache
  directory so each A/B compares the intended pair of builds.
- **Pidfiles + `/proc` command verification** instead of pattern pkill;
  trap cleanup with specific PIDs, no command substitution around server
  startup.
- **Unite tests with implementation**: mutation-revision test for all 36
  mutators; cache invalidation/mutation-during-render, per-dimension key
  isolation, no-revision backend bypass; locale parity across 16 locales and
  edge Ints; UUID format/version/variant + concurrent uniqueness; request
  body/content-type/malformed/non-object edge tests.
- **Preserve behavior deliberately**: captured old auth status/header matrix
  before rewriting; verified pageData content-type behavior against old
  server; kept schema validation on cache misses; kept locale semantics;
  verified snapshots/contract tests for `JsonPrimitive`.
- **Commit logical batches** with clear conventional messages and run full
  server tests before commit/push.

---

## 9. Evidence appendix

### 9.1 Commits

- `2fd8888` — baseline (docs + earlier client/server optimizations)
- `ed9f958` — `perf(server): Cache rendered pages, batch POS reads and cache
  JWT identities`
- `49fcb40` — `perf(server): Optimize page render path and add cache-busting
  benchmark mode`

### 9.2 Full server test runs

- After response cache / lock / auth changes: `gradlew test --no-daemon` —
  `BUILD SUCCESSFUL` (336 tests completed at one point; one SSE test failure
  and hang fixed before final).
- After `toEuro`/`JsonPrimitive`/raw-body/AppScope changes: full suite
  `BUILD SUCCESSFUL in 13s` on final run; targeted tests `EuroFormatTest`,
  `ProtocolSnapshotTest`, `SduiDslTest`, `ViewModelTest`, `PageCacheTest`,
  `JwtAuthenticatorTest`, `RequestIdTest` all passed.

### 9.3 Representative benchmark result files (local cache)

Stored outside the repo under `~/.cache/sdui-bench/results/` during the work:

- `ab-messages.md`, `ab-messages2.md`
- `ab-lockbatch.md`
- `ab-pagecache.md`
- `ab-auth.md`
- `ab-pagedata.md`
- `ab-micro1.md`
- `ab-unique-baseline-micro1.md`
- `ab-unique-opt1.md`
- `ab-rawbody.md`

`ab-rawbody2.*` was not created because the background shell failed with
`Shell.NotFoundError`.

### 9.4 Key profile evidence

- Unique-page POS, opt1 build, JFR `profile`:
  `utf16hashCode` 370 / 1,478 samples (25.03%), stack through
  `SduiSchemaDocument.validateCached` / `ConcurrentHashMap.containsKey`.
- Cache-hit POS+index, opt1 build, JFR `profile`:
  `pageData` 4.8%, `guarded` 17.0%, `PageRenderer` 11.3%, `CallLogging`
  16.7%, MDC 13.9%, `HttpParser` 11.8%, `CharArrayBuilder` 7.6%, Logback
  6.9%, auth header 3.7%, Authenticator 4.3%.
- Earlier lockbatch profile:
  `JsonToStringWriter.writeQuoted` 14.1%, `utf16hashCode` 6.19%,
  `String.encodeUTF8_UTF16` 5.89%; allocation pressure byte[] 56.22%,
  String 7.98%, LinkedHashMap 3.26%.

### 9.5 Concrete failure messages encountered

- `Prompt text cannot contain a NUL (U+0000) character` — subagent C failed
  before doing any work.
- `java.lang.IllegalStateException: JSON does not match
  schema/sdui-page.schema.json: $.data: does not match the regex pattern \S`
  — observed when probing `/content/e` with a body but missing/`text/plain`
  Content-Type; explained by `pageData()` returning emptyMap and `Text("")`
  being invalid.
- `kotlinx.coroutines.test.UncompletedCoroutinesError: After waiting for 1m,
  the test body did not run to completion` — SSE auth test hung because
  `intercept` was attached to `Application` instead of the events `Route`.
- `e: .../Monitoring.kt:78:38 Value out of range` and line 79 — signed hex
  literals for UUID masks.
- `e: .../PageCache.kt:5:21 Unresolved reference 'match'` — `ContentType.match`
  is a member, not an importable extension.
- Shell exit code `143` (SIGTERM) — self-matching pkill/kill loop.
- `run-ab.sh` hung in `cleanup` -> `wait` inside command-substitution
  subshell; outer `timeout` exit code `124` after 60 s.
- `Shell.NotFoundError` — background rawbody2 benchmark shell lost before
  results were written.
