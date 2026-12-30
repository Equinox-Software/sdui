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

## 0. Research method and inspiration

This document follows the deep-research and retrospective patterns used by the
local research workflow (`~/.config/opencode/skills` and `research-notes`),
rather than only listing anecdotes:

| Source | Pattern borrowed | How it is applied here |
| --- | --- | --- |
| `research-notes/skills/verification-research/SKILL.md` | State a claim precisely, collect evidence for/against, assign an explicit disposition (`proven`, `probable`, `unproven`, `disproven`, `blocked`) | Section 10 separates measured results from code-reading conjectures |
| `research-notes/skills/broaden-research/SKILL.md` | Cast a wide net, label confidence, record every tried query/source and its negative result | Section 11 records reverted, empty, unsafe and blocked experiments |
| `evidence-negative-log` skill pattern | Never turn a negative result into a positive claim; record exact experiment/evidence/reason | Section 11 uses a performance-experiment ledger instead of a search log |
| `research-notes/painpoints.md` (especially §17.1–§17.5) | Dated run updates, “what caused friction”, “ideas to fix in detail”, measurement and visibility lessons | Sections 12–15 and the detailed §1–§9 retrospective |
| `research-daher/painpoints.md` | Summary table with IDs/severity/consequences; per-problem what happened/impact/fix ideas/acceptance criteria; P0/P1/P2 improvement plan | Section 0.1 summary table, Section 14 structured backlog, Section 15 prioritised plan |
| `deep-research` skill | Decompose into independent angles, run research in parallel, preserve evidence, synthesise without promoting guesses | Two frozen-scope audit subagents for remaining server and client/benchmark gaps, on top of the four earlier analysis subagents (§6) |

The document distinguishes **measured facts** (A/B tables, JFR sample counts,
test outputs), **code-level observations** (file/line references),
**hypotheses**, and **open decisions**. A code-reading estimate is never
treated as proof of a performance win.

## 0.1 Pain-point summary

| ID | Pain point | Severity | Main consequence | Status |
| --- | --- | --- | --- | --- |
| PP-01 | Shared-host CPU noise | High | CV 10–50%; small effects unresolved | mitigated, still open |
| PP-02 | JIT warmup / long-lived baseline asymmetry | High | false `index 0.90×`; delivery ramp across rounds | mitigated (fresh both + 3 s warmup) |
| PP-03 | JFR profiling distortion and stack attribution | Medium | absolute throughput shifted 2×; ancestor frames misleading | mitigated (leaf aggregation) |
| PP-04 | A/B runner defects (no cache-buster, query bust, missing statistics) | High | render path invisible; partial metrics | fixed `--bust`; barrier/latency/cold-cache open |
| PP-05 | Baseline/temp artifact loss and build-info hash drift | Medium | lost baseline copy; risk of comparing wrong dist | mitigated by local dist snapshots; wrapper outside repo |
| PP-06 | `Messages` hotspot estimate and attribute-caching regression | Medium | wasted pass; `0.98×` resolved slower on POS | attr cache reverted; immutable map kept |
| PP-07 | `MockBackendApi` lock, POS N+1 reads, revision audit | Medium | 36 mutators to classify; early returns still bump | implemented and tested |
| PP-08 | Response-cache key completeness and invalidation | High | time/identity/mutation/external-backend correctness traps | implemented and tested; eviction open |
| PP-09 | Schema validation cache full-string hash | High | 25% of unique-page JFR samples | open |
| PP-10 | `pageData()` content-type behavior and body parsing | Medium | non-JSON body can produce 500; direct parse A/B neutral | raw-body key kept; tests added |
| PP-11 | Ktor JWT regex + per-request Jackson payload parse | High | ~17% of cache-hit samples; `Single` blocked simple caching | custom `JwtAuthenticator`, tests pass |
| PP-12 | SSE route `intercept` receiver-resolution bug | High | no-token SSE returned 200; test hung 60 s | fixed with typed `Route` variable |
| PP-13 | Ktor framework/header/path/logging costs | High | remaining cache-hit top stack shares, no single hotspot | partially addressed; open |
| PP-14 | Wire payload defaults (`children:[]`, payloads) | Medium | large snapshot bloat; protocol-compatibility risk | not attempted; needs decision |
| PP-15 | Client-side optimisation opportunities unmeasured | Medium | no client throughput/latency evidence | open; suggestions only |
| PP-16 | Subagent failures, stale output and overconfident estimates | Medium | NUL dispatch failure, stale line numbers, wrong locale/wire ideas | mitigated by frozen-scope audits; §6 |
| PP-17 | Stale `docs/performance.md` and reproducibility gaps | Medium | old baseline numbers and inaccurate cold-cache claim | open |
| PP-18 | Test/compile/build iteration friction | Low–Medium | wrong test expectations, imports, 60 s hung test, `__pycache__` | mostly fixed |
| PP-19 | Background shell/tool loss (`Shell.NotFoundError`) | Medium | final raw-body A/B run produced no results | state-check protocol; evidence gap open |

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

---

## 10. Evidence and verification ledger

Following the `verification-research` skill pattern, each substantial claim is
recorded with its evidence for/against and an explicit disposition. A
“proven” claim here means it was demonstrated on this host/build pair, not
that it is a universal constant.

