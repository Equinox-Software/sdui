# Performance

This page documents how the server and client spend time, what was optimized,
how to measure changes, the measured evidence, and how to tune the caches. The
main principle is: **keep the JSON Schema contract enforced, but never do the
same work twice for the same payload, token or request.**

## How to read these numbers

- **Sample unit is one paired round, not one request.** The A/B runner reports
  the arithmetic mean, sample SD, CV, median and 95% CI per build, plus the
  paired geometric-mean ratio `exp(mean(ln(B/A)))` with a t-interval.
- **Per-endpoint CIs are exploratory.** With 10 endpoints the independent-null
  chance of at least one false “resolved” is ~40%; use “resolved” as a lead,
  not family-wise proof.
- **Warm repeated pages vs unique inputs are different workloads.**
  - Repeated identical requests hit the dynamic response cache (`PageRenderer`)
    and only write stored bytes.
  - `--bust` sends a unique body field per request and measures
    render/validate/serialize plus response-cache and validation-cache lookup
    bookkeeping, **not** cache-hit throughput. Static endpoints ignore the body.
- **There is no true cold-cache mode.** `--no-warmup` only skips the script’s
  warm-up phase; the JVM/JIT and process start remain warm.
- Absolute throughput varies with host load. The runner prints host load and
  warns when CV exceeds 15% or host load is high; re-run on a quiet host
  before drawing conclusions from small deltas.

## Benchmark tooling and commands

Prerequisites: JDK 21, `cc` (or `$CC`), `curl`, `python3` (stdlib only), `git`.

```sh
# deterministic tests for benchmark tooling (no JVM/network; fake HTTP server)
scripts/check-bench.sh

# deterministic verification dispatcher: scripts / server / client / backend
scripts/check.sh --scripts-only
scripts/check.sh --server
scripts/check.sh --all            # scripts + server + backend + client if Android SDK found

# build a named baseline distribution from a git ref into ~/.cache/sdui-bench
python3 scripts/build_baseline.py --ref 2fd8888 --label baseline
python3 scripts/build_baseline.py --ref HEAD --label candidate --force

# fresh-server paired A/B (starts both distributions on 18081/18080, logs, cleans up)
python3 scripts/bench-ab.py \
  --a-dist ~/.cache/sdui-bench/baseline-dist \
  --b-dist ~/.cache/sdui-bench/candidate-dist \
  --label-a baseline --label-b candidate \
  --warmup 3 --reps 8 --seconds 1.5 --concurrency 50 \
  --only "pos,index,delivery,inventory" \
  --jsonl /tmp/opencode/ab.jsonl --markdown /tmp/opencode/ab.md

# render/validate/serialize path (unique 16-digit body counter per invocation)
python3 scripts/bench-ab.py --a-dist ... --b-dist ... --bust \
  --warmup 3 --reps 8 --seconds 1.0

# quick single-build smoke (fixed port BENCH_PORT default 18080 or BENCH_BASE)
scripts/bench-server.sh --seconds 3 --concurrency 50
```

`build_baseline.py` uses `git archive` into a persistent cache directory and
records commit, tree, jar SHA-256, class SHA-256 (timestamp-independent) and
build info. `bench-ab.py` starts/deletes managed servers via process groups,
verifies `/health` instance identity, sanitizes benchmark-relevant env vars,
runs preflight in the measurement mode, and supports `--max-load` and
`--cv-warn`. `bench-http.c` connects all workers before a start barrier,
records latency percentiles and uses timeouts; `BUST=1` uses a globally unique
16-digit counter with a deterministic per-invocation base offset from the
runner.

## Current optimization summary

| Change | Commit | Mechanism | Evidence status |
| --- | --- | --- | --- |
| Backend lock + POS batch + revision | `ed9f958`, `21cc2b7` | `ReentrantLock`, single `inventoryItems()` read, `stateRevision`; `ContactSummary` batching | proven throughput win (see historical records) |
| Dynamic response cache | `ed9f958`, `21cc2b7` | `PageRenderer` validated UTF-8 bytes, 256-entry two-generation cache, key covers path/body+JSON-ness/language/viewport/structured identity/variant/revision; mutation-during-render excluded; external backend bypass | proven throughput win; key correctness tested |
| JWT identity cache | `ed9f958`, `21cc2b7` | `JwtAuthenticator` parsed claims keyed by raw header until `exp+3s`; structured `RenderIdentity` for page cache | probable (resolved on 2 endpoints; tests) |
| Schema validation cache | `3c5c1a2`, `21cc2b7` | 128-entry sampled-signature index with exact `String.equals` hit; invalid never cached | correctness proven; JFR showed 25% hotspot removed by signature lookup (no clean A/B yet) |
| Raw body key / lazy parse | `49fcb40`, `21cc2b7` | body read once per call, keyed as raw text; JSON parsed only on cache miss | tests + code-level; final A/B noisy/lost |
| Immutable `Messages` + parser | `ed9f958` | immutable map, lazy bundles, allocation-light `Accept-Language` | small/neutral A/B; kept for clarity/tests |
| `toEuro` + `JsonPrimitive` | `49fcb40` | locale-aware integer formatter with exotic fallback; direct `JsonPrimitive` | correctness tested; perf A/B unresolved under host noise |
| Auth header/request ID | `49fcb40`, `21cc2b7` | per-call header cache; `ThreadLocalRandom` UUID v4 | format/concurrency tested; small A/B unresolved |
| Client low-risk fixes | follow-up | lazy compiled validation regex, compact outgoing JSON, `stringData()` in renderers, remembered image requests/QR rows, one-pass snapshot | client tests pass on desktop/Android; no client benchmark yet |