| ID | Claim / question | Evidence for | Evidence against / limits | Disposition |
| --- | --- | --- | --- | --- |
| C-01 | Backend lock contention + POS N+1 reads were a major cap | Lock/batch A/B: POS `6,079 → 17,814` (**2.93×**), inventory `9,399 → 21,602` (**2.27×**); unique-page baseline vs micro1 POS **9.00×** | First lock/batch run had JIT/noise; baseline was long-lived | **proven** on tested host/builds |
| C-02 | Validated-page response cache is a major win | Cache vs lock/batch: POS **2.95×** `[2.80,3.10]`, inventory **2.24×** `[1.74,2.90]`, index **1.94×** `[1.62,2.32]`, delivery **1.42×** `[1.24,1.63]` | Delivery/index CVs were high (13–53%); clear-all eviction untested under churn | **proven** for warm repeated pages |
| C-03 | Caching parsed JWT identities reduces request cost | Auth vs pagecache: index **1.14×** `[1.08,1.21]`, inventory **1.12×** `[1.05,1.20]`; pre-rewrite JFR showed ~17% of samples in auth header/payload parsing | POS `1.06×` and delivery `1.25×` had CIs crossing 1; no clean isolated profile after rewrite | **probable** (resolved on two endpoints) |
| C-04 | `Messages` synchronized `Properties` was a 10–30% hotspot | Subagent A code analysis: synchronized `Hashtable` reads + duplicate language parse | A/B `messages2`: POS `1.02×` `[0.99,1.05]`, inventory `1.02×` `[0.98,1.07]`, index `0.96×` `[0.86,1.08]`; smallest effect | **disproven as large effect**; immutable map kept as clean/possibly small win |
| C-05 | Memoizing language/messages/caller modules in call attributes helps | Was recommended to avoid duplicate parsing | POS `0.98×` **resolved slower** `[0.97,0.99]` (6,461 → 6,329 req/s) | **disproven / reverted** |
| C-06 | Direct `pageData()` parse (`receiveText` + `decodeFromString`) helps | Subagent D recommended raw/fast body handling; JFR showed pageData ~4.8% | A/B `0.97×–1.06×`; focused POS `0.98×` `[0.92,1.04]`; content-type/JSON semantics complexity | **disproven as measured win / reverted**; later raw-body key approach is a different design |
| C-07 | Raw-body cache key + AppScope scope move help cache-hit path | `pageData` 4.8% of cache-hit profile stacks; AppScope/withContext removed from hits; logic reduces per-hit JSON parse and coroutine context switch | `ab-rawbody` run had 24–51% CV (`pos 0.67× [0.26,1.73]`, index `1.27× [0.85,1.92]`); `rawbody2` run lost to `Shell.NotFoundError` | **unproven by A/B**; code/tests pass |
| C-08 | `toEuro()` integer formatter preserves formatting | Unit parity across 16 locales (incl. `ar_EG`, `fa_IR`, `hi_IN`, `ROOT`), `Int.MIN/MAX`, 500 random ints; fallback for exotic numbering/sign | A/B `opt1` unique path unresolved; gain likely small relative serialization | **proven correct**; perf **unproven** |
| C-09 | `JsonPrimitive` produces identical wire JSON | `ProtocolSnapshotTest`, `SduiDslTest`, `ViewModelTest` pass | A/B `opt1` unresolved; `CPage` list/map branches still use `encodeToJsonElement` | **proven equivalent**; perf **unproven** |
| C-10 | Schema validation cache hashes full 23 KB JSON on unique page misses | JFR unique POS: `utf16hashCode` 370/1,478 = 25.03%, stack through `validateCached → containsKey`; standalone `ConcurrentHashMap.get` ~1.3 µs | Only hits the cache lookup, not schema walk; response-cache hits skip validation entirely | **proven** (hotspot) |
| C-11 | Ktor JWT path had high per-request overhead | Pre-rewrite JFR: `parseAuthorizationHeader` 11.6% of samples (6.2% `Single` regex), `parsePayload` 5.2%, `PayloadDeserializer` 3.8%, `callerModules`/claims ~1% | Profile was from cache-hit POS/index mix; host noise affects absolute numbers not leaf ratios | **proven** for that profile |
| C-12 | Shared-host noise and JIT warmup cause false A/B conclusions | Delivery round ramp 8k→42k; long-lived baseline vs restarted candidate index `0.90×`; load spikes to 41/30; CVs up to 52.8% | Some runs at low load had 2–7% CV and resolved results | **proven** |
| C-13 | Removing query string from render key is safe | Audit: no content handler reads `call.request.queryParameters` (only SSE warehouse endpoint, not cached) | Future route could read query; key must then include it again | **proven for current routes**, latent risk |
| C-14 | Moving `AppScope` into cache-miss builds is safe | Audited direct-`respondPage` content handlers (`notifications/clear`, `inhouse/time`, `contract/pdf`, `revenue/export`) — none call `CachedBackendApi` reference reads; full server tests pass | Future handler using cached reference reads outside `PageRenderer` would bypass read cache | **probable**, needs guard/documentation |
| C-15 | Omitting default JSON fields would reduce payload/render work | Snapshot counts: 113 empty children in gallery, 63 in index, 26 capabilities, 23 images; schema optional for most types; client models default null/empty | Wire contract snapshots change; older deployed clients not verified across platforms; no throughput measurement | **unproven / blocked on protocol decision** |
| C-16 | Client-side low-risk suggestions improve performance | Code inspection: `Regex(pattern)` per validation call; `PageValue.fromJson` parses double twice; `prettyPrint=true` for outgoing request JSON | No client benchmark/run; some changes could affect tests/request snapshots | **unproven**; audit-only |
| C-17 | Full server test suite passes on final code | `gradlew test --no-daemon` → `BUILD SUCCESSFUL in 13s` at final batch | Some tests include timing (`Thread.sleep(1.2s)` expiry test); host load can affect timeouts | **proven** on last run |

---

## 11. Negative-evidence and experiment log

Following the `broaden-research` and `evidence-negative-log` patterns, this is
the “tried but empty / blocked / disproven / rejected” ledger. It prevents
repeating dead ends and keeps negative results from turning into positive
claims.

| # | Date (UTC) | Experiment / lead | Hypothesis | Result | Evidence / reason | Disposition |
| ---: | --- | --- | --- | --- | --- | --- |
| N-01 | 2026-12-29 | Cache language/messages/callerModules in call attributes | Avoid duplicate parse/lookup | Negative | POS `0.98×` `[0.97,0.99]`; extra attribute puts/gets cost more | Reverted |
| N-02 | 2026-12-29 | Direct `pageData()` parse with `receiveText` + content-type check | Cut Ktor receive overhead | Neutral/negative | A/B `0.97×–1.06×`; focused POS `0.98×` `[0.92,1.04]` | Reverted in favor of raw-body key |
| N-03 | 2026-12-29 | First `--bust` implementation (unique query string) | Bypass response cache | Invalid mechanism | Content handlers ignore query; query later removed from key | Replaced with body-field bust |
| N-04 | 2026-12-29 | Custom cache of `HttpAuthHeader.Single` via Ktor `authHeader {}` | Avoid per-request token68 regex | Blocked | `Single` is final; Ktor `getBlob` checks `instanceof HttpAuthHeader.Single` | Replaced Ktor auth on content/SSE |
| N-05 | 2026-12-29 | Fake-clock JWT expiry unit tests | Test cache expiry without waiting | Invalid approach | Auth0 `JWTVerifier` uses real system clock while `CachedJwtVerifier` clock injectable; tokens near 1970 expired | Real time + near-expired token + 1.2 s sleep |
| N-06 | 2026-12-29 | `intercept(ApplicationCallPipeline.Call)` inside `route("events")` block | Guard SSE routes without Ktor auth | Invalid Kotlin resolution | Compiled to outer `Application.intercept`; SSE returned 200 without token; test hung 60 s | Fixed via `events` Route variable + extension import |
| N-07 | 2026-12-29 | Subagent estimate: `Messages` gives 10–30% | Prioritise Messages first | Not supported | `messages2` A/B ~1.02× unresolved | Kept only cleaner implementation |
| N-08 | 2026-12-29 | `encodeDefaults = false` / nullable `children` | Shrink wire JSON and serialization | Blocked / deferred | Changes public protocol snapshots and client-visible JSON; older clients unverified | Not attempted; owner decision |
| N-09 | 2026-12-29 | Cheap fingerprint/CRC for validation cache without full equality | Avoid 25% hash cost | Unsafe if collision possible; exact compare still scans | String equality/hash both scan ~23 KB; collision safety required | Deferred |
| N-10 | 2026-12-29 | `bench-server.sh --no-warmup` as cold-cache mode | Measure cold cache | Misleading | JVM/JIT/process start still warm; only script warmup skipped | Docs claim still stale (§17) |
| N-11 | 2026-12-29 | 30×0.4 s `rawbody2` A/B run | Reduce host-drift variance | Blocked | Background shell failed with `Shell.NotFoundError`; no results file | Evidence gap; rerun on quiet host |
| N-12 | 2026-12-29 | Subagent C schema-validation analysis | Additional schema optimization ideas | Blocked | `Prompt text cannot contain a NUL (U+0000) character` at dispatch | Never ran; no output |
| N-13 | 2026-12-29 | JFR absolute throughput as benchmark | Compare before/after | Invalid | JFR cut POS ~17.8k → ~9.5k req/s (lockbatch) and ~44k → ~23.4k unique | JFR used only for leaf ratios |
| N-14 | 2026-12-29 | Reuse one long-lived baseline server across candidate A/B runs | Save startup time | Invalid methodology | Index showed false `0.90×`; delivery/inventory ramped across rounds | Replaced by fresh-both `run-ab.sh` |
| N-15 | 2026-12-29 | Temp-directory baseline copy | Reuse baseline build | Lost | `/tmp/opencode/sdui-build-A` disappeared between turns; jar hash differed after rebuild | Persistent cache dists + `git archive` |
| N-16 | 2026-12-29 | `pkill -f sdui_frontend` / pattern kill loops | Clean up servers | Harmful | Matched the tool shell's own command line; SIGTERM exit 143 twice | Pidfiles + `/proc/<pid>/cmdline` checks |
| N-17 | 2026-12-29 | `PID=$(start ...)` with `trap cleanup EXIT` | Capture server pid | Hung | Command-substitution subshell inherited EXIT trap; cleanup `wait` blocked | Direct launch + `read -r` from pidfile |
| N-18 | 2026-12-29 | Subagent D suggestion: locale-independent `toEuro` | Avoid locale dependency | Rejected | Existing output used default locale (`"41.00 €"` vs German comma), tests expect default locale behavior | Locale-aware fast path + exotic fallback |
| N-19 | 2026-12-29 | Probe `/content/e` with missing/`text/plain` Content-Type | Check body parsing | Unexpected old behavior | `pageData` → emptyMap → `Text("")` → schema regex `\S` fails → 500 | Preserved content-type gating |
| N-20 | 2026-12-30 | First `painpoints.md` version | Satisfy documentation request | Incomplete depth/structure | Lacked summary IDs, evidence dispositions, acceptance criteria, prioritised plan, negative log | Rewritten/expanded with deep-research structure |

---

## 12. Experiment and run timeline

Times are approximate UTC from server logs and commit metadata; benchmark
artifacts were kept local under `~/.cache/sdui-bench/results/` and are not in
the repo.

| Date / time | Commit / state | Activity | Outcome |
| --- | --- | --- | --- |
| 2026-12-29 ~02:00 | `2fd8888` baseline pushed | Earlier schema/perf/docs work completed | Baseline for this round; prior docs table `79cb23b → 2fd8888` |
| 2026-12-29 ~04:55–05:00 | working tree | Immutable `Messages`, `Accept-Language` parser, initial A/B runner | `ab-messages`; first run noisy; attribute caching variant later reverted |
| 2026-12-29 ~05:00–05:15 | working tree | Backend `ReentrantLock` + POS inventory batch + `stateRevision` cs; `Messages` cleanup | `ab-lockbatch`: POS 2.93×, inventory 2.27×, delivery 2.01×; index false `0.90×` |
| 2026-12-29 ~05:20–05:50 | working tree | Response cache `PageRenderer`, tests; auth identity cache, tests | `ab-pagecache`: POS 2.95×, inventory 2.24×, index 1.94× |
| 2026-12-29 06:16 | `ed9f958` pushed | First large perf batch | Full server tests passed (336 tests at one check) |
| 2026-12-29 ~06:20+ | `ed9f958` vs `pagecache-dist` | Clean auth A/B (fresh both, 3 s warmup, 8×1.5 s) | index 1.14× resolved, inventory 1.12× resolved, POS/delivery unresolved |
| 2026-12-29 ~12:00 | working tree | `pageData` direct parse A/B | Neutral/negative; reverted |
| 2026-12-29 ~12:30 | working tree | `toEuro`, `JsonPrimitive`, query key removal; `--bust` benchmark mode | `ab-unique-baseline-micro1` baseline vs micro1 1.66–9×; opt1 A/B unresolved/noisy |
| 2026-12-29 ~13:00 | working tree | JFR unique-page profile | Found schema cache full-string hash 25.03% of samples |
| 2026-12-29 ~13:05 | working tree | Cache-hit JFR profile (auth cached) | Remaining framework/header/pageData/logging costs distributed |
| 2026-12-29 ~13:10 | working tree | Raw-body cache key + AppScope move; `--bust` body-field change | `ab-rawbody` noisy/unresolved; full tests pass |
| 2026-12-29 13:21 | `rawbody2-dist` built | 30-rep × 0.4 s raw-body A/B attempted in background | `Shell.NotFoundError`; no `ab-rawbody2.*` files/processes |
| 2026-12-29 13:27 | `49fcb40` pushed | Render-path + benchmark batch | Full server tests passed in 13 s |
| 2026-12-30 00:18 | `69cdc9b` pushed | `painpoints.md` created | Detailed retrospective v1 |
| 2026-12-30 (current) | `69cdc9b` + worktree edits | Deep-research structure, evidence ledger, negative log, timeline, backlog; frozen-scope audits launched for server risks and client/benchmark/docs gaps | Expanded document; audit results appended when complete |

---

## 13. Implemented fixes and what they map to

### 13.1 Commit `ed9f958` — cache + backend + auth

- Immutable `Messages` map + `lazy` bundles + allocation-light
  `Accept-Language` parser (`i18n/Messages.kt`); tests in `MessagesTest`
  (all bundled messages parity, Accept-Language edge cases, concurrent
  lookups).
- `MockBackendApi`: `ReentrantLock`, `stateRevision`, 36 `write = true`
  mutators; `PosViewModel` single `inventoryItems()` batch with first-wins
  map; tests in `MockBackendFlowsTest` and `ViewModelTest`.
- `PageRenderer` bounded response cache (256 entries) of validated UTF-8
  JSON bytes keyed by route/method/body/language/viewport/identity variant/
  backend revision/1 s time bucket; mutation-during-render guard; external
  backend bypass; tests in `PageCacheTest`.
- `JwtAuthenticator` identity cache keyed by raw Authorization header until
  `exp + 3 s`; direct Bearer parser; challenges; SSE route auth; tests in
  `JwtAuthenticatorTest`, `SecurityE2ETest`, `ModuleLicenseE2ETest`,
  `RolesE2ETest`.
- `scripts/bench-ab.py` paired A/B runner added (stdlib, t-CI, paired log
  ratio, preflight, JSONL/markdown).

### 13.2 Commit `49fcb40` — render path + benchmark mode

- Fast locale-aware `Int.toEuro()` with ThreadLocal cache and fallback;
  `EuroFormatTest` across 16 locales and edge/random values.
- `JsonPrimitive` in `TopLevelWidget` and primitive `CPage` branches;
  protocol/schema tests pass.
- Raw request body memoized once per call (`rawPageBody`) and used as render
  key; JSON parse deferred to `pageData()` on misses, preserving content-type
  gating and malformed/non-object behavior; `PageCacheTest` extended.
- `AppScope` moved into cache-miss `withContext`; content handlers audited.
- Authorization header cached per call; request ID generated with
  `ThreadLocalRandom` manual UUID v4 formatter; `RequestIdTest` format,
  version/variant, concurrency uniqueness.
- `scripts/bench-http.c` / `bench-ab.py` `BUST=1` body-field cache-busting
  mode (`{"_b":"0000000000"}` with patched digits), markdown/JSONL metadata.