## Measured results

### Historical: `79cb23b` → `2fd8888`

Single-run `scripts/bench-server.sh` results from the previous documentation
pass (50 keep-alive connections, 1 s warm-up + 3 s measured, loopback, no
TLS/gzip; **not** paired reps/CIs):

| Endpoint | Workload | Before (req/s) | After (req/s) | Change |
| --- | --- | ---: | ---: | ---: |
| `GET /version` | tiny API | 90,861 | 92,035 | ~1.01× |
| `GET /theme` | 511 B theme JSON | 82,733 | 87,349 | ~1.06× |
| `POST /content/a` | static, no JWT | 74,986 | 84,777 | ~1.13× |
| `POST /content/a` | static + JWT | 57,563 | 74,313 | ~1.29× |
| `POST /content/d` | static page + JWT | 57,830 | 64,026 | ~1.11× |
| `POST /content/gallery` | static page + JWT | 46,125 | 50,508 | ~1.10× |
| `POST /content/index` | dynamic + JWT | 2,982 | 28,680 | ~9.6× |
| `POST /content/pos` | dynamic + JWT | 1,768 | 5,071 | ~2.9× |
| `POST /content/delivery` | dynamic + JWT | 8,081 | 13,053 | ~1.6× |
| `POST /content/inventory` | dynamic + JWT | 2,686 | 9,426 | ~3.5× |

These numbers predate the response cache, identity cache, backend batching and
schema signature cache; treat them as historical context only.

### Development A/B records after `2fd8888`

Stored locally during development (`~/.cache/sdui-bench/results/`), paired
with alternating/randomized order, means/SD/CV/median and paired log-ratio CI.
Some records are noisy or contradicted by JIT-warmup artifacts; they are kept
for honesty and reproducibilty rather than as a single coherent table.

- **Warm repeated pages, `lockbatch` vs baseline `2fd8888`** (6×1.5 s, warmup
  1 s, c=50): issue — baseline was long-lived while candidate restarted, so
  index `29,521 → 26,559` (`0.90× [0.84, 0.96]`) is a JIT-bias artifact, not a
  regression. POS `6,079 → 17,814` (**2.93×** `[2.83, 3.03]`), delivery
  `12,544 → 29,103` (2.01× `[1.03, 3.93]`, high CV), inventory
  `9,399 → 21,602` (**2.27×** `[1.90, 2.71]`).
- **Warm repeated pages, response cache vs lockbatch** (6×1.5 s, warmup 2 s):
  index `17,355 → 33,175` (1.94× `[1.62, 2.32]`), POS `16,941 → 49,881`
  (**2.95×** `[2.80, 3.10]`), delivery `26,277 → 36,341` (1.42×
  `[1.24, 1.63]`, CV 46–53%), inventory `16,166 → 36,123` (**2.24×**
  `[1.74, 2.90]`). The delivery/inventory CVs came from JIT ramp across rounds
  (baseline delivery 8k→42k), which motivated fresh-both-servers runs.
- **Warm repeated pages, JWT identity cache vs pagecache** (fresh both builds,
  3 s warmup, 8×1.5 s, c=50): index `53,271 → 60,921` (**1.14×**
  `[1.08, 1.21]` resolved), inventory `48,378 → 54,188` (**1.12×**
  `[1.05, 1.20]` resolved), POS `47,065 → 50,057` (1.06× `[0.98, 1.15]`
  unresolved), delivery `50,802 → 61,651` (1.25× `[1.00, 1.57]` unresolved).
- **Legacy query-string cache-buster (superseded, do not compare)**: earlier
  `baseline → micro1` runs used a worker-local query counter and reported
  1.66×–9× on unique paths; the counter collided across workers/invocations,
  and query is no longer in the render key. Replaced by the 16-digit body
  counter with deterministic bases in `bench-http.c` / `bench-ab.py`.
- **Render-path changes with fixed body bust (post-`21cc2b7`)** ran during a
  host-load spike (load after `66.3`, CVs 12–51%); results were unresolved and
  are not published as claims. Re-run the commands above on a quiet host and
  update this section with JSONL/markdown artifacts.
- **Kept without resolved A/B**: `toEuro`, `JsonPrimitive`, raw-body/AppScope,
  auth header/request-ID micro-opts, schema signature lookup, client low-risk
  changes. All have unit/integration tests; performance claims for these
  remain unproven or partial until a quiet-host run or CPU-time microbenchmark
  is added (see `painpoints.md` §10–§11).

## What changed

### Server: dynamic response cache (`PageRenderer`)

`pages/PageCache.kt` serves dynamic content pages through a bounded cache of
**validated UTF-8 bytes**; a hit returns the stored bytes without rebuilding
the view model/page tree, calling the backend, serializing or validating again.

Key fields:

- route path, normalized raw body (`""` and `"{}"` share) + whether the
  request Content-Type is JSON (same body with `text/plain` vs
  `application/json` must not share a response);
- language and viewport bucket;
- caller identity: structured `RenderIdentity.Verified(username, roles,
  licenses)` when authenticated (token-spelling/expiry independent; set
  comparison exact), otherwise raw `RenderIdentity.RawHeader` for unguarded
  callers;
- explicit per-route `variant` (index passes `runtime.uptimeText()`; no global
  wall-clock bucket anymore);
- backend `stateRevision` (any mutation bumps it; builds that mutate during
  rendering are not stored; external HTTP backends with revision `-1` bypass
  the cache).

Capacity is 256 entries split into two generations (`active` + previous, 128
each): hits are lock-free reads; writes rotate rather than clearing the whole
hot set. Bodies over 512 chars bypass the cache. `CachedPage` validates the
serialized string before encoding bytes (no decode round-trip).

### Server: schema validation cache

`SduiSchemaDocument.PAGE` keeps up to 128 validated page JSON strings indexed
by a cheap sampled signature (length + eight 4-char chunks). A hit requires
exact `String.equals` with the stored JSON, so a signature collision degrades
to a validation miss and never accepts invalid JSON. Invalid JSON is never
cached; insertion is bounded and serialized while reads stay lock-free. JFR
before this change showed full-string `String.hashCode` in `containsKey`
taking 25.03% of unique-page samples; this lookup avoids hashing the whole
23 KB string twice.

### Server: JWT verification and identity caches

- `JwtAuthenticator` parses the Bearer header without a regex and caches the
  verified `AuthenticatedUser(username, roles, licenses, expiresAtMillis)` by
  raw Authorization header until `exp + 3s` (max 512 entries); invalid, expired
  and no-expiry tokens are never cached and are rejected with `401` +
  `WWW-Authenticate: Bearer realm=...`.
- `CachedJwtVerifier` wraps the Auth0 RSA verifier for the one-time signature
  check (max 512 entries, expiry+3s leeway).
- `AuthenticatedUser`/`RenderIdentity` is used by the response-cache key so a
  refreshed token with the same claims reuses rendered bytes, while different
  roles/licenses or anonymous requests stay isolated.
- Ktor JWT authentication was replaced on content routes, `/hello` and SSE
  event routes (SSE has a route-local interceptor); the license gate still runs
  on every content path.

### Server: backend and request hot path

- `MockBackendApi` uses `ReentrantLock` and a monotonic `stateRevision`
  incremented on every mutating method (36 mutators, covered by a test).
  `PosViewModel` batches inventory with one `inventoryItems()` call;
  `InfoCenterViewModel` uses `contactSummaries(ids)` in one lock hold;
  `WarehouseViewModel` reads `warehouseNames()` once; UTC minute formatter is
  shared.
- `BackendReadCache` uses structured `(app, method, args)` keys (no delimiter
  collisions) and starts TTL after the load completes.
- Immutable `Messages` map and allocation-light `Accept-Language` parsing.
- Raw request body memoized once per call; JSON parsed only on cache miss with
  the same Content-Type/empty/malformed semantics.
- `PageContext`/app scope: `AppScope` wraps cache-miss builds and direct
  handlers that use cached reference reads (`notifications/clear`,
  `inhouse/time`); cache hits do not pay coroutine-context switching.
- Authorization header read once per call; generated request IDs use a
  `ThreadLocalRandom` UUID v4 hex formatter instead of synchronized
  `SecureRandom`.

### Client

- `HttpSduiRepository` parses each response once into a `JsonElement`,
  validates it, and decodes the same element (theme uses the same path).
- Low-risk follow-ups: `Validation` compiles its regex lazily once per field,
  outgoing JSON is compact (`prettyPrint=false`) while keeping lenient/unknown
  key decoding, EditText/SignaturePad use `stringData()` instead of strict JSON
  decoding on recomposition, ImageRequest/Qr rows are remembered, and
  `PageDataStore.snapshot` fills one map.