- Full server tests passed in 13 s before commit.

### 13.3 Commit `69cdc9b` — retrospective v1

- Added `painpoints.md` with environment, implementation, subagent and
  evidence sections.

### 13.4 What would have reduced the pain most

1. **A reusable fresh-both-servers A/B script committed in the repo** with
   longer warmup defaults, quiet-host checks (`loadavg`/CPU busy) and
   per-round raw samples. `run-ab.sh` lived outside the repo and was lost
   when the temp directory vanished.
2. **A CPU-time microbenchmark for render-path changes** (separate from
   noisy wall-clock throughput) so `toEuro`/`JsonPrimitive`/raw-body changes
   could be evaluated even when host noise made throughput CIs unreadable.
3. **Earlier JFR leaf profiling of cache-hit vs unique path** before micro
   optimizations; it would have pointed directly at the 25% validation-cache
   hash and 17% auth overhead instead of spending a pass on `Messages`.
4. **Freezing the tree and giving subagents the commit hash + known
   evidence** — the busy-tree audit mixed done/stale/rejected items.
5. **A test-first proof of content-type behavior** (`/content/e`
   non-JSON body) before attempting the direct-parse pageData optimization,
   and showing the old response-status matrix in the prompt.

---

## 14. Structured pain-point backlog (deep-research style)

Each entry mirrors the `research-daher/painpoints.md` pattern: what happened,
evidence, impact, concrete fix ideas, acceptance criteria and status. The
existing sections above contain the full narrative; this section is the
actionable index.

### PP-01. Shared-host CPU noise makes small effects unmeasurable

**What happened.** Load average ranged from ~3 to ~41 during the work, with
background services and parallel sessions consuming CPU. Several A/B runs
produced CVs of 10–51%; a raw-body comparison had POS `0.67×` with CI
`[0.26, 1.73]`, and a unique-page comparison had index `0.84×` with CV 35%.

**Evidence.** Sections 1.1, 2.2; raw JSONL samples in local `ab-*.jsonl`.

**Impact.** Small optimisations (`toEuro`, `JsonPrimitive`, request IDs,
auth-header cache, raw-body key) could not be resolved by throughput A/B even
when their code logic was sound; time was spent rerunning noisy comparisons.

**Ideas to fix in detail.**
1. Add a host-noise preflight to the benchmark runner that prints loadavg and
   CPU busy, and optionally aborts/warns above a configured threshold.
2. Use finer paired interleaving (short samples, many reps) and record raw
   per-round values; report medians and paired log-ratio CIs.
3. Run both server and load client under a fixed CPU affinity/CPU set
   consistently for A and B, and document that absolute numbers are not
   comparable to unpinned runs.
4. Add CPU-time microbenchmarks (single-thread render/write work) so changes
   below throughput noise can still be evaluated; validate with JFR.
5. Keep a dedicated quiet measurement slot/machine for final numbers.

**Acceptance criteria.** A benchmark run reports host load and CV; results
above a CV threshold are flagged/retried; paired raw samples are retained;
small render-path changes have a CPU-time check independent of host jitter.

**Status.** Partially mitigated (paired runner, raw JSONL); noise preflight
and CPU-time render benchmark open.

### PP-02. JIT warmup and long-lived baseline bias

**What happened.** A long-lived baseline accumulated JIT state across runs
while each candidate was freshly restarted. The delivery endpoint ramped from
8k to 42k req/s across measured rounds, producing a false index regression
`0.90×` and wide CIs.

**Evidence.** Section 1.2 ramp table; `ab-lockbatch` raw samples.

**Impact.** Misleading A/B conclusions; misleading early decision to keep
revisiting index and delivery.

**Ideas to fix in detail.**
1. Always start both A and B servers fresh per comparison and warm both for
   the same time per endpoint (currently 3 s in external helper).
2. Add an automatic plateau check: inspect per-round throughput and extend
   warmup (or mark the run unstable) if the last rounds still trend upward.
3. Include server start time and a warmup summary in JSONL/markdown output.
4. Keep JVM flags identical between A and B; avoid letting one build run
   unrelated endpoints first unless both do.
5. Commit the fresh-server helper in the repo so the method is reproducible.

**Acceptance criteria.** Both builds start fresh; per-round values show no
significant monotonic ramp; the helper is in the repository; reports include
warmup duration and per-round samples.

**Status.** Mitigated ad hoc; helper outside repo and plateau detection not
implemented.

### PP-03. JFR profile distortion and misleading ancestor attribution

**What happened.** JFR lowered throughput roughly by half; sample stacks put
kernel/plugin ancestors high in percentages, and an NPE-check intrinsic
appeared as a hot leaf due to safepoint attribution.

**Evidence.** Section 1.3–1.4; unique-page profile 23.4k vs ~44k req/s;
hit-path profile ancestor shares.

**Impact.** Early profiles overemphasised broad plugin names and could not be
used for absolute throughput comparisons.

**Ideas to fix in detail.**
1. Never compare absolute throughput from profiled runs; use JFR only for
   relative leaf-method ranking.
2. Keep/script the stack aggregator that reports leaf methods and caller
   contexts separately.
3. Profile both warm cache-hit and cache-busting workloads, and record build
   commit + flags with the profile.
4. Cross-check a profile hotspot with a local microbenchmark (as done for
   `String.hashCode` vs `Arrays.equals`/`String.equals`).

**Acceptance criteria.** A repeatable analysis script outputs leaf and caller
tables; every optimisation from a profile has a corresponding microbench or
A/B check.

**Status.** Manual aggregation used; script not committed.

### PP-04. A/B benchmark runner limitations

**What happened.** The runner initially measured only warm repeated pages; it
had no way to traverse the render path. The first cache-buster used a query
parameter that content pages ignore. It lacks barrier synchronisation,
latency histograms/percentiles, memory/allocation metrics, and a true
cold-cache mode; `bench-server.sh --no-warmup` is not truly cold.

**Evidence.** Sections 2.1, 2.5, 3.3; `scripts/bench-ab.py`,
`scripts/bench-http.c`.

**Impact.** Render optimisations were invisible in early A/B; unique-page
profiles were dominated by a cache hash that was not the intended target;
docs overstate cold-cache coverage.

**Ideas to fix in detail.**
1. Keep body-field cache busting (`BUST=1` body `{"_b":"<digits>"}`), and add
   documented modes: repeated identical, ignored-field unique, and
   state-changing/input-changing requests.
2. Add a start barrier (pthread condition/barrier or atomic release) and
   per-worker latency histogram (p50/p95/p99) to `bench-http.c`.
3. Record median and trimmed statistics alongside mean/SD/CV; make
   `bench-ab.py` testable with unit tests for t-interpolation and paired
   ratio.
4. Separate JIT-cold, validation-cache-cold and response-cache-cold regimes;
   rename/document `--no-warmup` accurately or add explicit cache-cold mode.
5. Verify response body equality/hash, not just byte length, in preflight.
6. Add optional server start/stop with pidfiles and port checks to the repo
   script.

**Acceptance criteria.** Runner produces repeatable raw samples for both
cache-hit and cache-miss workloads; latency percentiles and barrier exist;
statistical functions have tests; no doc claims true cold-cache coverage
without a matching mode.

**Status.** `--bust` implemented; other items open.

### PP-05. Baseline artifacts, temp directory loss and build-info hash drift

**What happened.** The temp baseline distribution vanished; rebuilding from
`git archive 2fd8888` produced a different jar hash because
`build-info.properties` embeds `builtAt`. Multiple dist snapshots were needed
for stepwise A/B.

**Evidence.** Section 1.5; jar hash `63541a011eae0c68` vs
`e98077fdd9f780a7`; preflight index size warning 13812 vs 13811.

**Impact.** Risk of comparing wrong binaries; time spent rebuilding and
tracking snapshots.

**Ideas to fix in detail.**
1. Put a `scripts/build-baseline.sh` in the repo that uses `git archive`/
   worktree into a persistent cache directory and verifies the target commit.
2. Hash the class files or source commit rather than the jar containing a
   timestamp; print both in benchmark metadata.
3. Keep A/B dist snapshots with labels in a stable cache directory; clean up
   only explicitly.
4. Include commit SHA/build-info in preflight metadata and treat build-info
   size differences as known-informational.

**Acceptance criteria.** One command builds a named baseline; benchmark
metadata records commit/class hash; no dependency on `/tmp` survival;
preflight can distinguish expected uptime/build-info size differences.

**Status.** Mitigated manually with cached dists; script not in repo.

### PP-06. `Messages` false-positive hotspot and attribute-cache regression

**What happened.** Static analysis estimated 10–30% gain from removing
synchronized `Properties`; measured gain was ~1.02× unresolved, and caching
messages in call attributes made POS `0.98×` resolved slower.

**Evidence.** Sections 3.1, 10 C-04/C-05, 11 N-01; `MessagesTest`.

**Impact.** A pass was spent on a small hotspot while lock contention was
dominant; added attribute complexity had to be reverted.

**Ideas to fix in detail.**
1. Keep immutable map + fast header parser (clean, tested).
2. Do not add per-call attribute caching for cheap pure lookups; measure
   attribute overhead if needed.
3. If profiling shows message formatting later, add an early brace check and
   pre-parsed immutable templates; test all bundled messages with
   `MessageFormat` parity.
4. Profile before choosing the next target; require a profile leaf or
   microbench before a high-priority ranking.

**Acceptance criteria.** Existing message/locale parity and concurrent tests
pass; any new formatting cache has benchmark evidence; no per-request
attribute churn without A/B support.

**Status.** Immutable map kept; template pre-splitting optional; no further
work justified yet.

### PP-07. `MockBackendApi` lock, POS N+1 reads and revision audit

**What happened.** A single coroutine `Mutex` guarded all reads and writes;
POS made 15+ locked inventory lookups per render. Replacing with
`ReentrantLock` and adding a global `stateRevision` required auditing 36
mutating methods; early returns/exceptions also bump revision by design.

**Evidence.** Sections 3.2, 13.1; `MockBackendFlowsTest` all-mutator revision
test; A/B lock/batch gains.

**Impact.** High complexity in invalidation invariant; a missed mutator could
serve stale cached pages; `locked(write=true)` semantics need discipline.

**Ideas to fix in detail.**
1. Consider read snapshots/`ReentrantReadWriteLock` only if a future profile
   shows read contention; keep mutation serialization and revision bump
   atomic.
2. Hoist `DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")` to a constant
   in `notify`/`timestamp`; avoid recreating per mutation.
3. Make `locked(write=true)` hard to misuse: separate `read`/`write` helpers
   or enforce via test/reflection that every mutator bumps revision.
4. Keep the all-mutators test; add a missing-mutator check if methods are
   added later.

**Acceptance criteria.** All mutators bump revision; concurrent stress test
passes; no stale page after every mutation type; formatter not rebuilt per
write.

**Status.** Core implemented/tested; read-lock/formatter/helper refinement
open.

### PP-08. Response-cache key and lifecycle correctness

**What happened.** The renderer cache needed to cover route, method, body,
language, viewport, caller identity, backend revision and time bucket; index
uptime has fractional-second alignment; time-clock page left uncached;
mutating builds must not be stored; external backends bypass cache; query
removed from key after route audit; clear-all eviction at 256.

**Evidence.** Sections 3.3, 13.1; `PageCacheTest` mutation/dimension tests;
`ab-pagecache` gains; raw-body key change in commit `49fcb40`.

**Impact.** Any missed dimension is a cross-user/authorization leak or stale
page; any over-strict dimension reduces hit rate.

**Ideas to fix in detail.**
1. Document and test the set of time-dependent routes centrally; add a route
   audit/checklist for new `respondPageCached` handlers.
2. Add tests for >maxEntries churn and consider a two-generation/bucketed
   eviction instead of full `clear()`; keep max entries bounded and
   configurable.
3. Add hit/miss/eviction counters (internal metrics) without exposing data.
4. Add an explicit E2E test matrix: GET vs POST, language, viewport, token,
   query, body variants, backend mutation, time bucket rollover, external
   backend -1.
5. Confirm `method` is safe to keep or remove for GET/POST sharing; keep if
   any handler could differ.
6. Guard future query-reading handlers by documenting the key invariant.

**Acceptance criteria.** All key dimensions tested; mutation-during-render
never cached; bounded memory under churn; cache hit/miss observable; no
stale response in E2E mutation tests.

**Status.** Core key + tests done; eviction/metrics/cross-route test matrix
partially open.

### PP-09. Schema validation cache full-JSON hash

**What happened.** On unique-body cache misses, `validateCached` hashes the
newly allocated 23 KB page JSON via `ConcurrentHashMap.containsKey`, taking
25.03% of unique-page JFR samples (370/1,478) with ~1.3–2 µs per map lookup.

**Evidence.** Sections 3.4, 10 C-10; microbench: fresh `String.hashCode`
~1.6–2.0 µs, `Arrays.equals` ~0.31 µs, warmed `String.equals` ~0.30 µs.

**Impact.** The single largest identified unique-page CPU hotspot; response
cache masks it on warm repeated pages, but unique/mutating states pay it on
every build (plus schema walk on actual miss).

**Ideas to fix in detail.**
1. Replace the full-string map key with a cheap non-unique signature (length
   + sampled characters from several positions) mapping to a stored validated
   string; hit only when `stored == json` full equality succeeds. A collision
   causes a safe validation miss, never a false valid result. This avoids
   full-string hashing while preserving exactness; collisions only affect
   performance.
2. Alternatively compare pre-encoded UTF-8 bytes with `Arrays.equals`
   (~0.31 µs vs 2 µs hash) using a cheap length/sample bucket, storing bytes
   (the same response bytes the renderer already needs).
3. Ensure invalid JSON is never stored; bound bucket/entry memory; keep
   clear-all or test a lock-free rotation.
4. Add tests: invalid JSON, collision bucket exactness, >128 entries,
   concurrent validateCached, parity with uncached validate.
5. Measure unique-page + normal hit profiles after change; document exactness
   proof.

**Acceptance criteria.** Unique-page profile no longer shows `utf16hashCode`
as top cost; collision tests prove invalid/different strings never hit;
cache bounded; full test suite passes; A/B unique-page shows improved mean
with CI or CPU-time microbench proves it.

**Status.** Open; signature/bytes idea identified from microbench evidence.

### PP-10. `pageData()` content-type and body handling