- Client performance is not benchmarked yet (no JVM/Android/iOS/wasm perf
  harness); treat client gains as code-level/low-risk until measured.

### Benchmark tooling

- `scripts/check-bench.sh` runs stdlib unit tests for `bench-ab.py` and
  `bench-http.c` against a fake HTTP server (no JVM/network).
- `scripts/check.sh` runs deterministic script/server/client/backend checks
  sequentially with timeouts and Android-SDK skip/require handling.
- `scripts/build_baseline.py` builds baseline dists from git refs with
  persistent metadata.
- `scripts/bench-ab.py` supports managed fresh servers, randomized per-round
  order with recorded seed, preflight in the same mode, host-load/CV warnings,
  medians, latency medians, exploratory multiplicity note and JSONL/markdown.
- `scripts/bench-http.c` uses two start barriers, socket timeouts, partial
  send loop, global unique 16-digit BUST counters with base offsets, and
  latency percentiles.

## Design notes and trade-offs

- **Why not drop runtime schema validation?** Every unique page state still
  validates before the first wire write; the cache only remembers exact valid
  JSON. A signature collision only misses the cache, never accepts invalid
  JSON. If unique page throughput becomes critical, optimize validation
  itself or increase bounds deliberately; do not use non-exact fingerprints.
- **Response cache vs validation cache**: the response cache stores rendered
  response bytes keyed by request state and backend revision; the validation
  cache stores only proof that an exact JSON string passed the schema. Invalid
  pages are rejected before caching; mutation-during-render is never stored.
- **Don’t cache mutable data broadly**: `CachedBackendApi`/`BackendReadCache`
  cache immutable reference reads only; cart/stock/orders/etc. always pass
  through. Response-cache sharing across users is only via exact structured
  claims identity; pages that use username/roles/licenses are isolated.
- **Server vs client validator**: server uses networknt Draft 2020-12;
  client uses optimumcode for KMP support. Earlier JVM microbench numbers
  (networknt faster on index/pos) are historical and not committed as a script.
- **Compression and TLS**: not in the tables above (the C client requests
  neither). Real clients negotiate gzip; Ktor still compresses cached bytes per
  request unless precompression is added carefully with `suppressCompression`
  and parity tests.

## Tuning guide

| Symptom | Lever |
| --- | --- |
| Many unique dynamic pages and validation shows up in profiles | `SduiSchemaDocument.MAX_VALIDATED_PAGES` (128 strings, ~4 MB at 30 KB/page); `PageRenderer.maxEntries` (256 byte arrays, ~7.7 MB at 30 KB/page); `MAX_CACHEABLE_INPUT_CHARS` (512) |
| Cache misses after mixed unique traffic | Increase `PageRenderer` bound deliberately (memory scales), or pre-render truly static pages as `CachedPage`/`LocalizedPage` |
| Authenticated traffic CPU-bound | Identity cache + verifier cache each 512 entries until `exp + 3s`; token reuse makes both effective; invalid/no-expiry tokens are never cached |
| Backend reference reads repeat within seconds | `SDUI_CACHE_<APP>_BACKEND_SECONDS` / `_CLIENT_SECONDS`; explicit app ids include `notificationsapp`, `imagesapp`, `capabilitiesapp`, `galleryapp`, `bapp`, plus `default`; never widen caching to mutable reads |
| Memory pressure on small hosts | Run one Gradle job at a time; server default `-XX:MaxRAMPercentage=75` or smaller `-Xmx`; validation 128, response 256, JWT/identity 512 each are bounded |
| High request rate per instance | Run stateless replicas behind Caddy (`docs/scaling.md`); all caches are per process and warm independently |
| Client feels slow on low-end phones | Client changes are low-risk code fixes only so far; benchmark JVM/Android/wasm before larger renderer changes; keep image payloads modest (Coil 25% + 100 MB disk) |

## What still needs a clean measurement

- Re-run a quiet-host A/B of current `HEAD` vs the named baseline built with
  `build_baseline.py`, both warm repeated pages and `--bust`, all endpoints,
  with JSONL/markdown and host-load metadata. Update this page and
  `README.md` with real numbers rather than extrapolating from noisy runs.
- Profile the unique-page path after the signature validation cache to confirm
  the `utf16hashCode` hotspot is gone (compare leaf shares; validate with a
  CPU-time microbenchmark).
- Measure the kept-but-unresolved render/alloc changes (`toEuro`,
  `JsonPrimitive`, raw-body/AppScope, auth header/request ID) under quiet host
  or via CPU-time microbenchmark.
- Add a client benchmark harness if optimizing client-specific hot paths
  further; current client changes are covered by unit/Robolectric tests only.
- See [painpoints.md](../painpoints.md) for the full retrospective, negative
  evidence ledger and prioritized backlog.