**What happened.** Old `receive<Map<String, JsonElement>>()` ignores bodies
with missing/`text/plain` Content-Type, returning emptyMap; `/content/e`
with such body then builds `Text("")` and fails schema regex `\S` (500).
Direct `receiveText` parse A/B was neutral; raw body key optimization later
deferred JSON parsing until cache miss.

**Evidence.** Sections 3.5, 10 C-06/C-07, 11 N-02/N-19; `PageCacheTest`
no-body/`{}`/malformed/non-object/non-JSON content type tests.

**Impact.** Changing content-type behavior would alter status codes/error
semantics; per-hit body parse wasted CPU on cache hits.

**Ideas to fix in detail.**
1. Keep content-type gating and empty/malformed fallback identical; add a
   table-driven test for content types, charsets, whitespace, `{}`, `null`,
   arrays, malformed JSON, chunked/no-CL.
2. Keep raw body in call attribute and parse lazily; verify body cap behavior
   for >512 chars and signature-sized payloads.
3. Consider caching parsed `PageInput` alongside raw body on a miss for
   repeated `call.pageInput()` calls (if profiling shows need).
4. Add regression test that `/content/e` with non-JSON body still returns the
   same status as old behavior (document if intentional 500 is undesirable;
   separate product decision).

**Acceptance criteria.** Body/content-type matrix tests pass; cache hits do
not invoke serializer lookup/parse; no double body read; large bodies bypass
cache safely.

**Status.** Raw-body key + tests implemented; direct parse reverted; no
perf-resolved A/B yet.

### PP-11. Ktor JWT overhead and auth semantics

**What happened.** Ktor's default JWT path ran a token68 regex per request
and re-parsed payload with Jackson on every request (~17% samples), even with
RSA verify cached. `HttpAuthHeader.Single` is final and `getBlob` uses
`instanceof`, blocking a custom header cache. Replaced with
`JwtAuthenticator` identity cache + direct Bearer parser + direct challenge
header; SSE/`/hello` migrated.

**Evidence.** Sections 4.1–4.4, 10 C-03/C-11; auth matrix table; JWT tests;
A/B auth resolved on index/inventory.

**Impact.** Security-sensitive rewrite; must preserve optional-auth
challenge on any present invalid header, no-expiry rejection, blank username
rejection, claims defaults, license gate and 401 `WWW-Authenticate`.

**Ideas to fix in detail.**
1. Keep edge tests for auth matrix and malformed claims; add concurrency test
   for identities (exists) and cache bound/expiry tests (exists).
2. Avoid caching invalid tokens (security) and keep expiry leeway exact.
3. Make `CachedJwtVerifier`/`JwtAuthenticator` clocks testable together, or
   use a small verifier interface to remove the 1.2 s sleep test.
4. Check whether `Authorization` header cache can be combined with identity
   lookup hash or request context without regressing attribute overhead.

**Acceptance criteria.** All auth E2E/invariant tests pass; no regex/Jackson
payload parse on identity-cache hits; cache bounded/expires; challenge
header/status matches old behavior.

**Status.** Implemented/tested; further micro-tuning optional.

### PP-12. SSE route interceptor receiver resolution

**What happened.** `intercept(ApplicationCallPipeline.Call)` inside
`route("events") { ... }` bound to outer `Application.intercept` instead of
`Route.intercept`; SSE routes served 200 without token and the security test
hung for 60 s.

**Evidence.** Section 4.3; decompiled `RoutingKt` call to
`Application.intercept`; fixed with typed `events = route("events") {}` and
`import io.ktor.server.routing.intercept`.

**Impact.** Security test hang blocked the test suite; potential auth bypass
if not caught.

**Ideas to fix in detail.**
1. Add a regression test for valid SSE token too (or at least both SSE paths
   no/invalid token + status/header assertion).
2. Prefer explicit route-level pipeline helpers with typed `Route` variables
   in routing code; check compiled calls when adding interceptors.
3. Keep the SSE auth route outside generic cached routes and document it.

**Acceptance criteria.** No-token/invalid-token SSE → 401 with challenge and
never hangs; valid token establishes stream; no unreviewed `Application`
intercept for route-local checks.

**Status.** Fixed; valid-token SSE test still a desirable addition.

### PP-13. Remaining Ktor/framework/header/path/logging overhead

**What happened.** Cache-hit profile after auth cache still spends CPU across
`guarded` (17% sample stacks), CallLogging (16.7%), MDC (13.9%), HttpParser
(11.8%), CharArrayBuilder (7.6%), Logback (6.9%), pageData (4.8%), routing
resolve (4.8%), auth header/Authenticator (8%), DefaultHeaders (3.1%),
response write (1.2%).

**Evidence.** Section 4.6; `hit-pos2.jfr` leaf table.

**Impact.** No single 20% hotspot remains; many small framework allocations
and repeated lookups cap cache-hit throughput near 44–60k req/s.

**Ideas to fix in detail.**
1. Add a request-scoped lightweight metadata object (path, module/app,
   method, parsed language, viewport) computed once and reused by guard,
   PageRenderer, CallLogging; avoid per-request attribute churn for rarely
   reused values (measure before keeping).
2. Precompute non-module content paths / cache `moduleForContentPath` where
   safe; avoid duplicate `pageApp()`/policy work.
3. Make access logging configurable (e.g., environment-driven level or
   async logger settings) while preserving default log format; measure default
   vs configured behavior separately.
4. Evaluate Ktor `DefaultHeaders`/`CORS`/compression early-exit costs and
   header access counts; avoid behavior changes without tests.
5. Use `leaf` JFR profiles and CPU-time microbench before every change.

**Acceptance criteria.** Each micro-optimisation has a measured CPU-time or
quiet-host A/B delta; observable headers/log format/permissions unchanged by
default; header/body path tests pass.

**Status.** Partly addressed (auth header, body cache, AppScope); rest open.

### PP-14. Wire payload default-field omission

**What happened.** Subagent D proposed `encodeDefaults=false`/nullable
`children` to drop `"children":[]`, `"payload":{}`, `"parameters":{}`.
Snapshots show 113 empty children in gallery, 63 in index, 26 capabilities,
23 images; schema generally allows omission and client models default empty.

**Evidence.** Section 3.9, 10 C-15; snapshot counts.

**Impact.** Could shrink payload/render validation/serialization and network
bytes, but changes public protocol snapshots and risks older clients.

**Ideas to fix in detail.**
1. Write a protocol compatibility note and decide whether omitted defaults are
   allowed for all supported client versions/platforms.
2. Prototype in a branch; regenerate snapshots; run server/client tests
   including Android/iOS/wasm decode tests and compare payload sizes/CPU.
3. If accepted, bump protocol docs/schema notes and add explicit tests for
   missing defaults decoding as empty/null.
4. Otherwise keep explicit defaults and document why.

**Acceptance criteria.** Cross-platform client tests pass with omitted
defaults; schema validation passes; snapshot diff reviewed; performance
A/B shows benefit; owner approves protocol change.

**Status.** Blocked on product/protocol decision.

### PP-15. Client-side performance opportunities

**What happened.** Almost all measurements were server-side. Client code has
obvious low-risk candidates from inspection:
`Validation.kt:27` compiles `Regex(pattern)` on every `errorFor` call;
`PageValue.kt:69` calls `doubleOrNull` then parses `content.toDouble()` again;
`ComponentRenderer.kt:958,1357` uses `Json.decodeFromJsonElement<String>`
even for known string data; `NetworkClient.kt:21` sets `prettyPrint = true`
for outgoing JSON. None was benchmarked on JVM/Android/iOS/wasm or changed.

**Evidence.** Section 6.4; code line references above.

**Impact.** Possible per-frame/keystroke/request savings left on table; no
evidence to prioritise client work yet.

**Ideas to fix in detail.**
1. Add a small JVM client microbenchmark/test harness for validation, JSON
   decode, page value conversion and request serialization.
2. Memoize compiled regexes in a bounded cache (or compile at model parse
   time) preserving invalid-pattern behavior; add `ValidationTest`.
3. Replace double parse with one `toDoubleOrNull()`; add tests for
   numeric/boolean/string/JsonNull/Raw.
4. Use existing `component.stringData()` instead of JSON serializer in
   `ComponentRenderer`; run component tests.
5. Decide whether outgoing prettyPrint=false is compatible with request
   snapshots/tests; reduce bytes/serialization if so.
6. Benchmark on Android/wasm/iOS where feasible; keep changes low risk.

**Acceptance criteria.** Client tests pass on all platform targets; microbench
shows measurable improvement or zero regression; request-body snapshots
updated intentionally.

**Status.** Open; unverified suggestions.

### PP-16. Subagent failure modes and review protocol

**What happened.** One subagent never started due to a NUL character in the
prompt; subagent D inspected a concurrently edited tree and produced stale
line numbers/overlapping recommendations; impact estimates from subagent A
were overconfident; subagent D suggested risky protocol/locale changes.

**Evidence.** Section 6; sessions `ses_d40751111ffenjBQrTMYmpdFJB`,
`ses_d4075110bffdvbUwEEiNYoZytG`, `ses_d4075110bffeUKuagiSCaL0s43`,
`ses_d3e4c4805ffegxGWSTg2LvdsPL`, plus current frozen-scope audits.

**Impact.** Wasted analysis passes, stale references, risk of adopting unsafe
recommendations without tests.

**Ideas to fix in detail.**
1. Subagent brief must include exact commit/ref, working-tree state, known
   measurements/negative results, and explicit "separate facts from
   hypotheses; include file:line; list risks/acceptance criteria".
2. Sanitize prompts: reject/replace NUL/control characters before dispatch;
   provide a fallback plain-text brief if schema snippets contain them.
3. Freeze the working tree (or tell agents it is dirty and to treat line
   numbers as approximate) during read-only audits; avoid inspecting while
   editing same files.
4. Use independent verification: code-reading suggestions are not accepted
   without tests/A-B/microbench; protocol/locale changes require explicit
   compatibility review.
5. Split tasks into mutually exclusive scopes; don't ask one agent to cover
   everything.

**Acceptance criteria.** Every subagent report includes commit/assumptions;
no NUL failures; recommendations classified as proven/probable/unproven;
reviewer tests any accepted suggestion before commit.

**Status.** Process mitigations documented; frozen-scope audits in progress.

### PP-17. Stale performance documentation and reproducibility gap

**What happened.** `docs/performance.md` still describes `79cb23b → 2fd8888`
results and per-request rebuild/validation behavior that `ed9f958` changed;
it says `--no-warmup` measures cold caches, which is misleading; new
`bench-ab.py --bust` mode and fresh-both-server methodology are undocumented
there. `README.md` benchmark references may also be stale.

**Evidence.** Section 7; `docs/performance.md:8-20, 154, 173-183`;
`README.md:186-187`; timeline commit `49fcb40`.

**Impact.** Users cannot reproduce current gains or understand cache
invalidation, warmup requirements, or unique-page trade-offs.

**Ideas to fix in detail.**
1. Update `docs/performance.md` with new A/B tables (`2fd8888` vs `ed9f958`/
   `49fcb40`), paired mean/SD/CI and methodology (fresh both, warmup,
   `--bust` body field, host-noise caveats).
2. Document response cache key/invalidation, JWT identity cache, raw-body
   parsing, AppScope scope, request ID/UUID, `toEuro` locale behavior.
3. Correct `--no-warmup` wording: distinguish JIT-warm/cache-warm; explain
   what can actually be measured.
4. Link `painpoints.md` as retrospective and update tuning guide with cache
   sizes/eviction trade-offs.
5. Add example commands using a committed fresh-server A/B helper.

**Acceptance criteria.** Docs commands reproduce reported results on a quiet
host; numbers match local artifacts; no false cold-cache claim; README/docs
cross-links consistent.

**Status.** Open.

### PP-18. Test/compile/build iteration friction

**What happened.** Compile errors from `ContentType.match` import, Kotlin
signed hex range, missing/duplicate test imports; wrong test expectations
(stock 7 vs 8, message pattern, render counts); an SSE test hung 60 s; pycache
generated untracked; Gradle test filter output unexpectedly included another
test class.

**Evidence.** Sections 5.5, 9.5; tests `PageCacheTest`, `MessagesTest`,
`RequestIdTest`, `JwtAuthenticatorTest`.

**Impact.** Extra edit/test cycles; one full test run 1m13s instead of ~13–33s
due to timeout.

**Ideas to fix in detail.**
1. Add `.gitignore` entries for `__pycache__/` and temporary benchmark files
   if generated inside repo.
2. Keep JWT expiry test fast/clock-injectable (or isolate with clear timeout).
3. Compile/test incrementally: `compileKotlin`, targeted tests, then full
   suite; check `git status` for generated files.
4. When writing tests, derive expected values from the same pattern/input
   rather than hard-coding unverified strings; run focused test immediately.
5. Verify import/member APIs with compiler errors early; use explicit types
   in tricky Kotlin routing interceptors.

**Acceptance criteria.** No untracked generated files before commit; tests
deterministic/fast; full suite passes within timeout; no hung network/SSE
test.

**Status.** Mostly resolved by practice; `.gitignore` optional.

### PP-19. Background shell/tool loss

**What happened.** Final rawbody2 A/B background shell errored
`Shell.NotFoundError`; dist was built but no results were written; similar
temp artifacts disappeared between turns.

**Evidence.** Section 5.4; `~/.cache/sdui-bench/rawbody2-dist` exists
13:21; no `ab-rawbody2.*`.

**Impact.** Missing clean A/B evidence for rendered-path batch; required
manual state check and careful reporting of unresolved status.

**Ideas to fix in detail.**
1. Before ending/retrying a backgrounded job, check git status, dist
   timestamps, result files, and running processes/PIDs.
2. Run long benchmarks writing results to a stable cache path (outside shared
   temp) and capture exit code/status file; prefer a committed script that
   can be rerun.
3. Split build and benchmark into separate short foreground steps when
   possible; keep background jobs time-bounded and resumable.
4. Record failed/missing results in negative log (done here).

**Acceptance criteria.** Every completed benchmark has markdown+JSONL+exit
status; failed jobs leave a detectable marker; no duplicate server processes
after loss.

**Status.** Mitigated by state-check protocol; evidence gap remains until
rerun on quiet host.

---

## 15. Suggested next improvements (priority order)

### P0 — highest payoff / lowest risk

1. **Update `docs/performance.md` and README with current reproducible
   measurements** (PP-17). Include fresh-both-servers warmup method, `--bust`
   unique-page results, cache/JWT/backend changes, and correct cold-cache
   wording.
2. **Commit a reproducible fresh-server A/B helper and improve
   `scripts/bench-ab.py`** (PP-02/04/05): pidfiles, fresh server start/stop,
   host-load/CV warnings, raw round logs, plateau check, barrier/latency
   options, unit tests for statistics.
3. **Run one clean, quiet-host A/B of `49fcb40` vs `2fd8888`** across all
   endpoints (repeated + `--bust`) and save results; use CPU-time microbench
   for render-path deltas if throughput noise remains (PP-01/19).

### P1 — high value

4. **Optimize schema validation cache lookup without losing exactness**
   (PP-09): sampled-signature bucket + full `String`/`byte[]` equality (or
   `Arrays.equals` on response bytes) with collision/eviction/concurrency
   tests and unique-page profile/A-B verification. This is the largest proven
   remaining CPU hotspot.
5. **Cache-request metadata and reduce framework overhead** (PP-13): path/
   module/language/viewport once per request, precomputed app cache lookup,
   optional access-log level config; measure leaf CPU and A/B.
6. **Response-cache lifecycle hardening** (PP-08): churn test >256 entries,
   hit/miss metrics, bounded eviction improvement, route audit/time-dependent
   route documentation.
7. **Client quick wins with tests/benchmarks** (PP-15): regex cache,
   `PageValue` single parse, `ComponentRenderer` string data,
   `prettyPrint=false` decision; measure on JVM/Android/wasm.

### P2 — quality/process

8. **Decide wire default omission project** (PP-14): protocol compatibility
   review + cross-platform tests + optional prototype; only then update
   snapshots.
9. **Harden auth test clock and SSE valid-token regression** (PP-11/12):
   remove 1.2 s sleep if verifier clock injectable; add valid SSE test.
10. **Make `MockBackendApi` maintenance safer** (PP-07): hoist
    `DateTimeFormatter`, consider read/write lock only if profiled; enforce
    mutation revision test when adding methods.
11. **Add `__pycache__`/benchmark temp hygiene** (PP-18) and keep the
    subagent brief template (PP-16) in docs/tooling.
12. **Keep this negative-evidence ledger current** when trying new
    optimizations: record experiment, result, evidence, disposition.

---

## 16. Open decisions / anchor-blocked questions

These are not code problems that can be resolved by more local testing alone;
they need an owner/product decision:

1. **Protocol payload defaults** (PP-14): Are older deployed clients across
   all platforms guaranteed to accept omitted `children`, `payload`,
   `parameters`? If not verified, keep explicit defaults.
2. **Observability trade-off** (PP-13): Is changing/configuring access log
   level/MDC acceptable for deployments? Default must stay compatible unless
   explicitly configured.
3. **Runtime schema validation policy** (PP-09/docs): Must every new page
   state always be schema-validated, or can a deployment opt into a
   trusted-page/fast-validation mode? The current contract keeps validation;
   a signature-cache optimization should preserve exact validation semantics.
4. **Client target priority** (PP-15): Which platform (JVM, Android, iOS,
   wasmJs) matters most for client latency/CPU? Need target device/profile for
   meaningful benchmarks.
5. **Benchmark target regime**: Is the primary production regime loopback
   HTTP/1.1 no-compression cache hits, real gzip/TLS browser/native clients,
   or unique mutating traffic? The cache made repeated-page throughput much
   higher; priorities differ by workload.
6. **Documentation publication**: This pain-point retrospective lives in the
   repository; confirm whether it should remain public alongside product docs
   or move to private notes.

---

## 17. Deep-research process lessons for future runs

- Start with **claims → evidence → disposition**, not conclusions; keep
  `proven` (measured with CI), `probable`, `unproven`, `disproven`, `blocked`
  explicit.
- Broaden first, then verify: list many candidate optimizations and negative
  results; do not promote guesses to facts. Use frozen-scope subagents in
  parallel for independent angles; give them commit SHA, known evidence, and
  require file:line citations and acceptance criteria.
- Freeze or clearly label a dirty worktree for read-only agents; avoid
  concurrent edits to inspected files.
- Measure the workload you care about: warm hits and unique/miss paths have
  completely different hot lists; add cache-busting modes and retain both.
- Restart both A/B builds fresh, warm both equally, record per-round raw data,
  and treat high-CV/unresolved results honestly rather than declaring wins.
- Record negative evidence in the same place as successes; it prevents a
  future run from re-trying query cache-busters, attribute memoization,
  direct `pageData` parsing, fake-clock JWT tests or Ktor `Single` caching.
- Keep reproducible scripts and artifacts out of shared temp dirs; commit
  measurement helpers (or clearly document them) so the next run does not
  repeat lost-baseline/tooling pain.

---

## 18. Status addendum after `21cc2b7` and follow-up fixes

The earlier sections are a historical retrospective; several items were fixed
after they were written:

- **Fixed in `21cc2b7`:** response-cache Content-Type wrong-hit gap (S1),
  one-second universal time bucket removed (S2), schema validation cache now
  uses sampled signatures + exact `String.equals` (S3), structured
  `RenderIdentity`/claim-based page cache identity and collision-free
  serialization (S4), `AppScope` on bypass builds and scoped direct handlers
  (`notifications/clear`, `inhouse/time`), `notificationsapp`/`imagesapp`/
  `capabilitiesapp`/`galleryapp`/`bapp` app policies (S5), two-generation
  bounded response cache (S6), cached-identity/auth-header/request-ID and
  raw-body key work, deterministic `bench-http.c`/`bench-ab.py` fixes (global
  16-digit BUST counters with base offsets, NUL termination, start barriers,
  timeouts, latency percentiles, host load/CV warnings, managed fresh
  servers, preflight in bust mode, medians/metadata) and benchmark unit tests.
- **Follow-up implementation in this batch:** `RenderIdentity` sealed type
  removes delimiter collisions; `InfoCenterViewModel` batches
  `contactSummaries`; `WarehouseViewModel` reads `warehouseNames()` once;
  `MockBackendApi` hoists the UTC formatter; `BackendReadCache` uses structured
  keys and TTL-after-load; `CapabilityRequest.resultKey` is non-null and
  defaults like the DSL; client fixes compile validation regex lazily, make
  outgoing JSON compact, use `stringData()` in EditText/SignaturePad, remember
  ImageRequest/QR parsing, single-parse `PageValue.fromJson` and one-pass
  `PageDataStore.snapshot`; docs/performance.md, README, server, architecture,
  scaling and development docs were corrected; deterministic
  `scripts/check-bench.sh`, `scripts/check.sh`, `scripts/build_baseline.py`
  and Python/bench-http tests added; `__pycache__/` ignored.
- **Still open or needing decision/measurement:** quiet-host A/B of current
  HEAD (post-`21cc2b7` + follow-up) vs `2fd8888` for both warm and `--bust`
  workloads; client benchmark harness; wire-default omission
  (`@EncodeDefault(NEVER)`) remains a protocol decision; request metadata
  parameter-passing (`ContentRequestMeta`/`PageContext` into cached builds) is
  designed but not yet applied; precompressed responses, access-log/MDC
  configurability, safe single-flight, and backend snapshot/RW-lock changes
  remain benchmark-gated future work.
